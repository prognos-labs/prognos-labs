package xyz.prognoslabs.app.data

import okhttp3.CertificatePinner

/**
 * Certificate pins for prognoslabs.xyz (v1.1.48).
 *
 * The pins are the SHA-256 hashes of the public keys (SPKI) of the
 * two Let's Encrypt root certificates, ISRG Root X1 and ISRG Root
 * X2. Pinning the roots, not the leaf or an intermediate, keeps
 * the app working across leaf renewals and intermediate changes:
 * the live chain on 2026-12-05 runs leaf, YE2, Root YE, ISRG Root
 * X2, and the X2 key hash matches the published X2 root. Either
 * root validates, so one root can rotate without breaking the
 * app; both would have to change at once to lock the app out,
 * and that would need a new build with fresh pins.
 *
 * The same two hashes are in res/xml/network_security_config.xml,
 * which covers platform HTTP clients. The OkHttp clients,
 * including cloud speech, pin through pinner() below. Keep
 * the two lists in step.
 */
object CertificatePins {
    const val HOST = "prognoslabs.xyz"

    val PINS: List<String> = listOf(
        // ISRG Root X1
        "sha256/C5+lpZ7tcVwmwQIMcRtPbsQtWLABXhQzejna0wHFr8M=",
        // ISRG Root X2
        "sha256/diGVwiVYbubAI3RW4hB9xU8e/CH2GnkuvVFZE8zmgzI="
    )

    fun pinner(): CertificatePinner {
        val builder = CertificatePinner.Builder()
        for (pin in PINS) builder.add(HOST, pin)
        return builder.build()
    }
}
