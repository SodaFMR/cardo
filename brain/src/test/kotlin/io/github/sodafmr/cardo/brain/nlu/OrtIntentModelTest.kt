package io.github.sodafmr.cardo.brain.nlu

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Runs [OrtIntentModel] on a throw-away ONNX graph built in memory (no binary is committed): three `Constant`
 * nodes named like the contract's outputs, with the contract's `[1,48]` int64 inputs left unused. It checks the
 * session plumbing (tensor names, shapes, unwrapping to [ModelOutput]); the real model is covered by
 * `GoldenParityTest`.
 */
class OrtIntentModelTest {
    private val intents = FloatArray(50) { it * 0.5f }
    private val slots = Array(NLU_MAX_TOKENS) { t -> FloatArray(63) { k -> t * 100f + k } }
    private val langs = floatArrayOf(-1.5f, 2.5f)

    @Test
    fun `runs a session and unwraps the three outputs`() {
        OrtIntentModel(tinyModel()).use { model ->
            val ids = LongArray(NLU_MAX_TOKENS) { it.toLong() }
            val mask = LongArray(NLU_MAX_TOKENS) { 1 }
            repeat(2) { // the session is created once and reused
                val out = model.run(ids, mask)
                assertArrayEquals(intents, out.intentLogits)
                assertEquals(NLU_MAX_TOKENS, out.slotLogits.size)
                for (t in 0 until NLU_MAX_TOKENS) assertArrayEquals(slots[t], out.slotLogits[t])
                assertArrayEquals(langs, out.langLogits)
            }
        }
    }

    @Test
    fun `rejects inputs of the wrong length and corrupt model bytes`() {
        OrtIntentModel(tinyModel()).use { model ->
            assertThrows(IllegalArgumentException::class.java) { model.run(LongArray(5), LongArray(5)) }
        }
        assertThrows(Exception::class.java) { OrtIntentModel(byteArrayOf(1, 2, 3)) }
    }

    // --- minimal protobuf writer for onnx.proto ---

    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (v and 0x7fL.inv() != 0L) {
            out.write(((v and 0x7f) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private fun msg(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> parts.forEach { o.write(it) } }.toByteArray()

    private fun field(number: Int, bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { varint(it, (number.toLong() shl 3) or 2); varint(it, bytes.size.toLong()); it.write(bytes) }.toByteArray()

    private fun field(number: Int, value: Long): ByteArray =
        ByteArrayOutputStream().also { varint(it, (number.toLong() shl 3)); varint(it, value) }.toByteArray()

    private fun field(number: Int, text: String) = field(number, text.toByteArray())

    private fun floats(values: FloatArray): ByteArray =
        ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> values.forEach { b.putFloat(it) } }.array()

    private fun valueInfo(name: String, elemType: Long, vararg dims: Long): ByteArray {
        val shape = msg(*dims.map { field(1, field(1, it)) }.toTypedArray())
        val tensorType = msg(field(1, elemType), field(2, shape))
        return msg(field(1, name), field(2, field(1, tensorType)))
    }

    private fun constant(name: String, values: FloatArray, vararg dims: Long): ByteArray {
        val tensor = msg(*dims.map { field(1, it) }.toTypedArray(), field(2, 1L), field(9, floats(values)))
        val attribute = msg(field(1, "value"), field(5, tensor), field(20, 4L))
        return field(1, msg(field(2, name), field(4, "Constant"), field(5, attribute)))
    }

    private fun tinyModel(): ByteArray {
        val graph = msg(
            constant("intent_logits", intents, 1, 50),
            constant("slot_logits", FloatArray(NLU_MAX_TOKENS * 63) { slots[it / 63][it % 63] }, 1, NLU_MAX_TOKENS.toLong(), 63),
            constant("lang_logits", langs, 1, 2),
            field(2, "tiny"),
            field(11, valueInfo("input_ids", 7, 1, NLU_MAX_TOKENS.toLong())),
            field(11, valueInfo("attention_mask", 7, 1, NLU_MAX_TOKENS.toLong())),
            field(12, valueInfo("intent_logits", 1, 1, 50)),
            field(12, valueInfo("slot_logits", 1, 1, NLU_MAX_TOKENS.toLong(), 63)),
            field(12, valueInfo("lang_logits", 1, 1, 2)),
        )
        return msg(field(1, 8L), field(7, graph), field(8, field(2, 13L)))
    }
}
