package fr.meteoneigesms.server

import fr.meteoneigesms.proto.BeraTexts
import fr.meteoneigesms.proto.Gsm7

/** Résumé en clair (format NB1 et réponses texte clair), extrait du bulletin, sans IA. */
object Summary {

    /** Résumé sans IA : titre + déclenchements + tendance, tronqués au budget. */
    fun extractive(t: BeraTexts, budget: Int): String {
        fun sentence(s: String): String {
            val x = s.trim().trimEnd('.')
            if (x.isEmpty()) return ""
            val letters = x.filter { it.isLetter() }
            val upper = letters.isNotEmpty() && letters.count { it.isUpperCase() } > letters.length * 0.7
            val y = if (upper) x.lowercase().replaceFirstChar { it.uppercase() } else x
            return "$y."
        }
        val parts = listOf(
            sentence(t.title),
            t.accidentel.takeIf { it.isNotBlank() }?.let { "Decl: " + sentence(it) } ?: "",
            t.naturel.takeIf { it.isNotBlank() }?.let { "Spont: " + sentence(it) } ?: "",
            t.j2Comment.takeIf { it.isNotBlank() }?.let { "J+2: " + sentence(it) } ?: "",
        ).filter { it.isNotBlank() }
        // On ajoute les morceaux entiers tant qu'ils tiennent ; seul le premier peut être tronqué.
        val sb = StringBuilder()
        for ((i, part) in parts.map { Gsm7.sanitize(it) }.withIndex()) {
            val sep = if (sb.isEmpty()) "" else " "
            if (sb.length + sep.length + part.length <= budget) sb.append(sep).append(part)
            else if (i == 0) { sb.append(Gsm7.truncate(part, budget)); break }
            else if (budget - sb.length > 60) { sb.append(sep).append(Gsm7.truncate(part, budget - sb.length - sep.length)); break }
            else break
        }
        return sb.toString()
    }
}
