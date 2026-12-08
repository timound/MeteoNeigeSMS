package fr.meteoneigesms.data

import fr.meteoneigesms.proto.Meteo
import fr.meteoneigesms.proto.MeteoDay
import fr.meteoneigesms.proto.MeteoStep
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Prévisions Open-Meteo (modèle « best_match » : AROME/ARPEGE de Météo-France sur la France).
 * Gratuit sans clé pour un usage non commercial.
 */
object OpenMeteoClient {
    private const val HOURLY = "temperature_2m,weather_code,precipitation,snowfall,wind_speed_10m,wind_direction_10m,wind_gusts_10m,freezing_level_height,cloud_cover"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,snowfall_sum,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant"

    fun url(lat: Double, lon: Double, altitude: Int?): String {
        val f = { v: Double -> String.format(Locale.ROOT, "%.4f", v) }
        return "https://api.open-meteo.com/v1/forecast?latitude=${f(lat)}&longitude=${f(lon)}" +
            (altitude?.let { "&elevation=$it" } ?: "") +
            "&hourly=$HOURLY&daily=$DAILY&timezone=Europe%2FParis&forecast_days=7"
    }

    fun fetch(lat: Double, lon: Double, altitude: Int?, stepHours: Int = 3, now: LocalDateTime = LocalDateTime.now(ZoneId.of("Europe/Paris"))): Meteo {
        val json = String(Http.get(url(lat, lon, altitude)), Charsets.UTF_8)
        return parse(json, lat, lon, stepHours, now)
    }

    private fun JsonObject.arr(k: String): JsonArray = this[k]?.jsonArray ?: JsonArray(emptyList())
    private fun JsonArray.d(i: Int): Double? = getOrNull(i)?.let { (it as? JsonPrimitive)?.doubleOrNull }

    fun parse(json: String, lat: Double, lon: Double, stepHours: Int, now: LocalDateTime): Meteo {
        val root = Json.parseToJsonElement(json).jsonObject
        root["error"]?.let { if (it.jsonPrimitive.content == "true") throw Exception(root["reason"]?.jsonPrimitive?.content ?: "erreur Open-Meteo") }
        val elevation = root["elevation"]?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val h = root["hourly"]!!.jsonObject
        val times = h.arr("time").map { LocalDateTime.parse(it.jsonPrimitive.content) }
        val temp = h.arr("temperature_2m"); val code = h.arr("weather_code"); val pr = h.arr("precipitation")
        val sn = h.arr("snowfall"); val ws = h.arr("wind_speed_10m"); val wd = h.arr("wind_direction_10m")
        val wg = h.arr("wind_gusts_10m"); val fl = h.arr("freezing_level_height"); val cc = h.arr("cloud_cover")

        val startHour = (now.hour / stepHours) * stepHours
        val start = now.toLocalDate().atTime(startHour, 0)
        var i0 = times.indexOfFirst { !it.isBefore(start) }
        if (i0 < 0) i0 = 0
        val steps = ArrayList<MeteoStep>()
        var i = i0
        while (i + stepHours <= times.size && steps.size < 31) {
            val r = i until i + stepHours
            val windIdx = r.maxByOrNull { ws.d(it) ?: -1.0 } ?: i
            val codes = r.mapNotNull { code.d(it)?.toInt() }
            steps += MeteoStep(
                temp = temp.d(i)?.roundToInt(),
                code = codes.maxOrNull(),
                precip = r.sumOf { pr.d(it) ?: 0.0 },
                snow = r.sumOf { sn.d(it) ?: 0.0 },
                wind = ws.d(windIdx)?.roundToInt(),
                dir = dir8(wd.d(windIdx)),
                gust = r.mapNotNull { wg.d(it) }.maxOrNull()?.roundToInt(),
                iso0 = fl.d(i)?.roundToInt(),
                cloud = r.mapNotNull { cc.d(it) }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            )
            i += stepHours
        }

        val d = root["daily"]!!.jsonObject
        val dTimes = d.arr("time").map { LocalDate.parse(it.jsonPrimitive.content) }
        val firstDay = start.toLocalDate().plusDays(2)
        val days = dTimes.withIndex().filter { !it.value.isBefore(firstDay) }.map { (k, _) ->
            MeteoDay(
                tmin = d.arr("temperature_2m_min").d(k)?.roundToInt(),
                tmax = d.arr("temperature_2m_max").d(k)?.roundToInt(),
                code = d.arr("weather_code").d(k)?.toInt(),
                precip = d.arr("precipitation_sum").d(k) ?: 0.0,
                snow = d.arr("snowfall_sum").d(k) ?: 0.0,
                windMax = d.arr("wind_speed_10m_max").d(k)?.roundToInt(),
                gustMax = d.arr("wind_gusts_10m_max").d(k)?.roundToInt(),
                dir = dir8(d.arr("wind_direction_10m_dominant").d(k)),
            )
        }
        return Meteo(lat, lon, elevation, times.getOrElse(i0) { start }, stepHours, steps, firstDay, days)
    }

    private fun dir8(deg: Double?): Int = if (deg == null) 0 else (((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8

    @Suppress("unused")
    private fun meanDir(degs: List<Double>): Double {
        val s = degs.sumOf { sin(Math.toRadians(it)) }; val c = degs.sumOf { cos(Math.toRadians(it)) }
        return (Math.toDegrees(atan2(s, c)) + 360) % 360
    }
}
