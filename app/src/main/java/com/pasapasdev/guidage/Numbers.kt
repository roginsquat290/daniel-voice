package com.pasapasdev.guidage

/**
 * Ce que les premiers chiffres d'un numéro disent dans chaque pays : gratuit, surtaxé, portable, urgences. Les règles viennent de
 * libphonenumber (Google, licence Apache 2.0), dans le fichier `numeros.txt`. Logique pure (UnknownNumberAbroadTest).
 */
internal object Numbers {

    enum class Sort { FREE, PAID, SHARED, MOBILE }

    /** [code] : l'indicatif. [trunk] : le « 0 » que l'on compose devant, dans le pays. */
    class Country(val iso: String, val code: String, val trunk: String, private val rules: List<String>, sos: String) {
        private val patterns: Map<Sort, Regex> by lazy { Sort.entries.zip(rules).filter { it.second.isNotEmpty() }.associate { (k, r) -> k to Regex("(?:$r)") } }
        private val sos = sos.ifEmpty { "112" }

        fun urgent(number: String) = Regex("(?:$sos)").matches(number)
        /** Le numéro tel qu'il se compose depuis l'étranger, sans l'indicatif. */
        fun bare(number: String) = if (trunk.isNotEmpty()) number.removePrefix(trunk) else number
        fun sort(number: String): Sort? = bare(number).let { n -> patterns.entries.firstOrNull { it.value.matches(n) }?.key }
    }

    private val all: Map<String, Country> by lazy {
        val file = Numbers::class.java.getResourceAsStream("/numeros.txt") ?: return@lazy emptyMap()
        file.bufferedReader().useLines { lines ->
            lines.filter { !it.startsWith("#") }.map { it.split('\t') }.filter { it.size >= 8 }.associate { c -> c[0] to Country(c[0], c[1], c[2], c.subList(3, 7), c[7]) }
        }
    }

    fun of(iso: String): Country? = all[iso]
}
