package io.github.sodafmr.cardo.brain.nlu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession

/**
 * [IntentModel] on ONNX Runtime: one [OrtSession] over `model.onnx` (see the contract in `ModelContract.kt`),
 * created once with 2 intra-op threads. `:brain` only compiles against ONNX Runtime; the app supplies it
 * (`onnxruntime-android` has the same `ai.onnxruntime` API).
 *
 * Calls are safe one after the other; concurrent [run] calls are not guaranteed to be reentrant, so the caller
 * serializes them. Loading may throw (corrupt model); the app then falls back to `KeywordUnderstanding`.
 * Covered by `GoldenParityTest`, which needs the real model files.
 */
class OrtIntentModel(modelBytes: ByteArray) : IntentModel, AutoCloseable {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(INTRA_OP_THREADS)
        env.createSession(modelBytes, options)
    }

    override fun run(inputIds: LongArray, attentionMask: LongArray): ModelOutput {
        require(inputIds.size == NLU_MAX_TOKENS && attentionMask.size == NLU_MAX_TOKENS) {
            "expected $NLU_MAX_TOKENS tokens, got ${inputIds.size} ids and ${attentionMask.size} mask values"
        }
        OnnxTensor.createTensor(env, arrayOf(inputIds)).use { ids ->
            OnnxTensor.createTensor(env, arrayOf(attentionMask)).use { mask ->
                session.run(mapOf("input_ids" to ids, "attention_mask" to mask)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    return ModelOutput(
                        intentLogits = (tensor(result, "intent_logits").value as Array<FloatArray>)[0],
                        slotLogits = (tensor(result, "slot_logits").value as Array<Array<FloatArray>>)[0],
                        langLogits = (tensor(result, "lang_logits").value as Array<FloatArray>)[0],
                    )
                }
            }
        }
    }

    private fun tensor(result: OrtSession.Result, name: String): OnnxTensor =
        result.get(name).orElseThrow { IllegalStateException("model has no output '$name'") } as OnnxTensor

    override fun close() = session.close()

    private companion object {
        const val INTRA_OP_THREADS = 2
    }
}
