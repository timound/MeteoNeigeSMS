package fr.meteoneigesms.server

import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.FetchedBra
import fr.meteoneigesms.data.HttpException
import fr.meteoneigesms.data.MassifGeo
import fr.meteoneigesms.data.NoBulletinException
import fr.meteoneigesms.data.OpenMeteoClient
import fr.meteoneigesms.proto.BeraCodec
import fr.meteoneigesms.proto.ErrorCodes
import fr.meteoneigesms.proto.Gsm7
import fr.meteoneigesms.proto.Massifs
import fr.meteoneigesms.proto.MeteoCodec
import fr.meteoneigesms.proto.PlainText
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Request
import fr.meteoneigesms.store.BraCache
import fr.meteoneigesms.store.CachedBra
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class ServerReply(val text: String, val note: String = "")

/**
 * Transforme une requête en texte de réponse. Indépendant d'Android (testable),
 * hormis l'envoi qui est fait par l'appelant.
 */
class ServerEngine(
    private val fetcher: BraFetcher,
    private val geo: () -> MassifGeo,
    private val maxSmsCap: () -> Int,
    /** true : ancien format NB1 (résumé en clair) ; false : NB2 (texte complet codé). */
    private val useNb1: () -> Boolean = { false },
    private val cache: BraCache? = null,
    private val fetchFn: (Int) -> FetchedBra = { fetcher.fetch(it) },
) {
    private val fallbackMem = ConcurrentHashMap<Int, CachedBra>()
    private val cacheMs = 20 * 60 * 1000L

    fun clearCache() {
        fallbackMem.clear()
        cache?.clearMemory()
    }

    private fun getCached(massifId: Int): CachedBra? = cache?.get(massifId) ?: fallbackMem[massifId]

    private fun putCached(massifId: Int, bra: FetchedBra, now: Long): CachedBra {
        return if (cache != null) cache.put(massifId, bra, now)
        else CachedBra(now, bra).also { fallbackMem[massifId] = it }
    }

    private fun bra(massifId: Int): FetchedBra {
        val now = System.currentTimeMillis()
        val cached = getCached(massifId)
        if (cached != null && now - cached.fetchedAt < cacheMs) return cached.bra
        return try {
            val fresh = fetchFn(massifId)
            putCached(massifId, fresh, now).bra
        } catch (e: Exception) {
            if (cached != null) cached.bra.copy(source = "${cached.bra.source} (cache local)")
            else throw e
        }
    }

    fun handle(req: Request): ServerReply = try {
        when (req) {
            is Request.Help -> ServerReply(Protocol.HELP_TEXT)
            is Request.BeraByMassif -> bera(req.massifId, req.maxSms, req.plain)
            is Request.BeraByPoint -> {
                val id = geo().nearest(req.lat, req.lon)
                    ?: return ServerReply(err(req.plain, ErrorCodes.OUTSIDE, "point hors des massifs couverts par le BERA"))
                bera(id, req.maxSms, req.plain)
            }
            is Request.MeteoAt -> meteo(req)
        }
    } catch (e: NoBulletinException) {
        ServerReply(err(req.plain, ErrorCodes.NO_BULLETIN, e.message ?: "pas de bulletin"), e.message ?: "")
    } catch (e: HttpException) {
        ServerReply(err(req.plain, ErrorCodes.NETWORK, "serveur de donnees indisponible (${e.code})"), e.message ?: "")
    } catch (e: IOException) {
        ServerReply(err(req.plain, ErrorCodes.NETWORK, "pas de connexion internet sur le serveur"), e.message ?: "")
    } catch (e: Exception) {
        ServerReply(err(req.plain, ErrorCodes.INTERNAL, "erreur: ${e.message?.take(80)}"), e.stackTraceToString().take(500))
    }

    private fun err(plain: Boolean, code: Int, msg: String) =
        if (plain) Gsm7.truncate(Gsm7.sanitize("Meteo Neige SMS: $msg"), Gsm7.SINGLE) else Protocol.errorResponse(code, msg)

    private fun bera(massifId: Int, askedSms: Int, plain: Boolean): ServerReply {
        if (Massifs.byId(massifId) == null) return ServerReply(err(plain, ErrorCodes.UNKNOWN_MASSIF, "massif inconnu. Ex: BERA Couserans ou BERA 69"))
        val nSms = askedSms.coerceIn(1, maxSmsCap().coerceIn(1, Protocol.MAX_SMS))
        val fetched = bra(massifId)
        val p = fetched.parsed
        val capacity = Gsm7.capacity(nSms)
        val payload = if (plain) "" else BeraCodec.encodePayload(p.bera)
        if (!plain && !useNb1()) {
            val full = Protocol.beraResponseCoded(payload, p.fields, nSms)
            return ServerReply(full, "source: ${fetched.source} ; NB2 ${full.length} car.")
        }
        val head = if (plain) PlainText.beraHeader(p.bera) else Protocol.RESP_BERA + payload
        val budget = capacity - head.length - 1
        val text = Summary.extractive(p.texts, budget)
        val full = if (text.isBlank()) head else "$head $text"
        return ServerReply(full.take(capacity), "source: ${fetched.source} ; " + if (plain) "texte clair" else "NB1")
    }

    private fun meteo(req: Request.MeteoAt): ServerReply {
        if (req.lat !in 41.0..57.0 || req.lon !in -6.0..26.0)
            return ServerReply(err(req.plain, ErrorCodes.OUTSIDE, "point hors zone (France et pays voisins)"))
        val m = OpenMeteoClient.fetch(req.lat, req.lon, req.altitude)
        return if (req.plain) ServerReply(PlainText.meteo(m), "Open-Meteo")
        else ServerReply(Protocol.meteoResponse(MeteoCodec.encodeFitting(m, Gsm7.SINGLE - 3)), "Open-Meteo")
    }
}
