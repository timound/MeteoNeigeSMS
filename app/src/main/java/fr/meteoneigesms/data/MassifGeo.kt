package fr.meteoneigesms.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.cos
import kotlin.math.sqrt

/** Contours des massifs (GeoJSON, Licence Ouverte) : position -> massif. */
class MassifGeo(geojson: String) {
    private class Shape(val id: Int, val rings: List<DoubleArray>) // anneaux : lon,lat,lon,lat…

    private val shapes: List<Shape>

    init {
        val root = Json.parseToJsonElement(geojson).jsonObject
        shapes = root["features"]!!.jsonArray.mapNotNull { f ->
            val o = f.jsonObject
            val id = o["properties"]?.jsonObject?.get("code")?.jsonPrimitive?.int ?: return@mapNotNull null
            val g = o["geometry"]?.jsonObject ?: return@mapNotNull null
            val coords = g["coordinates"]!!.jsonArray
            val polys: List<JsonArray> = when (g["type"]!!.jsonPrimitive.content) {
                "Polygon" -> listOf(coords)
                "MultiPolygon" -> coords.map { it.jsonArray }
                else -> emptyList()
            }
            val rings = polys.flatMap { p ->
                p.map { ring ->
                    val pts = ring.jsonArray
                    DoubleArray(pts.size * 2) { k ->
                        pts[k / 2].jsonArray[k % 2].jsonPrimitive.double
                    }
                }
            }
            Shape(id, rings)
        }
    }

    private fun inRing(r: DoubleArray, x: Double, y: Double): Boolean {
        var inside = false
        var j = r.size / 2 - 1
        for (i in 0 until r.size / 2) {
            val xi = r[2 * i]; val yi = r[2 * i + 1]; val xj = r[2 * j]; val yj = r[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Massif contenant le point (règle pair-impair, gère les trous). */
    fun massifAt(lat: Double, lon: Double): Int? =
        shapes.firstOrNull { s -> s.rings.count { inRing(it, lon, lat) } % 2 == 1 }?.id

    /** Massif contenant le point, sinon le plus proche à moins de [maxKm] km. */
    fun nearest(lat: Double, lon: Double, maxKm: Double = 15.0): Int? {
        massifAt(lat, lon)?.let { return it }
        val kx = 111.32 * cos(Math.toRadians(lat)); val ky = 110.57
        var best: Int? = null; var bd = maxKm
        for (s in shapes) for (r in s.rings) for (i in 0 until r.size / 2) {
            val dx = (r[2 * i] - lon) * kx; val dy = (r[2 * i + 1] - lat) * ky
            val d = sqrt(dx * dx + dy * dy)
            if (d < bd) { bd = d; best = s.id }
        }
        return best
    }
}
