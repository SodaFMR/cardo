package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The label sets of the NLU model, from `labels.json`:
 * `{"intents": [...], "slots": ["O", "B-contact", "I-contact", ...], "langs": ["EN", "ES"]}`.
 *
 * [intents] is indexed like `intent_logits`, [slots] like the last axis of `slot_logits`, [langs] like
 * `lang_logits`. A slot tag is `O`, `B-<type>` or `I-<type>` with `<type>` an `IntentCatalog.slotTypes`
 * entry, underscores included (`B-phone_number`).
 */
class NluLabels(val intents: List<String>, val slots: List<String>, val langs: List<Lang>) {
    companion object {
        /**
         * @throws IllegalArgumentException when the JSON is malformed, a key is missing, [intents] is not
         * exactly `IntentCatalog.ids` (as a set), a slot tag has an unknown type, `slots[0]` is not `O`, or a
         * language is unsupported.
         */
        fun fromJson(text: String): NluLabels {
            val root = Json.parseToJsonElement(text) as? JsonObject
                ?: throw IllegalArgumentException("labels.json: expected a JSON object")
            val intents = strings(root, "intents")
            val slots = strings(root, "slots")
            val langs = strings(root, "langs").map { name ->
                Lang.entries.firstOrNull { it.name == name }
                    ?: throw IllegalArgumentException("labels.json: unsupported lang '$name'")
            }

            require(intents.size == IntentCatalog.ids.size && intents.toSet() == IntentCatalog.ids.toSet()) {
                "labels.json: intents differ from IntentCatalog.ids " +
                    "(missing ${IntentCatalog.ids - intents.toSet()}, unexpected ${intents - IntentCatalog.ids.toSet()})"
            }
            require(slots.firstOrNull() == "O") { "labels.json: slots[0] must be \"O\", was ${slots.firstOrNull()}" }
            for (tag in slots.drop(1)) {
                val type = when {
                    tag.startsWith("B-") || tag.startsWith("I-") -> tag.substring(2)
                    else -> throw IllegalArgumentException("labels.json: slot tag '$tag' is not O, B-<type> or I-<type>")
                }
                require(type in IntentCatalog.slotTypes) { "labels.json: unknown slot type '$type' in tag '$tag'" }
            }
            require(langs.isNotEmpty()) { "labels.json: langs is empty" }
            return NluLabels(intents, slots, langs)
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
