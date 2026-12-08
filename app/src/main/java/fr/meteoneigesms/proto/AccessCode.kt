package fr.meteoneigesms.proto

import java.security.SecureRandom

/**
 * Génération d'un code d'accès d'un mot, tiré du dictionnaire NB2 (mots français courants,
 * 6 à 10 lettres minuscules sans accent, donc faciles à taper et sans ambiguïté en SMS).
 * Les mots présents dans les noms de massifs sont exclus (ils sont utilisés dans les requêtes).
 */
object AccessCode {
    private val WORD = Regex("^[a-z]{6,10} ?$")
    private val rnd = SecureRandom()
    private val FALLBACK = listOf("edelweiss", "chamois", "bouquetin", "marmotte", "myrtille", "gentiane", "lagopede", "sapiniere")

    fun candidates(): List<String> {
        val massifWords = Massifs.all.flatMap { Normalizer.strip(it.name).lowercase().split(Regex("[^a-z]+")) }.toSet() +
            setOf("avalanche", "weather", "meteo", "bera")   // mots-clés des requêtes
        if (!TextDico.isLoaded) return FALLBACK
        return (0 until TextDico.size).map { TextDico.entry(it) }
            .filter { WORD.matches(it) }.map { it.trim() }
            .filter { it !in massifWords }.distinct()
    }

    fun generate(): String { val c = candidates(); return c[rnd.nextInt(c.size)] }
}
