package fr.meteoneigesms.proto

object Labels {
    /** Situations avalancheuses typiques (SAT1/SAT2 du BRA). */
    val SAT = mapOf(
        1 to "Neige fraîche",
        2 to "Neige ventée",
        3 to "Sous-couche fragile persistante",
        4 to "Neige humide",
        5 to "Avalanches de fond",
        6 to "Pas de situation prédominante",
    )
    val SAT_SHORT = mapOf(1 to "fraiche", 2 to "ventee", 3 to "couche fragile", 4 to "humide", 5 to "fond", 6 to "aucune")

    val RISK_WORD = mapOf(1 to "Faible", 2 to "Limité", 3 to "Marqué", 4 to "Fort", 5 to "Très fort")

    /** Directions de vent du BRA (index codé sur 4 bits). */
    val DIRS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO", "Vrb")
    fun dirIndex(s: String?): Int? {
        val v = s?.trim()?.uppercase() ?: return null
        return when (v) {
            "" -> null
            "VRB", "_", "VAR" -> 8
            "W" -> 6; "SW" -> 5; "NW" -> 7
            else -> DIRS.indexOfFirst { it.uppercase() == v }.takeIf { it >= 0 }
        }
    }

    /** Orientations de la rose des pentes, dans l'ordre des bits (bit 7 = N). */
    val SLOPES = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val SLOPES_FR = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")

    /** Codes « temps sensible » du BRA. */
    val TS_CODES = listOf(0, 1, 2, 3, 4, 6, 7, 32, 38, 51, 52, 53, 58, 59, 61, 62, 63, 70, 71, 77, 80, 81, 85, 90, 99)
    val TS_LABEL = mapOf(
        0 to "Clair", 1 to "Peu nuageux", 2 to "Nuageux", 3 to "Très nuageux", 4 to "Couvert",
        6 to "Voilé", 7 to "Mer de nuages", 32 to "Brouillard", 38 to "Brouillard givrant",
        51 to "Pluie faible", 52 to "Pluie", 53 to "Pluie forte", 58 to "Pluie et neige", 59 to "Pluie verglaçante",
        61 to "Neige faible", 62 to "Neige", 63 to "Neige forte", 70 to "Averses", 71 to "Rares averses",
        77 to "Averses pluie/neige", 80 to "Averses de neige", 81 to "Rares averses de neige",
        85 to "Averses de grêle", 90 to "Orages", 99 to "Orages violents",
    )
    const val TS_UNKNOWN_INDEX = 30

    /** Codes météo WMO renvoyés par Open-Meteo. */
    val WMO_CODES = listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)
    val WMO_LABEL = mapOf(
        0 to "Ciel clair", 1 to "Peu nuageux", 2 to "Éclaircies", 3 to "Couvert",
        45 to "Brouillard", 48 to "Brouillard givrant", 51 to "Bruine faible", 53 to "Bruine",
        55 to "Bruine forte", 56 to "Bruine verglaçante", 57 to "Bruine verglaçante forte",
        61 to "Pluie faible", 63 to "Pluie", 65 to "Pluie forte", 66 to "Pluie verglaçante",
        67 to "Forte pluie verglaçante", 71 to "Neige faible", 73 to "Neige", 75 to "Neige forte",
        77 to "Grésil", 80 to "Averses faibles", 81 to "Averses", 82 to "Averses violentes",
        85 to "Averses de neige", 86 to "Fortes averses de neige", 95 to "Orage",
        96 to "Orage et grêle", 99 to "Orage violent et grêle",
    )
    /** Libellé court (SMS en clair, cases du tableau). */
    val WMO_SHORT = mapOf(
        0 to "Soleil", 1 to "PeuNuag", 2 to "Eclairc", 3 to "Couvert", 45 to "Brouill", 48 to "Brouill",
        51 to "Bruine", 53 to "Bruine", 55 to "Bruine", 56 to "Verglas", 57 to "Verglas", 61 to "Pluie-",
        63 to "Pluie", 65 to "Pluie+", 66 to "Verglas", 67 to "Verglas", 71 to "Neige-", 73 to "Neige",
        75 to "Neige+", 77 to "Gresil", 80 to "Avers-", 81 to "Averses", 82 to "Avers+", 85 to "AvNeige",
        86 to "AvNeige+", 95 to "Orage", 96 to "Orage", 99 to "Orage+",
    )

    fun wmoLabel(code: Int?) = code?.let { WMO_LABEL[it] } ?: "—"
    fun tsLabel(code: Int?) = code?.let { TS_LABEL[it] ?: "Code $it" } ?: "—"

    fun dir8(deg: Int?): String = if (deg == null) "—" else SLOPES_FR[((deg % 360 + 22) / 45) % 8]
}
