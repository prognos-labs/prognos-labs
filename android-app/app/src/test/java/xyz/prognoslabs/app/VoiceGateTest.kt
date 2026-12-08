package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.voice.VoiceGate

/**
 * v1.1.18: the speech gate is tested with synthetic frames before any
 * build goes to a phone. v1.1.17 failed exactly here: the user speaks
 * the moment the sheet opens, the first loud frames were averaged into
 * the room noise floor, the speech threshold rose above his own voice,
 * and the listen heard nothing while the bars still moved.
 */
class VoiceGateTest {

    // One frame every 100 ms, like the recognizer reading its buffers.
    private fun feed(gate: VoiceGate, frames: List<Double>): VoiceGate {
        var now = 0L
        for (rms in frames) {
            gate.onFrame(rms, now, now)
            now += 100L
        }
        return gate
    }

    @Test
    fun speechAfterSilenceDetected() {
        val gate = feed(VoiceGate(), listOf(80.0, 90.0, 100.0, 1500.0, 1600.0, 1400.0))
        assertTrue(gate.speechHeard)
    }

    @Test
    fun speechFromFirstFrameDetected() {
        // The v1.1.17 failure: speech from the very first frame must
        // still be heard, and the noise floor must stay low instead of
        // being poisoned by the user's own voice.
        val gate = feed(VoiceGate(), listOf(1500.0, 1600.0, 1400.0, 1500.0))
        assertTrue(gate.speechHeard)
        assertTrue(gate.noiseFloorRms < 400.0)
    }

    @Test
    fun pureSilenceNeverDetects() {
        val gate = feed(VoiceGate(), List(30) { 80.0 })
        assertFalse(gate.speechHeard)
    }

    @Test
    fun noisyRoomStillDetects() {
        // Room noise near the silence line raises the floor, but loud
        // speech must still cross it.
        val gate = feed(VoiceGate(), listOf(350.0, 350.0, 350.0, 1500.0, 1600.0))
        assertTrue(gate.speechHeard)
    }

    @Test
    fun finalizeAfterSilence() {
        // v1.1.52: a short turn (speech span under 2.5 s) ends
        // after 450 ms of silence, not 1200 ms.
        val gate = VoiceGate()
        var now = 0L
        for (rms in listOf(80.0, 90.0, 1500.0, 1600.0)) {
            gate.onFrame(rms, now, now)
            now += 100L
        }
        assertTrue(gate.speechHeard)
        // Last speech frame at 300 ms; at 400 ms only 100 ms of
        // silence has passed.
        assertFalse(gate.shouldFinalize(now, now))
        // 400 ms of silence: still short of the 450 ms threshold.
        gate.onFrame(80.0, 700L, 700L)
        assertFalse(gate.shouldFinalize(700L, 700L))
        // 500 ms of silence: the short turn ends.
        gate.onFrame(80.0, 800L, 800L)
        assertTrue(gate.shouldFinalize(800L, 800L))
    }

    // ---- v1.1.52: adaptive endpointing ----

    private fun feedTimed(gate: VoiceGate, frames: List<Pair<Double, Long>>): VoiceGate {
        for ((rms, atMs) in frames) gate.onFrame(rms, atMs, atMs)
        return gate
    }

    private fun speechFrames(fromMs: Long, toMs: Long): List<Pair<Double, Long>> =
        (fromMs..toMs step 100L).map { 1500.0 to it }

    private fun silenceFrames(fromMs: Long, toMs: Long): List<Pair<Double, Long>> =
        (fromMs..toMs step 100L).map { 80.0 to it }

