package fr.meteoneigesms.proto

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class Meteo(
    val lat: Double,
    val lon: Double,
    val elevation: Int?,
    val start: LocalDateTime,      // heure locale (Europe/Paris) du 1er pas
    val stepHours: Int,            // 1, 2, 3 ou 6
    val steps: List<MeteoStep>,
    val firstDay: LocalDate,
    val days: List<MeteoDay>,
) {
    fun stepTime(i: Int): LocalDateTime = start.plusHours((i * stepHours).toLong())
}

data class MeteoStep(
    val temp: Int?,       // °C
    val code: Int?,       // WMO
    val precip: Double,   // mm sur le pas
    val snow: Double,     // cm sur le pas
    val wind: Int?,       // km/h (vent moyen maxi sur le pas)
    val dir: Int,         // 0..7 (N, NE, ...), direction d'où vient le vent
    val gust: Int?,       // km/h
    val iso0: Int?,       // m
    val cloud: Int?,      // %
)

data class MeteoDay(
    val tmin: Int?, val tmax: Int?, val code: Int?, val precip: Double, val snow: Double,
    val windMax: Int?, val gustMax: Int?, val dir: Int,
)

/** Format binaire météo (version 1, préfixe SMS « NM1 »), conçu pour tenir dans 1 SMS. */
object MeteoCodec {
    private val P_STEP = doubleArrayOf(0.0, 0.1, 0.3, 0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0, 7.0, 10.0, 15.0, 20.0, 30.0, 50.0)
    private val S_STEP = doubleArrayOf(0.0, 0.2, 0.5, 1.0, 2.0, 3.0, 4.0, 5.0, 7.0, 10.0, 12.0, 15.0, 20.0, 25.0, 30.0, 40.0)
    private val P_DAY = doubleArrayOf(0.0, 0.1, 0.3, 0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 12.0, 15.0, 18.0,
        20.0, 25.0, 30.0, 35.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0, 120.0, 150.0, 200.0, 250.0, 300.0)
    private val S_DAY = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 3.0, 5.0, 7.0, 10.0, 15.0, 20.0, 30.0, 40.0, 50.0, 70.0, 100.0, 150.0)
    private val STEP_HOURS = intArrayOf(1, 2, 3, 6)

    private fun q(table: DoubleArray, v: Double): Int {
        if (v < 0.05) return 0
        var best = 1; var bd = Double.MAX_VALUE
        for (i in 1 until table.size) { val d = abs(table[i] - v); if (d < bd) { bd = d; best = i } }
        return best
    }

    private fun wmoIndex(c: Int?): Int = if (c == null) 31 else Labels.WMO_CODES.indexOf(c).let { if (it < 0) 30 else it }
    private fun wmoCode(i: Int): Int? = when { i == 31 -> null; i < Labels.WMO_CODES.size -> Labels.WMO_CODES[i]; else -> 3 }

    fun encodePayload(m: Meteo): String {
        val w = BitWriter()
        w.clamp(((m.lat - 41.0) * 1000).roundToInt(), 14)
        w.clamp(((m.lon + 6.0) * 1000).roundToInt(), 15)
        w.opt(m.elevation, 13)
        w.clamp(ChronoUnit.DAYS.between(BeraCodec.EPOCH, m.start.toLocalDate()).toInt(), 13)
        w.clamp(m.start.hour, 5)
        w.write(STEP_HOURS.indexOf(m.stepHours).coerceAtLeast(0), 2)
        val st = m.steps.take(31)
        w.write(st.size, 5)
        w.clamp(ChronoUnit.DAYS.between(m.start.toLocalDate(), m.firstDay).toInt(), 2)
        val ds = m.days.take(7)
        w.write(ds.size, 3)
        for (s in st) {
            w.opt(s.temp, 7, 1, -40)
            w.write(wmoIndex(s.code), 5)
            w.write(q(P_STEP, s.precip), 4)
            w.write(q(S_STEP, s.snow), 4)
            w.opt(s.wind, 5, 5)
            w.write(s.dir and 7, 3)
            w.opt(s.gust, 5, 5)
            w.opt(s.iso0, 6, 100)
            w.clamp(((s.cloud ?: 0) * 7.0 / 100).roundToInt(), 3)
        }
        for (d in ds) {
            w.opt(d.tmin, 7, 1, -40); w.opt(d.tmax, 7, 1, -40)
            w.write(wmoIndex(d.code), 5)
            w.write(q(P_DAY, d.precip), 5)
            w.write(q(S_DAY, d.snow), 4)
            w.opt(d.windMax, 5, 5); w.opt(d.gustMax, 5, 5)
            w.write(d.dir and 7, 3)
        }
        return w.toPayload()
    }

    /** Réduit jours puis pas jusqu'à tenir dans [maxChars] caractères de charge utile. */
    fun encodeFitting(m: Meteo, maxChars: Int): String {
        var cur = m
        while (true) {
            val p = encodePayload(cur)
            if (p.length <= maxChars) return p
            cur = when {
                cur.days.size > 2 && cur.steps.size <= 16 -> cur.copy(days = cur.days.dropLast(1))
                cur.steps.size > 8 -> cur.copy(steps = cur.steps.dropLast(1))
                cur.days.isNotEmpty() -> cur.copy(days = cur.days.dropLast(1))
                cur.steps.size > 1 -> cur.copy(steps = cur.steps.dropLast(1))
                else -> return p
            }
        }
    }

    fun decodePayload(payload: String): Meteo = BitReader.decodeWith(payload) { r ->
        val lat = r.read(14) / 1000.0 + 41.0
        val lon = r.read(15) / 1000.0 - 6.0
        val elev = r.opt(13)
        val date = BeraCodec.EPOCH.plusDays(r.read(13).toLong())
        val hour = r.read(5)
        val stepH = STEP_HOURS[r.read(2)]
        val nSteps = r.read(5)
        val firstDay = date.plusDays(r.read(2).toLong())
        val nDays = r.read(3)
        val steps = List(nSteps) {
            MeteoStep(
                temp = r.opt(7, 1, -40), code = wmoCode(r.read(5)),
                precip = P_STEP[r.read(4)], snow = S_STEP[r.read(4)],
                wind = r.opt(5, 5), dir = r.read(3), gust = r.opt(5, 5), iso0 = r.opt(6, 100),
                cloud = (r.read(3) * 100.0 / 7).roundToInt(),
            )
        }
        val days = List(nDays) {
            MeteoDay(
                tmin = r.opt(7, 1, -40), tmax = r.opt(7, 1, -40), code = wmoCode(r.read(5)),
                precip = P_DAY[r.read(5)], snow = S_DAY[r.read(4)],
                windMax = r.opt(5, 5), gustMax = r.opt(5, 5), dir = r.read(3),
            )
        }
        Meteo(lat, lon, elev, date.atTime(hour.coerceIn(0, 23), 0), stepH, steps, firstDay, days)
    }
}
