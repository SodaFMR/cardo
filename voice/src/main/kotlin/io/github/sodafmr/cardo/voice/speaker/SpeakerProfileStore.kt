package io.github.sodafmr.cardo.voice.speaker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.sodafmr.cardo.voice.VoiceLanguage
import java.io.File
import java.io.IOException
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What is stored for the owner's voice. */
sealed interface StoredProfile {
    data object None : StoredProfile

    /** There is a file that cannot be used: another model or language, a lost key or a damaged file. Enrol again. */
    data object Invalid : StoredProfile

    data class Ready(val profile: SpeakerProfile) : StoredProfile
}

/** Where the encryption key lives. */
internal interface ProfileKey {
    /** The existing key, or null. */
    fun find(): SecretKey?

    fun create(): SecretKey

    fun delete()
}

/**
 * Keeps one [SpeakerProfile], encrypted with AES-256-GCM, in the folder that Android never backs up. The key stays in the Android
 * Keystore and works while the phone is locked, because the wake phrase does too. The file is tied to its format, model and
 * language: with any other of them it does not open.
 */
class SpeakerProfileStore internal constructor(private val file: File, private val key: ProfileKey) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "voice-profile"), KeystoreKey)

    @Synchronized
    fun save(profile: SpeakerProfile) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key.find() ?: key.create())
        cipher.updateAAD(label(profile.language, profile.modelId))
        val plain = encode(profile)
        val sealed = try {
            cipher.doFinal(plain)
        } finally {
            plain.fill(0)
        }
        val target = AtomicFile(file)
        val out = target.startWrite()
        try {
            out.write(byteArrayOf(FORMAT) + cipher.iv + sealed)
            target.finishWrite(out)
        } catch (e: IOException) {
            target.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun load(language: VoiceLanguage, modelId: String): StoredProfile {
        if (!file.exists()) return StoredProfile.None
        return try {
            val bytes = AtomicFile(file).readFully()
            val secret = key.find()
            if (secret == null || bytes.size <= 1 + IV_BYTES || bytes[0] != FORMAT) return StoredProfile.Invalid
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, bytes, 1, IV_BYTES))
            cipher.updateAAD(label(language, modelId))
            val plain = cipher.doFinal(bytes, 1 + IV_BYTES, bytes.size - 1 - IV_BYTES)
            try {
                StoredProfile.Ready(decode(plain, language, modelId))
            } finally {
                plain.fill(0)
            }
        } catch (_: GeneralSecurityException) {
            StoredProfile.Invalid
        } catch (_: IOException) {
            StoredProfile.Invalid
        } catch (_: BufferUnderflowException) {
            StoredProfile.Invalid
        } catch (_: IllegalArgumentException) {
            StoredProfile.Invalid
        }
    }

    /** Removes the file and the key, so a copy of the file is useless too. */
    @Synchronized
    fun delete() {
        AtomicFile(file).delete()
        key.delete()
    }

    private fun label(language: VoiceLanguage, modelId: String) = "cardo-voice/$FORMAT/$modelId/${language.tag}".toByteArray()

    private fun encode(profile: SpeakerProfile): ByteArray {
        val vectors = profile.phrases + profile.sentences
        val size = vectors.first().size
        val out = ByteBuffer.allocate(4 * (3 + vectors.size * size))
        out.putInt(size).putInt(profile.phrases.size).putInt(profile.sentences.size)
        for (vector in vectors) for (x in vector) out.putFloat(x)
        return out.array()
    }

    private fun decode(plain: ByteArray, language: VoiceLanguage, modelId: String): SpeakerProfile {
        val data = ByteBuffer.wrap(plain)
        val size = data.getInt()
        val phrases = data.getInt()
        val sentences = data.getInt()
        require(size in 1..MAX_SIZE && phrases in 1..MAX_PHRASES && sentences in 1..MAX_PHRASES) { "Damaged profile" }
        fun vectors(count: Int) = List(count) { FloatArray(size) { data.getFloat() } }
        return SpeakerProfile(language, modelId, vectors(phrases), vectors(sentences))
    }

    private companion object {
        const val CIPHER = "AES/GCM/NoPadding"
        const val FORMAT: Byte = 1
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val MAX_SIZE = 4096
        const val MAX_PHRASES = 64
    }
}

private object KeystoreKey : ProfileKey {
    private const val ALIAS = "cardo.voice-profile"
    private const val PROVIDER = "AndroidKeyStore"

    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun find(): SecretKey? = store().getKey(ALIAS, null) as SecretKey?

    override fun create(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    override fun delete() = store().deleteEntry(ALIAS)
}
