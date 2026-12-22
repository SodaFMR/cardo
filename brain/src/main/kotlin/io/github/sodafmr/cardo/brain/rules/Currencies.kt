package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold

/**
 * Currency names, EN and ES, to ISO 4217 codes and back. It covers the euro and the 29 currencies the European Central
 * Bank publishes, plus some common ones without a rate there, so that asking about them is understood too.
 *
 * "Pound" and "libra" are also units of mass: a conversion is about money when BOTH sides resolve here, else about
 * units. A bare name goes to the most traded currency that has it ("dollars" is USD, "pesos" is MXN); the answer says
 * the full name.
 */
object Currencies {
    /** Names for one ISO code; [en] and [es] are "singular|plural" for the answers. */
    private class Currency(val en: String, val es: String)

    private val byCode = HashMap<String, Currency>()
    private val byName = HashMap<String, String>()

    private fun add(code: String, en: String, es: String, spoken: String = "") {
        byCode[code] = Currency(en, es)
        for (name in listOf(code) + en.split('|') + es.split('|') + spoken.split('|')) {
            Fold.key(name).takeIf { it.isNotEmpty() }?.let { byName.putIfAbsent(it, code) }
        }
    }

    init {
        add("EUR", "euro|euros", "euro|euros", "€")
        add("USD", "US dollar|US dollars", "dólar|dólares", "dollar|dollars|buck|bucks|american dollar|american dollars|dólar americano|dólares americanos|dólar estadounidense|dólares estadounidenses")
        add("GBP", "pound|pounds", "libra|libras", "pound sterling|pounds sterling|british pound|british pounds|sterling|quid|libra esterlina|libras esterlinas|libra británica|libras británicas")
        add("JPY", "yen|yen", "yen|yenes", "japanese yen|yen japonés|yenes japoneses|yens")
        add("CHF", "Swiss franc|Swiss francs", "franco suizo|francos suizos", "franc|francs|franco|francos")
        add("AUD", "Australian dollar|Australian dollars", "dólar australiano|dólares australianos")
        add("BRL", "Brazilian real|Brazilian reais", "real brasileño|reales brasileños", "real|reais|reales")
        add("CAD", "Canadian dollar|Canadian dollars", "dólar canadiense|dólares canadienses")
        add("CNY", "yuan|yuan", "yuan|yuanes", "chinese yuan|renminbi|yuan chino|yuanes chinos|yuans")
        add("CZK", "Czech koruna|Czech korunas", "corona checa|coronas checas", "czech crown|czech crowns|koruna|korunas")
        add("DKK", "Danish krone|Danish kroner", "corona danesa|coronas danesas", "danish crown|danish crowns")
        add("HKD", "Hong Kong dollar|Hong Kong dollars", "dólar de Hong Kong|dólares de Hong Kong")
        add("HUF", "forint|forints", "forinto|forintos", "hungarian forint|hungarian forints|forinto húngaro|forintos húngaros|florín húngaro|florines húngaros")
        add("IDR", "Indonesian rupiah|Indonesian rupiah", "rupia indonesia|rupias indonesias", "rupiah|rupiahs")
        add("ILS", "shekel|shekels", "séquel|séqueles", "israeli shekel|israeli shekels|shékel|shékels|séquel israelí|séqueles israelíes")
        add("INR", "Indian rupee|Indian rupees", "rupia india|rupias indias", "rupee|rupees|rupia|rupias")
        add("ISK", "Icelandic króna|Icelandic krónur", "corona islandesa|coronas islandesas", "icelandic crown|icelandic crowns|icelandic krona|icelandic kronas")
        add("KRW", "won|won", "won|wones", "korean won|south korean won|won surcoreano|wones surcoreanos|won coreano")
        add("MXN", "Mexican peso|Mexican pesos", "peso mexicano|pesos mexicanos", "peso|pesos")
        add("MYR", "Malaysian ringgit|Malaysian ringgit", "ringgit malasio|ringgits malasios", "ringgit|ringgits")
        add("NOK", "Norwegian krone|Norwegian kroner", "corona noruega|coronas noruegas", "norwegian crown|norwegian crowns")
        add("NZD", "New Zealand dollar|New Zealand dollars", "dólar neozelandés|dólares neozelandeses")
        add("PHP", "Philippine peso|Philippine pesos", "peso filipino|pesos filipinos")
        add("PLN", "zloty|zlotys", "zloty|zlotys", "polish zloty|polish zlotys|zloty polaco|zlotys polacos|esloti|eslotis|złoty")
        add("RON", "Romanian leu|Romanian lei", "leu rumano|leus rumanos", "leu|lei|leus")
        add("SEK", "Swedish krona|Swedish kronor", "corona sueca|coronas suecas", "swedish crown|swedish crowns|krona|kronor")
        add("SGD", "Singapore dollar|Singapore dollars", "dólar de Singapur|dólares de Singapur")
        add("THB", "Thai baht|Thai baht", "bat tailandés|bats tailandeses", "baht|bahts|bat|bats")
        add("TRY", "Turkish lira|Turkish lira", "lira turca|liras turcas", "lira|liras")
        add("ZAR", "South African rand|South African rand", "rand sudafricano|rands sudafricanos", "rand|rands")
        // No rate from the bank: the executor hands these off.
        add("ARS", "Argentine peso|Argentine pesos", "peso argentino|pesos argentinos")
        add("CLP", "Chilean peso|Chilean pesos", "peso chileno|pesos chilenos")
        add("COP", "Colombian peso|Colombian pesos", "peso colombiano|pesos colombianos")
        add("MAD", "Moroccan dirham|Moroccan dirhams", "dírham marroquí|dírhams marroquíes", "dirham|dirhams|dírham|dírhams")
        add("PEN", "Peruvian sol|Peruvian soles", "sol peruano|soles peruanos")
        add("RUB", "ruble|rubles", "rublo|rublos", "russian ruble|russian rubles|rublo ruso|rublos rusos")
        add("UYU", "Uruguayan peso|Uruguayan pesos", "peso uruguayo|pesos uruguayos")
        add("BTC", "bitcoin|bitcoins", "bitcoin|bitcoins")
    }

    private val articles = setOf("the", "el", "la", "los", "las", "un", "una", "a")

    /** The ISO 4217 code for a spoken name or a code, in either language; null when it is not a known currency. */
    fun resolve(text: String): String? {
        val key = Fold.key(text)
        return byName[key] ?: if (key.substringBefore(' ') in articles) byName[key.substringAfter(' ')] else null
    }

    /** "euros", "Swiss franc" / "franco suizo": the name of [code] for an amount of [value]; the code itself when unknown. */
    fun name(code: String, value: Double, lang: Lang): String {
        val currency = byCode[code] ?: return code
        val names = if (lang == Lang.EN) currency.en else currency.es
        return if (value == 1.0) names.substringBefore('|') else names.substringAfter('|')
    }
}
