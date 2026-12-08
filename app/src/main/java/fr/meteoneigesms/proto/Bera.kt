package fr.meteoneigesms.proto

import java.time.LocalDate

/** Contenu d'un BERA tel qu'il est transmis par SMS (valeurs déjà arrondies au pas du codage). */
data class Bera(
    val massifId: Int,
    val validDate: LocalDate,          // jour concerné par l'estimation
    val bulletinDate: LocalDate,       // jour de rédaction
    val bulletinHour: Int,
    val amendment: Boolean,
    val risk1: Int,                    // 0 = non renseigné, 1..5
    val evol1: Int,                    // 0 = pas d'évolution dans la journée
    val locType: Int,                  // 0 aucune, 1 altitude, 2 E/O, 3 S/N
    val altitude: Int?,                // limite (m) si locType = 1
    val risk2: Int,
    val evol2: Int,
    val riskMax: Int,
    val riskMaxJ2: Int,
    val slopes: Int,                   // bit 7 = N, 6 = NE ... 0 = NW
    val sat1: Int,
    val sat2: Int,
    val avis: Int,                     // 0 aucun, 1 « FORT RISQUE D'AVALANCHE », 2 autre avis
    val snowLimitS: Int?,
    val snowLimitN: Int?,
    val snowLevels: List<SnowLevel>,
    val freshAlt: Int?,
    val freshStart: LocalDate,
    val fresh: List<FreshSnow>,
    val windAlt1: Int?,
    val windAlt2: Int?,
    val meteoStartHour: Int,           // heure (depuis la veille 00 h) de la 1re échéance
    val meteo: List<BeraMeteo>,
    val history: List<Int>,            // risque maxi des 7 jours précédents (le plus ancien d'abord)
    val text: String = "",            // résumé en clair (NB1)
    /** Texte complet par champ (NB2, indices TextDico.F_*) ; vide en NB1. */
    val fields: Map<Int, String> = emptyMap(),
) {
    fun slope(i: Int) = (slopes shr (7 - i)) and 1 == 1
    val massifName get() = Massifs.name(massifId)
}

data class SnowLevel(val alt: Int, val north: Int?, val south: Int?)
data class FreshSnow(val min: Int?, val max: Int?, val rain: Int?)
data class BeraMeteo(
    val ff1: Int?, val dd1: Int?, val ff2: Int?, val dd2: Int?,
    val iso0: Int?, val rainSnow: Int?, val ts: Int?, val cloudSea: Int?,
)

/** Textes complets (non transmis) utilisés pour le résumé par IA. */
data class BeraTexts(
    val title: String,
    val stability: String,
    val quality: String,
    val resume: String,
    val accidentel: String,
    val naturel: String,
    val j2Comment: String,
    val meteoComment: String,
    val pentesComment: String,
    val riskComment: String,
)
