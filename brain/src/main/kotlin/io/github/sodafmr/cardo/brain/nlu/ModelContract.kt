package io.github.sodafmr.cardo.brain.nlu

/**
 * The language model files that `ml/nlu` produces and [IntentModel] runs.
 *
 * Contract: directory `models/nlu/` containing
 * `model.onnx` (inputs `input_ids` int64 `[1,48]`, `attention_mask` int64 `[1,48]`; outputs
 * `intent_logits` `[1,63]`, `slot_logits` `[1,48,71]`, that is 2*35+1 tags), `vocab.tsv`
 * (`piece<TAB>score` per line, line index = token id; ids 0-3 = `<pad>`, `<s>`, `</s>`, `<unk>`),
 * `labels.json` (`{"intents":[...IntentCatalog.ids], "slots":["O","B-contact","I-contact",...]}`).
 */
const val NLU_MAX_TOKENS = 48

/** `slotLogits[token][tag]`. */
@Suppress("ArrayInDataClass")
data class ModelOutput(val intentLogits: FloatArray, val slotLogits: Array<FloatArray>)

interface IntentModel {
    fun run(inputIds: LongArray, attentionMask: LongArray): ModelOutput
}
