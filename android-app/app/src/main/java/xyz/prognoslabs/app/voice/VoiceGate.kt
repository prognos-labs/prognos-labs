package xyz.prognoslabs.app.voice

/**
 * The speech gate for one listen: room-noise calibration, speech onset
 * detection, and the silence that ends an utterance.
 *
 * Pure logic, no Android framework, so it is unit-tested with synthetic
 * frames (see VoiceGateTest). The recognizer's runLoop feeds it one frame
 * at a time and writes audio to the segment only once the gate says
 * speech was heard. The cloud capture loop uses the same gate, so the
 * two paths can no longer drift apart the way they did in v1.1.24,
 * when the cloud gate calibrated on loud frames and the on-device gate
 * did not.
 *
 * The rule that matters most: only quiet frames may set the room noise
 * floor. If the user starts speaking the moment the sheet opens, those
 * loud frames are speech, not room noise. Averaging them into the floor
 * would raise the speech threshold above their own voice, so the gate
 * would reject everything they say and the listen would hear nothing.
 * That exact failure happened on v1.1.17, and the test
 * speechFromFirstFrameDetected pins the fix.
 *
 * The second rule: steady room noise must still raise the floor, or
 * the gate hears the room as speech. A short run of frames that are
 * all in the mid band and all close together is steady noise, not a
 * voice: real speech jumps around frame to frame, a fan or an air
 * conditioner does not. When three such frames arrive in a row, their
 * mean becomes the floor and the onset streak resets, so the noise
 * stops counting as speech. A run that breaks early was speech
 * starting, so those frames never raised the floor.
 */
class VoiceGate {

    companion object {
        /**
         * v1.1.52: the silence that ends a turn is adaptive, not one
         * fixed wait. A short answer ("yes", "no") closes at 400 ms.
         * A short command (speech span under 2.5 s) closes at 450 ms.
         * A mid-length turn (span under 5 s) keeps 700 ms, so a
         * 600 ms pause mid-sentence never cuts it. A long turn keeps
         * 1000 ms, so two-sentence questions survive their pause.
         * The span is first speech frame to last speech frame; a
         * pause inside the turn grows the span only when speech
         * resumes, so the threshold a pause is judged against is
         * the span heard so far.
         */
        const val SHORT_ANSWER_SILENCE_MS = 400L
        const val SHORT_TURN_SILENCE_MS = 450L
        const val MID_TURN_SILENCE_MS = 700L
        const val LONG_TURN_SILENCE_MS = 1000L
        const val SHORT_TURN_MAX_SPAN_MS = 2500L
        const val MID_TURN_MAX_SPAN_MS = 5000L

        /** The silence that ends a turn with this speech span. Pure. */
        fun silenceThresholdMs(shortAnswer: Boolean, speechSpanMs: Long): Long = when {
            shortAnswer -> SHORT_ANSWER_SILENCE_MS
            speechSpanMs < SHORT_TURN_MAX_SPAN_MS -> SHORT_TURN_SILENCE_MS
            speechSpanMs < MID_TURN_MAX_SPAN_MS -> MID_TURN_SILENCE_MS
            else -> LONG_TURN_SILENCE_MS
        }
    }

    var noiseFloorRms: Double =
        OnDeviceRecognizer.SILENCE_RMS / OnDeviceRecognizer.NOISE_FLOOR_MULTIPLIER
        private set

    var speechHeard: Boolean = false
        private set

    /** When speech first started this listen (the first active
     * frame of the onset streak), 0 until speech is confirmed. */
    var firstSpeechMs: Long = 0L
        private set

    /** When the last active speech frame arrived, 0 until speech
     * is confirmed. The silence clock runs from here. */
    var lastSpeechMs: Long = 0L
        private set

    /** First speech frame to last speech frame. 0 before speech. */
    val speechSpanMs: Long
        get() = if (speechHeard) lastSpeechMs - firstSpeechMs else 0L

    private var noiseFloorSum = 0.0
    private var noiseFloorFrames = 0
    private var onsetStreak = 0
    private var pendingFirstSpeechMs = 0L

