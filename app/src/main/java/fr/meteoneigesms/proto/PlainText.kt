package fr.meteoneigesms.proto

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Réponses en texte clair pour les téléphones sans l'application. */
object PlainText {
    private val dm = DateTimeFormatter.ofPattern("dd/MM")
    private val dayFmt = DateTimeFormatter.ofPattern("EEE", Locale.FRENCH)

    fun riskPart(b: Bera): String {
        fun r(v: Int, e: Int) = if (e > 0 && e != v) "$v>$e" else "$v"
        return when (b.locType) {
            1 -> "Risque ${b.riskMax}/5: <${b.altitude}m ${r(b.risk1, b.evol1)}, >${b.altitude}m ${r(b.risk2, b.evol2)}"
            2 -> "Risque ${b.riskMax}/5: E ${r(b.risk1, b.evol1)}, O ${r(b.risk2, b.evol2)}"
            3 -> "Risque ${b.riskMax}/5: S ${r(b.risk1, b.evol1)}, N ${r(b.risk2, b.evol2)}"
            else -> "Risque ${r(b.risk1.takeIf { it > 0 } ?: b.riskMax, b.evol1)}/5"
        }
    }

    fun slopesPart(b: Bera): String {
        if (b.slopes == 0) return "Pentes: aucune"
        if (b.slopes == 0xFF) return "Pentes: toutes"
        return "Pentes: " + (0..7).filter { b.slope(it) }.joinToString(",") { Labels.SLOPES_FR[it] }
    }

    /** En-tête d'une réponse BERA en clair (le résumé suit). */
    fun beraHeader(b: Bera): String {
        val sb = StringBuilder()
        sb.append("BERA ${b.massifName} ${b.validDate.format(dm)}")
        if (b.amendment) sb.append(" (amende)")
        sb.append(". ")
        if (b.avis == 1) sb.append("FORT RISQUE D'AVALANCHE. ")
        sb.append(riskPart(b)).append(". ")
        sb.append(slopesPart(b)).append(". ")
        if (b.riskMaxJ2 > 0) sb.append("J+2: ${b.riskMaxJ2}. ")
        val sat = listOf(b.sat1, b.sat2).filter { it in 1..5 }.joinToString("+") { Labels.SAT_SHORT[it]!! }
        if (sat.isNotEmpty()) sb.append("Pb: $sat. ")
        b.snowLevels.lastOrNull()?.let { l ->
            sb.append("Neige ${l.alt}m N${l.north ?: "?"} S${l.south ?: "?"}cm. ")
        }
        return Gsm7.sanitize(sb.toString())
    }

    fun meteo(m: Meteo, maxChars: Int = Gsm7.SINGLE): String {
        val head = "Meteo ${Protocol.fmt(m.lat).dropLast(2)},${Protocol.fmt(m.lon).dropLast(2)}" +
            (m.elevation?.let { " ${it}m" } ?: "") + ":"
        val sb = StringBuilder(head)
        // Pas de 6 h sur 24 h, puis jours suivants
        val every = (6 / m.stepHours).coerceAtLeast(1)
        for (i in m.steps.indices step every) {
            val s = m.steps[i]
            val t = m.stepTime(i)
            val piece = " ${t.hour}h ${Labels.WMO_SHORT[s.code] ?: "?"} ${s.temp ?: "?"}C" +
                (if (s.snow >= 0.5) " ${s.snow.roundToInt()}cm" else if (s.precip >= 0.5) " ${s.precip.roundToInt()}mm" else "") +
                " V${s.wind ?: "?"}${Labels.SLOPES_FR[s.dir]}" + (s.iso0?.let { " i$it" } ?: "") + ";"
            if (sb.length + piece.length > maxChars) return Gsm7.sanitize(sb.toString())
            sb.append(piece)
        }
        for ((k, d) in m.days.withIndex()) {
            val day = m.firstDay.plusDays(k.toLong()).format(dayFmt).take(2)
            val piece = " $day ${Labels.WMO_SHORT[d.code] ?: "?"} ${d.tmin}/${d.tmax}C" +
                (if (d.snow >= 1) " ${d.snow.roundToInt()}cm" else "") + ";"
            if (sb.length + piece.length > maxChars) break
            sb.append(piece)
        }
        return Gsm7.sanitize(sb.toString())
    }
}
