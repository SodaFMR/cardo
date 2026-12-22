package io.github.sodafmr.cardo.net.ai

import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import org.json.JSONArray
import org.json.JSONObject

/** Who signed in, from an ID token that was checked. */
internal class Identity(val subject: String, val email: String?) {
    override fun toString() = "Identity"
}

/**
 * Checks an ID token: signed with one of the published keys [jwks], from [issuer], for [audience], not expired, and
 * made for the attempt that sent [nonce]. Null when anything is wrong.
 */
internal fun identityOf(token: String, jwks: JSONObject, issuer: String, audience: String, nonce: String, nowSeconds: Long): Identity? {
    val parts = token.split('.')
    if (parts.size != 3) return null
    val header = fromUrl64(parts[0])?.let { jsonOrNull(it.decodeToString()) } ?: return null
    // Only this one: a token that chooses its own way to be checked could choose none.
    if (header.optString("alg") != "RS256") return null
    val keys = jwks.optJSONArray("keys").objects().filter { it.optString("kty") == "RSA" && it.optString("use", "sig") == "sig" }
    val key = keys.firstOrNull { it.optString("kid") == header.optString("kid") } ?: return null
    if (!signedBy(key, "${parts[0]}.${parts[1]}", fromUrl64(parts[2]) ?: return null)) return null
    val claims = fromUrl64(parts[1])?.let { jsonOrNull(it.decodeToString()) } ?: return null
    val audiences = claims.optJSONArray("aud")?.let { list -> (0 until list.length()).map { list.optString(it) } } ?: listOf(claims.optString("aud"))
    val subject = claims.optString("sub")
    return Identity(subject, claims.optString("email").ifEmpty { null }).takeIf {
        claims.optString("iss") == issuer && audience in audiences && claims.optLong("exp") > nowSeconds - CLOCK_SKEW &&
            claims.optString("nonce") == nonce && subject.isNotEmpty()
    }
}

private fun signedBy(key: JSONObject, text: String, signature: ByteArray): Boolean =
    try {
        val modulus = BigInteger(1, fromUrl64(key.optString("n")) ?: return false)
        val exponent = BigInteger(1, fromUrl64(key.optString("e")) ?: return false)
        Signature.getInstance("SHA256withRSA").run {
            initVerify(KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent)))
            update(text.toByteArray(Charsets.US_ASCII))
            modulus.bitLength() >= MIN_KEY_BITS && verify(signature)
        }
    } catch (_: GeneralSecurityException) {
        false
    }

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

/** The phone's clock may be a little wrong. */
private const val CLOCK_SKEW = 300L
private const val MIN_KEY_BITS = 2048
