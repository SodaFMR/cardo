package io.github.sodafmr.cardo.net.ai

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The values of one attempt to sign in. They are made for it and forgotten after it. */
internal class Attempt(random: SecureRandom = SecureRandom()) {
    val state = random.text()
    val nonce = random.text()
    val verifier = random.text()
    val challenge: String = url64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    override fun toString() = "Attempt"

    private fun SecureRandom.text() = url64(ByteArray(32).also(::nextBytes))
}

internal fun url64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** Null when [text] is not base64 of the kind used in addresses. */
internal fun fromUrl64(text: String): ByteArray? =
    try {
        Base64.getUrlDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }
