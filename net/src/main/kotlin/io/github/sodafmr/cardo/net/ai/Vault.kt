package io.github.sodafmr.cardo.net.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Where the encryption key of one account lives. */
internal interface VaultKey {
    /** The existing key, or null. */
    fun find(): SecretKey?

    fun create(): SecretKey

    fun delete()
}

/**
 * Keeps what an account needs to sign its requests, encrypted with AES-256-GCM, in the folder that Android never backs
 * up. Each account has its own key in the Android Keystore, and its file opens with that key and that account's name only.
 */
internal class Vault(private val folder: File, private val keyOf: (Provider) -> VaultKey) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "ai"), ::KeystoreKey)

    /** False when the phone could not keep it. */
    @Synchronized
    fun write(provider: Provider, record: JSONObject): Boolean {
        val plain = record.toString().toByteArray()
        return try {
            val key = keyOf(provider)
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key.find() ?: key.create())
            cipher.updateAAD(label(provider))
            val sealed = cipher.doFinal(plain)
            folder.mkdirs()
            val target = AtomicFile(file(provider))
            val out = target.startWrite()
            try {
                out.write(byteArrayOf(FORMAT) + cipher.iv + sealed)
                target.finishWrite(out)
                true
            } catch (_: IOException) {
                target.failWrite(out)
                false
            }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        } finally {
            plain.fill(0)
        }
    }

    /** Null when there is none, or it no longer opens. */
    @Synchronized
    fun read(provider: Provider): JSONObject? {
        val file = file(provider)
        if (!file.exists()) return null
        return try {
            val bytes = AtomicFile(file).readFully()
            val secret = keyOf(provider).find()
            if (secret == null || bytes.size <= 1 + IV_BYTES || bytes[0] != FORMAT) return null
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, bytes, 1, IV_BYTES))
            cipher.updateAAD(label(provider))
            jsonOrNull(cipher.doFinal(bytes, 1 + IV_BYTES, bytes.size - 1 - IV_BYTES).decodeToString())
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Removes the file and its key, so a copy of the file is useless too. */
    @Synchronized
    fun delete(provider: Provider) {
        AtomicFile(file(provider)).delete()
        try {
            keyOf(provider).delete()
        } catch (_: GeneralSecurityException) {
            // The file is gone, which is what matters.
        }
    }

    private fun file(provider: Provider) = File(folder, provider.name.lowercase())

    private fun label(provider: Provider) = "cardo-ai/$FORMAT/${provider.name}".toByteArray()

    private companion object {
        const val CIPHER = "AES/GCM/NoPadding"
        const val FORMAT: Byte = 1
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

private class KeystoreKey(provider: Provider) : VaultKey {
    private val alias = "cardo.ai.${provider.name.lowercase()}"

    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }

    override fun find(): SecretKey? = store().getKey(alias, null) as SecretKey?

    override fun create(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    override fun delete() = store().deleteEntry(alias)

    private companion object {
        const val STORE = "AndroidKeyStore"
    }
}
