package xyz.prognoslabs.app.data

import kotlin.math.sqrt

/**
 * Trimming a captured voice clip to the speech in it, pure. No
 * Android classes here, so unit tests can run on the JVM.
 *
 * v1.1.48: the voiceprint enrollment and challenge machinery that
 * used to live beside this function is removed. The fingerprint,
 * face or passcode before any trade is the identity gate, and no
 * voice features are collected or stored any more. The trim stays:
 * the cloud recognizer receives only the speech, not the silence
 * around it, so uploads are smaller and leading words survive.
 */

private const val MIN_VOICED_RMS = 0.005

/**
 * Trims a captured clip to the voice in it. A cloud capture is up
 * to a second of pre-roll plus the speech plus 1.2 seconds of
 * silence while the gate waits to finalize, so a two-word phrase
 * arrives as a three-second clip that is mostly quiet.
 *
 * v1.1.48: the threshold is gentler so leading words survive. The
 * old threshold (a quarter of the loudest frame, 100 ms margin)
 * cut soft first words: the December 2 phone tests wrote only
 * "Bitcoin" for a full phrase the recording held whole. The
 * threshold is now 8 percent of the peak frame, raised only when
 * the clip's own noise floor sits above it (the lower quartile of
 * frame levels times 1.5, capped at a quarter of the peak so a
 * noisy room cannot push it back up to the old cut), with 300 ms
 * of margin each side. The pre-roll in the capture loops is
 * unchanged, so the start of the first word is kept twice over.
 */
fun trimVoicedPcm(pcm: ShortArray, sampleRate: Int): ShortArray {
    if (pcm.isEmpty() || sampleRate <= 0) return pcm
    val frame = sampleRate / 40 // 25 ms
    val hop = sampleRate / 100 // 10 ms
    val x = DoubleArray(pcm.size) { pcm[it] / 32768.0 }
    val frameRms = mutableListOf<Double>()
    var s = 0
    var peak = 0.0
    while (s + frame <= x.size) {
        var energy = 0.0
        for (i in s until s + frame) energy += x[i] * x[i]
        val rms = sqrt(energy / frame)
        frameRms.add(rms)
        if (rms > peak) peak = rms
        s += hop
    }
    if (peak <= 0.0) return pcm
    val sorted = frameRms.sorted()
    val noiseFloor = sorted[sorted.size / 4]
    val threshold = maxOf(
        MIN_VOICED_RMS,
        minOf(peak * 0.25, maxOf(peak * 0.08, noiseFloor * 1.5))
    )
    var first = -1
    var last = -1
    for (i in frameRms.indices) {
        if (frameRms[i] >= threshold) {
            if (first < 0) first = i * hop
            last = i * hop + frame
        }
    }
    if (first < 0 || last <= first) return pcm
    val margin = sampleRate * 3 / 10 // 300 ms
    val from = (first - margin).coerceAtLeast(0)
    val to = (last + margin).coerceAtMost(pcm.size)
    return pcm.copyOfRange(from, to)
}
