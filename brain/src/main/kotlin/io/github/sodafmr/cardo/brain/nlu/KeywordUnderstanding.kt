package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.text.Normalizer
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Deterministic rule-based [Understanding]: the fallback when the model file is missing and the
 * understanding used by scripted dialog tests.
 *
 * Pipeline:
 *  1. [TextNormalizer.normalize] the input; every [SlotSpan] offset points into that string.
 *  2. Fold accents one character for one character (`á` -> `a`, `ñ` -> `n`), so rules are written
 *     without accents and offsets stay valid; slot texts are cut from the normalized (accented) text.
 *  3. Ignore polite fillers at the edges ("please", "can you", "por favor", "puedes", "porfa"...).
 *  4. Try each language's ordered rules from `keywords/{en,es}.tsv`:
 *     **0.9** when a rule matches the whole text (the first such rule wins), else **0.6** when a rule
 *     only finds a whole-word match inside it (keyword-only; the first such rule wins), else
 *     `out_of_scope` at **0.3**.
 *  5. The language with the higher confidence wins; a tie goes to `langHint`. Text longer than 400
 *     characters or [NLU_MAX_TOKENS] (48) words, after the fillers, is `out_of_scope` without trying the rules.
 *  6. `alternatives` (at least two, descending): the chosen intent, then every other intent whose rules
 *     hit in that language (0.6 after a full match, 0.5 after a keyword-only one), then `out_of_scope`
 *     at 0.3. When `out_of_scope` itself is chosen, `web.search` at 0.1 follows, since the out-of-scope
 *     reply offers a web search.
 *
 * Rule files: `intent<TAB>regex` lines, tried in file order; `#` starts a comment line; `@name<TAB>regex`
 * defines a macro that later lines use as `{@name}`. Rules must never backtrack exponentially: a repeated
 * group must parse each word one way only (see the `@dta`/`@dtw`/`@when` macros, which use atomic groups);
 * `KeywordUnderstandingTest` times adversarial inputs against every rule family. Rules must also compile on
 * Android, whose `java.util.regex` is ICU: every lookbehind needs a bounded maximum length (no `*`, `+`, `{n,}`
 * inside it, macros included), and no Java-only constructs; the test scans the expanded patterns for both. Named groups are slot types
 * without `_`, plus an optional trailing digit for a second span of the same type: `(?<phonenumber>...)`,
 * `(?<datetime2>...)`.
 */
class KeywordUnderstanding(private val builder: CommandBuilder) : Understanding {
    private val rules: Map<Lang, List<KeywordRule>> = Lang.entries.associateWith { KeywordRules.load(it) }

    override fun interpret(text: String, langHint: Lang): Interpretation {
        val normalized = TextNormalizer.normalize(text)
        val folded = foldAccents(normalized)
        val (from, to) = withoutFillers(folded)
        // A spoken command is never this long. The bound keeps the polynomial cost of the rules small and
        // the regex recursion shallow; the rules themselves are written so no input backtracks exponentially.
        val tooLong = to - from > MAX_CHARS || wordCount(folded, from, to) > MAX_WORDS
        val scans = Lang.entries.associateWith { if (tooLong) NO_HIT else scan(rules.getValue(it), folded, from, to) }
        val best = scans.getValue(langHint).confidence
        val lang = Lang.entries.firstOrNull { scans.getValue(it).confidence > best } ?: langHint
        val scan = scans.getValue(lang)
        val hit = scan.hit
        val intent = hit?.rule?.intent ?: OUT_OF_SCOPE
        val slots = hit?.let { slotsOf(it, normalized) }.orEmpty()
        return Interpretation(
            intent = intent,
            confidence = scan.confidence,
            alternatives = alternatives(intent, scan),
            slots = slots,
            command = builder.build(intent, slots, lang, normalized),
            lang = lang,
        )
    }

    private class Hit(val rule: KeywordRule, val matcher: Matcher)

    private class Scan(val hit: Hit?, val full: Boolean, val otherIntents: List<String>) {
        val confidence: Float = when {
            hit == null -> OUT_OF_SCOPE_SCORE
            full -> FULL_SCORE
            else -> KEYWORD_SCORE
        }
    }

    private fun scan(rules: List<KeywordRule>, folded: String, from: Int, to: Int): Scan {
        var full: Hit? = null
        var found: Hit? = null
        val intents = LinkedHashSet<String>()
        for (rule in rules) {
            if (full == null) {
                val m = rule.whole.matcher(folded).region(from, to)
                if (m.matches()) {
                    full = Hit(rule, m)
                    intents += rule.intent
                    continue
                }
            }
            val m = rule.word.matcher(folded).region(from, to)
            if (m.find()) {
                if (found == null) found = Hit(rule, m)
                intents += rule.intent
            }
        }
        val hit = full ?: found
        return Scan(hit, full != null, intents.filter { it != hit?.rule?.intent })
    }

    private fun slotsOf(hit: Hit, normalized: String): List<SlotSpan> {
        val m = hit.matcher
        return hit.rule.groups.mapNotNull { (group, type) ->
            var start = m.start(group)
            var end = m.end(group)
            if (start < 0) return@mapNotNull null
            while (start < end && normalized[start] == ' ') start++
            while (end > start && normalized[end - 1] == ' ') end--
            if (start == end) null else SlotSpan(type, normalized.substring(start, end), start, end)
        }.sortedBy { it.start }
    }