    // The current run of steady mid-band frames: frames that may be
    // room noise, waiting to prove they are steady before they are
    // allowed to raise the floor.
    private var stableRunSum = 0.0
    private var stableRunCount = 0

    /**
     * Feed one frame. Returns true when the frame was consumed by
     * calibration and the caller should skip it entirely (no segment
     * write, no finalize check), exactly like the old inline `continue`.
     * The caller keeps the frame in its pre-roll buffer either way, so
     * a word spoken at once is not lost when calibration drops it.
     */
    fun onFrame(rms: Double, nowMs: Long, elapsedMs: Long): Boolean {
        if (elapsedMs < OnDeviceRecognizer.CALIBRATION_MS && !speechHeard) {
            if (rms < OnDeviceRecognizer.SILENCE_RMS) {
                noiseFloorSum += rms
                noiseFloorFrames++
                noiseFloorRms =
                    (noiseFloorSum / noiseFloorFrames).coerceIn(150.0, 1200.0)
                return true
            }
        }

        if (!speechHeard) {
            if (isSteadyNoiseFrame(rms)) return false
        }

        if (!OnDeviceRecognizer.isSilentAdaptive(rms, noiseFloorRms)) {
            if (onsetStreak == 0) pendingFirstSpeechMs = nowMs
            onsetStreak++
            if (onsetStreak >= OnDeviceRecognizer.ONSET_FRAMES_REQUIRED) {
                if (!speechHeard) firstSpeechMs = pendingFirstSpeechMs
                speechHeard = true
                lastSpeechMs = nowMs
            }
        } else {
            onsetStreak = 0
        }
        return false
    }

    /**
     * Steady-noise absorption. A frame in the mid band joins the
     * current steady run when it is close to the run mean; a run of
     * STABLE_RUN_FRAMES raises the floor to the run mean and resets
     * the onset streak, so the noise stops counting as speech. A
     * frame that breaks the run, or sits outside the band, ends the
     * run without raising the floor: it may be speech starting.
     * Returns true when the frame was absorbed into a run (or by
     * raising the floor) and must not count toward onset.
     */
    private fun isSteadyNoiseFrame(rms: Double): Boolean {
        if (rms < OnDeviceRecognizer.SILENCE_RMS ||
            rms > OnDeviceRecognizer.NOISE_BAND_MAX_RMS
        ) {
            stableRunSum = 0.0
            stableRunCount = 0
            return false
        }
        if (stableRunCount == 0) {
            stableRunSum = rms
            stableRunCount = 1
            return true
        }
        val mean = stableRunSum / stableRunCount
        if (kotlin.math.abs(rms - mean) > mean * OnDeviceRecognizer.STABLE_RUN_TOLERANCE) {
            stableRunSum = 0.0
            stableRunCount = 0
            return false
        }
        stableRunSum += rms
        stableRunCount++
        if (stableRunCount >= OnDeviceRecognizer.STABLE_RUN_FRAMES) {
            noiseFloorRms = (stableRunSum / stableRunCount).coerceIn(150.0, 1200.0)
            stableRunSum = 0.0
            stableRunCount = 0
            onsetStreak = 0
        }
        return true
    }

    fun silenceMs(nowMs: Long): Long = if (speechHeard) nowMs - lastSpeechMs else 0L

    /** The adaptive silence threshold for the speech heard so far. */
    fun silenceThresholdMs(shortAnswer: Boolean): Long =
        silenceThresholdMs(shortAnswer, speechSpanMs)

    /**
     * v1.1.52: the turn ends when the silence reaches the adaptive
     * threshold for the speech span heard so far (see the companion
     * constants). Short answers pass [shortAnswer] and close at
     * 400 ms. The segment length cap still ends a turn that never
     * pauses.
     */
    fun shouldFinalize(nowMs: Long, elapsedMs: Long, shortAnswer: Boolean = false): Boolean =
        OnDeviceRecognizer.shouldFinalize(
            speechHeard,
            silenceMs(nowMs),
            elapsedMs,
            silenceThresholdMs(shortAnswer)
        )
}
