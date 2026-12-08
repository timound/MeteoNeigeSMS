package fr.meteoneigesms.proto

import java.text.Normalizer

/**
 * Alphabet GSM 03.38 (table de base, sans table d'extension) : tout texte composé
 * uniquement de ces caractères est envoyé en 7 bits (160 car. / SMS, 153 car. par
 * segment d'un SMS long). Un seul caractère hors table (ex. « ê », « ç », « ’ »)
 * ferait basculer tout le message en UCS-2 : 70 car. / SMS seulement.
 */
object Gsm7 {
    private const val BASIC =
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?" +
        "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"
    private val basicSet = BASIC.toSet()

    const val SINGLE = 160
    const val SEGMENT = 153

    private val map = mapOf(
        'ê' to "e", 'ë' to "e", 'â' to "a", 'á' to "a", 'î' to "i", 'ï' to "i", 'í' to "i",
        'ô' to "o", 'ó' to "o", 'û' to "u", 'ú' to "u", 'ç' to "c", 'œ' to "oe", 'Œ' to "OE",
        'È' to "E", 'Ê' to "E", 'Ë' to "E", 'À' to "A", 'Â' to "A", 'Î' to "I", 'Ï' to "I",
        'Ô' to "O", 'Û' to "U", 'Ù' to "U", 'ÿ' to "y", 'Ÿ' to "Y",
        '’' to "'", '‘' to "'", '´' to "'", '`' to "'", '“' to "\"", '”' to "\"", '«' to "\"", '»' to "\"",
        '–' to "-", '—' to "-", '‑' to "-", '…' to "...", '\u00A0' to " ", '\u202F' to " ", '\t' to " ",
        '°' to "o", '[' to "(", ']' to ")", '{' to "(", '}' to ")", '~' to "-", '^' to "", '|' to "/",
        '\\' to "/", '€' to "EUR", '→' to ">", '≥' to ">=", '≤' to "<=", '•' to "-", '·' to "-",
    )

    fun isGsm(c: Char) = c in basicSet
    fun isGsm(s: String) = s.all { it in basicSet }

    /** Transforme un texte quelconque en texte GSM-7 de base, sur une seule ligne. */
    fun sanitize(input: String, singleLine: Boolean = true): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val c = if (singleLine && (ch == '\n' || ch == '\r')) ' ' else ch
            when {
                c in basicSet -> sb.append(c)
                map.containsKey(c) -> sb.append(map[c])
                else -> {
                    val n = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                        .filter { it in basicSet }
                    sb.append(n)
                }
            }
        }
        return sb.toString().replace(Regex(" {2,}"), " ").trim()
    }

    /** Nombre de SMS nécessaires pour un texte GSM-7. */
    fun parts(len: Int) = if (len <= SINGLE) 1 else (len + SEGMENT - 1) / SEGMENT

    /** Nombre maximal de caractères pour [n] SMS. */
    fun capacity(n: Int) = if (n <= 1) SINGLE else n * SEGMENT

    /** Coupe proprement (sur un espace) à [max] caractères. */
    fun truncate(text: String, max: Int): String {
        if (text.length <= max) return text
        if (max <= 1) return text.take(max)
        val cut = text.take(max - 1)
        val sp = cut.lastIndexOf(' ')
        val base = if (sp > max / 2) cut.substring(0, sp) else cut
        return base.trimEnd(' ', ',', ';', ':') + "."
    }
}