    private fun alternatives(intent: String, scan: Scan): List<Pair<String, Float>> {
        val others = if (scan.full) OTHER_AFTER_FULL else OTHER_AFTER_KEYWORD
        val list = mutableListOf(intent to scan.confidence)
        scan.otherIntents.filter { it != OUT_OF_SCOPE }.mapTo(list) { it to others }
        if (intent != OUT_OF_SCOPE) list += OUT_OF_SCOPE to OUT_OF_SCOPE_SCORE else list += WEB_SEARCH to WEB_SEARCH_SCORE
        return list
    }

    private companion object {
        const val OUT_OF_SCOPE = "out_of_scope"
        const val WEB_SEARCH = "web.search"
        const val FULL_SCORE = 0.9f
        const val KEYWORD_SCORE = 0.6f
        const val OUT_OF_SCOPE_SCORE = 0.3f
        const val OTHER_AFTER_FULL = 0.6f
        const val OTHER_AFTER_KEYWORD = 0.5f
        const val WEB_SEARCH_SCORE = 0.1f
        const val MAX_CHARS = 400
        const val MAX_WORDS = NLU_MAX_TOKENS
        val NO_HIT = Scan(null, false, emptyList())

        val LEADING_FILLERS: Pattern =
            Pattern.compile("^(?:(?:please|pls|can you|could you|would you|will you|por favor|porfa|puedes|podrias|puede|podria) )+")
        val TRAILING_FILLERS: Pattern = Pattern.compile("(?: (?:please|pls|por favor|porfa))+$")

        /** The `[from, to)` region of [folded] left after removing polite fillers at both edges. */
        fun withoutFillers(folded: String): Pair<Int, Int> {
            var from = 0
            var to = folded.length
            LEADING_FILLERS.matcher(folded).let { if (it.lookingAt()) from = it.end() }
            TRAILING_FILLERS.matcher(folded).region(from, to).let { if (it.find()) to = it.start() }
            return from to to
        }

        fun wordCount(s: String, from: Int, to: Int): Int {
            if (from >= to) return 0
            var n = 1
            for (i in from until to) if (s[i] == ' ') n++
            return n
        }

        /** Same-length accent fold: each precomposed letter becomes its base letter. */
        fun foldAccents(s: String): String {
            val out = CharArray(s.length)
            for ((i, c) in s.withIndex()) {
                out[i] = if (c.code < 0x80) {
                    c
                } else {
                    val d = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                    if (d.length > 1 && d[0].code < 0x80 && d[0].isLetter()) d[0] else c
                }
            }
            return String(out)
        }
    }
}

/** One compiled `intent<TAB>regex` line. [groups] maps each named group to its slot type. */
internal class KeywordRule(val intent: String, val whole: Pattern, val word: Pattern, val groups: List<Pair<String, String>>)

internal object KeywordRules {
    private val groupName = Regex("""\(\?<([a-zA-Z][a-zA-Z0-9]*)>""")
    private val macroRef = Regex("""\{@([a-zA-Z0-9_]+)}""")
    private val slotByGroup: Map<String, String> = IntentCatalog.slotTypes.associateBy { it.replace("_", "") }

    /** Loads and validates `keywords/<lang>.tsv`; a malformed file is a programming error and throws here. */
    fun load(lang: Lang): List<KeywordRule> {
        val resource = "/keywords/${lang.name.lowercase()}.tsv"
        val stream = checkNotNull(KeywordRules::class.java.getResourceAsStream(resource)) { "$resource missing" }
        val macros = HashMap<String, String>()
        val rules = ArrayList<KeywordRule>()
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for ((index, line) in lines.withIndex()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val where = "$resource:${index + 1}"
                val parts = line.split('\t')
                check(parts.size == 2) { "$where: expected intent<TAB>regex" }
                val (head, raw) = parts
                val regex = expand(raw, macros, where)
                if (head.startsWith("@")) {
                    macros[head.substring(1)] = regex
                } else {
                    check(head in IntentCatalog.ids) { "$where: unknown intent '$head'" }
                    rules += compile(head, regex, where)
                }
            }
        }
        return rules
    }

    private fun expand(raw: String, macros: Map<String, String>, where: String): String =
        // The lambda form of replace inserts its result literally (no `$`/`\\` escaping needed).
        macroRef.replace(raw) { m -> checkNotNull(macros[m.groupValues[1]]) { "$where: unknown macro ${m.value}" } }

    private fun compile(intent: String, regex: String, where: String): KeywordRule {
        val groups = groupName.findAll(regex).map { it.groupValues[1] }.toList()
        check(groups.size == groups.toSet().size) { "$where: repeated group name" }
        val typed = groups.map { name ->
            name to checkNotNull(slotByGroup[name.trimEnd { it.isDigit() }]) { "$where: group '$name' is not a slot type" }
        }
        // Keyword-only matches must start and end on word boundaries ("recall" does not contain "call").
        val word = Pattern.compile("(?<![\\p{L}\\p{Nd}'])(?:$regex)(?![\\p{L}\\p{Nd}'])")
        return KeywordRule(intent, Pattern.compile(regex), word, typed)
    }
}