    @Test
    fun thresholdBands() {
        assertEquals(400L, VoiceGate.silenceThresholdMs(shortAnswer = true, speechSpanMs = 0L))
        assertEquals(400L, VoiceGate.silenceThresholdMs(shortAnswer = true, speechSpanMs = 9000L))
        assertEquals(450L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 0L))
        assertEquals(450L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 2499L))
        assertEquals(700L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 2500L))
        assertEquals(700L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 4999L))
        assertEquals(1000L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 5000L))
        assertEquals(1000L, VoiceGate.silenceThresholdMs(shortAnswer = false, speechSpanMs = 12000L))
    }

    @Test
    fun speechSpanTracksFirstToLastSpeech() {
        val gate = feedTimed(VoiceGate(), speechFrames(0L, 3000L))
        assertTrue(gate.speechHeard)
        assertEquals(0L, gate.firstSpeechMs)
        assertEquals(3000L, gate.lastSpeechMs)
        assertEquals(3000L, gate.speechSpanMs)
        assertEquals(700L, gate.silenceThresholdMs(shortAnswer = false))
    }

    @Test
    fun shortAnswerEndsAt400ms() {
        val gate = feedTimed(VoiceGate(), speechFrames(0L, 300L))
        assertTrue(gate.speechHeard)
        feedTimed(gate, silenceFrames(400L, 600L))
        // 300 ms of silence: a short answer is not done yet.
        assertFalse(gate.shouldFinalize(600L, 600L, shortAnswer = true))
        feedTimed(gate, silenceFrames(700L, 700L))
        // 400 ms of silence: the yes or no is sent.
        assertTrue(gate.shouldFinalize(700L, 700L, shortAnswer = true))
    }

    @Test
    fun pausedSpeechSurvivesOnLongTurn() {
        // Speech for 6 s, a 600 ms pause, more speech: the pause
        // must not end the turn (long-turn threshold is 1000 ms).
        val gate = feedTimed(VoiceGate(), speechFrames(0L, 6000L))
        feedTimed(gate, silenceFrames(6100L, 6600L))
        assertFalse("600 ms pause must not finalize a long turn", gate.shouldFinalize(6600L, 6600L))
        feedTimed(gate, speechFrames(6700L, 7000L))
        assertFalse(gate.shouldFinalize(7000L, 7000L))
        // A full 1000 ms of silence after the last word ends it.
        feedTimed(gate, silenceFrames(7100L, 7900L))
        assertFalse(gate.shouldFinalize(7900L, 7900L))
        feedTimed(gate, silenceFrames(8000L, 8000L))
        assertTrue(gate.shouldFinalize(8000L, 8000L))
    }

    @Test
    fun pausedSpeechSurvivesOnMidTurn() {
        // Speech for 3 s (mid band, 700 ms threshold): a 600 ms
        // pause survives, 700 ms ends the turn.
        val gate = feedTimed(VoiceGate(), speechFrames(0L, 3000L))
        feedTimed(gate, silenceFrames(3100L, 3600L))
        assertFalse("600 ms pause must not finalize a mid turn", gate.shouldFinalize(3600L, 3600L))
        feedTimed(gate, speechFrames(3700L, 3800L))
        assertFalse(gate.shouldFinalize(3800L, 3800L))
        feedTimed(gate, silenceFrames(3900L, 4500L))
        assertTrue(gate.shouldFinalize(4500L, 4500L))
    }

    @Test
    fun pauseBeforeAmountSurvives() {
        // "Buy Bitcoin up... five dollars": speech, a 600 ms
        // pause before the amount, then the amount. The turn
        // must reach the amount whole.
        val gate = feedTimed(VoiceGate(), speechFrames(0L, 2600L))
        feedTimed(gate, silenceFrames(2700L, 3200L))
        assertFalse(gate.shouldFinalize(3200L, 3200L))
        feedTimed(gate, speechFrames(3300L, 3900L))
        assertEquals(3900L, gate.speechSpanMs)
        feedTimed(gate, silenceFrames(4000L, 4600L))
        assertTrue(gate.shouldFinalize(4600L, 4600L))
    }

    @Test
    fun silenceBeforeSpeechNeverFinalizes() {
        val gate = feedTimed(VoiceGate(), silenceFrames(0L, 5000L))
        assertFalse(gate.speechHeard)
        assertFalse(gate.shouldFinalize(5000L, 5000L))
        assertEquals(0L, gate.speechSpanMs)
    }
}
