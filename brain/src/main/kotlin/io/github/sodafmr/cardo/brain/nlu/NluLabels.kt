package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The label sets of the NLU model, from `labels.json`:
 * `{"intents": [...], "slots": ["O", "B-contact", "I-contact", ...]}`.
 *
 * [intents] is indexed like `intent_logits`, [slots] like the last axis of `slot_logits`. A slot tag is `O`, `B-<type>` or `I-<type>` with `<type>` an `IntentCatalog.slotTypes`
 * entry, underscores included (`B-phone_number`).
 */
class NluLabels(val intents: List<String>, val slots: List<String>) {
    companion object {
        /**
         * @throws IllegalArgumentException when the JSON is malformed, a key is missing, [intents] is not
         * exactly `IntentCatalog.ids` (as a set), `slots[0]` is not `O`, or the rest is not exactly B- and I- for every
         * `IntentCatalog.slotTypes` entry.
         */
        fun fromJson(text: String): NluLabels {
            val root = Json.parseToJsonElement(text) as? JsonObject
                ?: throw IllegalArgumentException("labels.json: expected a JSON object")
            val intents = strings(root, "intents")
            val slots = strings(root, "slots")

            require(intents.size == IntentCatalog.ids.size && intents.toSet() == IntentCatalog.ids.toSet()) {
                "labels.json: intents differ from IntentCatalog.ids " +
                    "(missing ${IntentCatalog.ids - intents.toSet()}, unexpected ${intents - IntentCatalog.ids.toSet()})"
            }
            require(slots.firstOrNull() == "O") { "labels.json: slots[0] must be \"O\", was ${slots.firstOrNull()}" }
            val tags = IntentCatalog.slotTypes.flatMap { listOf("B-$it", "I-$it") }
            require(slots.size == tags.size + 1 && slots.drop(1).toSet() == tags.toSet()) {
                "labels.json: slot tags differ from IntentCatalog.slotTypes " +
                    "(missing ${tags - slots.toSet()}, unexpected ${slots.drop(1) - tags.toSet()})"
            }
            return NluLabels(intents, slots)
        }

        private fun strings(root: JsonObject, key: String): List<String> {
            val array = root[key] as? JsonArray ?: throw IllegalArgumentException("labels.json: '$key' must be an array")
            return array.map {
                (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
                    ?: throw IllegalArgumentException("labels.json: '$key' must contain only strings")
            }
        }
    }
}
