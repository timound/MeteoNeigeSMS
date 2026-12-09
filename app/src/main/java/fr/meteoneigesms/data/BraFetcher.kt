package fr.meteoneigesms.data

import fr.meteoneigesms.proto.Massifs
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.time.LocalDate
import java.time.ZoneId

class NoBulletinException(msg: String) : Exception(msg)

data class FetchedBra(val parsed: ParsedBra, val source: String, val xml: ByteArray = ByteArray(0))

/**
 * Récupère le BRA d'un massif :
 *  1. API officielle DPBRA (clé gratuite du portail Météo-France), à jour dès la diffusion ;
 *  2. en secours, archive publique data.gouv.fr (sans clé, mais publiée avec ~1 à 2 jours de retard).
 */
class BraFetcher(private val apiKeyProvider: () -> String?) {
    companion object {
        const val API = "https://public-api.meteofrance.fr/public/DPBRA/v1/massif/BRA"
        const val ARCHIVE = "https://files.data.gouv.fr/meteofrance/data/BULLETIN/BRA"
        val PARIS: ZoneId = ZoneId.of("Europe/Paris")
    }

    fun fetch(massifId: Int): FetchedBra {
        val key = apiKeyProvider()?.trim().orEmpty()
        var apiError: Exception? = null
        if (key.isNotEmpty()) {
            try {
                val bytes = Http.get("$API?id-massif=$massifId&format=xml", mapOf("apikey" to key, "Accept" to "*/*"))
                return FetchedBra(BraXmlParser.parse(ByteArrayInputStream(bytes)), "API Météo-France", bytes)
            } catch (e: HttpException) {
                if (e.code == 404) throw NoBulletinException("pas de bulletin publié (hors saison ?)")
                apiError = e
            } catch (e: Exception) { apiError = e }
        }
        try {
            return fetchArchive(massifId)
        } catch (e: NoBulletinException) {
            if (apiError != null) throw Exception("API: ${apiError.message} ; archive: ${e.message}")
            throw e
        }
    }

    fun fetchArchive(massifId: Int): FetchedBra {
        val massif = Massifs.byId(massifId) ?: throw NoBulletinException("massif inconnu")
        val today = LocalDate.now(PARIS)
        val target = Massifs.norm(massif.fileName)
        for (back in 0..6) {
            val d = today.minusDays(back.toLong())
            val dir = "$ARCHIVE/%04d/%02d/%02d/xml/".format(d.year, d.monthValue, d.dayOfMonth)
            val html = try { String(Http.get(dir, timeoutMs = 15000)) } catch (e: HttpException) { continue }
            val files = Regex("""href="([^"]+?/xml/([^"/]+)_(\d{14})\.xml)"""").findAll(html).mapNotNull { m ->
                val name = URLDecoder.decode(m.groupValues[2], "UTF-8")
                if (Massifs.norm(name) == target) m.groupValues[1] to m.groupValues[3] else null
            }.toList()
            val best = files.maxByOrNull { it.second } ?: continue
            val url = if (best.first.startsWith("http")) best.first else "https://files.data.gouv.fr" + best.first
            val bytes = Http.get(url)
            return FetchedBra(BraXmlParser.parse(ByteArrayInputStream(bytes)), "archive data.gouv.fr (différée)", bytes)
        }
        throw NoBulletinException("aucun bulletin trouvé dans l'archive (7 derniers jours)")
    }
}
