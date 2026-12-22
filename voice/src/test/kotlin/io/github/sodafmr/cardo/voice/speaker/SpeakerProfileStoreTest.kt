package io.github.sodafmr.cardo.voice.speaker

import io.github.sodafmr.cardo.voice.VoiceLanguage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
class SpeakerProfileStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class MemoryKey : ProfileKey {
        var key: SecretKey? = null
        override fun find() = key
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").run {
            init(256)
            generateKey()
        }.also { key = it }
        override fun delete() {
            key = null
        }
    }

    private val key = MemoryKey()
    private val file by lazy { File(folder.root, "voice-profile") }
    private val store by lazy { SpeakerProfileStore(file, key) }
    private val profile = SpeakerProfile(
        VoiceLanguage.ES,
        "model-a",
        phrases = listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f)),
        sentences = listOf(floatArrayOf(0f, 0.6f, 0.8f)),
    )

    @Test
    fun `saves and loads the same vectors`() {
        assertEquals(StoredProfile.None, store.load(VoiceLanguage.ES, "model-a"))
        store.save(profile)
        val loaded = (store.load(VoiceLanguage.ES, "model-a") as StoredProfile.Ready).profile
        assertEquals(2, loaded.phrases.size)
        assertArrayEquals(profile.phrases[1], loaded.phrases[1], 0f)
        assertArrayEquals(profile.sentences[0], loaded.sentences[0], 0f)
        assertFalse(profile.toString().contains("0.6"))
    }

    @Test
    fun `another model, another language, a lost key or a changed file are invalid`() {
        store.save(profile)
        assertEquals(StoredProfile.Invalid, store.load(VoiceLanguage.ES, "model-b"))
        assertEquals(StoredProfile.Invalid, store.load(VoiceLanguage.EN, "model-a"))
        val bytes = file.readBytes()
        file.writeBytes(bytes.copyOf().also { it[bytes.size / 2] = (it[bytes.size / 2] + 1).toByte() })
        assertEquals(StoredProfile.Invalid, store.load(VoiceLanguage.ES, "model-a"))
        file.writeBytes(ByteArray(5))
        assertEquals(StoredProfile.Invalid, store.load(VoiceLanguage.ES, "model-a"))
        file.writeBytes(bytes)
        assertTrue(store.load(VoiceLanguage.ES, "model-a") is StoredProfile.Ready)
        key.key = null
        assertEquals(StoredProfile.Invalid, store.load(VoiceLanguage.ES, "model-a"))
    }

    @Test
    fun `the file never holds the vectors in clear and each save differs`() {
        store.save(profile)
        val first = file.readBytes()
        store.save(profile)
        assertFalse(first.contentEquals(file.readBytes()))
        val clear = java.nio.ByteBuffer.allocate(4).putFloat(0.6f).array().toList()
        assertFalse(first.toList().windowed(4).any { it == clear })
    }

    @Test
    fun `delete removes the file and the key`() {
        store.save(profile)
        store.delete()
        assertFalse(file.exists())
        assertNull(key.key)
        assertEquals(StoredProfile.None, store.load(VoiceLanguage.ES, "model-a"))
        store.delete()
    }
}
