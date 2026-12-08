package fr.meteoneigesms.proto

import java.util.Locale

/**
 * Protocole SMS.
 *
 * Requêtes (client -> serveur) :
 *   NVB <massif|lat,lon> [nbSMS]       BERA codé (réponse NB1…)
 *   NVM <lat,lon> [@altitude]          météo codée (réponse NM1…)
 *   BERA <massif|nom|lat,lon> [nbSMS]  BERA en texte clair (sans l'application)
 *   METEO <lat,lon> [@altitude]        météo en texte clair
 *   AIDE                               mode d'emploi
 * Réponses (serveur -> client) :
 *   NB1<données> <résumé en clair>      ancien format (résumé GSM lisible)
 *   NB2<données> <texte codé>           texte complet compressé par dictionnaire (TextDico)
 *   NM1<données>   NE1 <code> <message>
 * Les données binaires de NB1 et NB2 sont identiques (BeraCodec).
 * Version : NB2 = dictionnaire version 1 (TextDico.DICT_VERSION). Un nouveau dictionnaire
 * impose un nouveau préfixe (NB3…) ; NB1 et NB2 doivent rester décodables.
 *
 * Nombre de SMS demandé : 1 à 4 (MAX_SMS).
 */
sealed class Request {
    abstract val plain: Boolean
    data class BeraByMassif(val massifId: Int, val maxSms: Int, override val plain: Boolean) : Request()
    data class BeraByPoint(val lat: Double, val lon: Double, val maxSms: Int, override val plain: Boolean) : Request()
    data class MeteoAt(val lat: Double, val lon: Double, val altitude: Int?, override val plain: Boolean) : Request()
    data object Help : Request() { override val plain = true }
}

sealed class Response {
    data class BeraResp(val bera: Bera) : Response()
    data class MeteoResp(val meteo: Meteo) : Response()
    data class Error(val code: Int, val message: String) : Response()
}

object ErrorCodes {
    const val NO_BULLETIN = 1     // hors saison / pas de bulletin
    const val UNKNOWN_MASSIF = 2
    const val OUTSIDE = 3         // point hors zone couverte
    const val NETWORK = 4
    const val FORMAT = 5
    const val REFUSED = 6         // liste blanche / quota
    const val INTERNAL = 9
}

object Protocol {
    const val REQ_BERA = "NVB"
    const val REQ_METEO = "NVM"
    const val RESP_BERA = "NB1"
    const val RESP_BERA2 = "NB2"
    const val MAX_SMS = 4
    const val RESP_METEO = "NM1"
    const val RESP_ERROR = "NE1"

    private val coord = Regex("""^(-?\d{1,2}[.,]\d+)[,;/ ]+(-?\d{1,3}[.,]\d+)$""")

    fun fmt(v: Double) = String.format(Locale.ROOT, "%.4f", v)

    fun beraRequest(massifId: Int, maxSms: Int) = "$REQ_BERA $massifId ${maxSms.coerceIn(1, MAX_SMS)}"
    fun beraRequest(lat: Double, lon: Double, maxSms: Int) = "$REQ_BERA ${fmt(lat)},${fmt(lon)} ${maxSms.coerceIn(1, MAX_SMS)}"
    fun meteoRequest(lat: Double, lon: Double, altitude: Int?) =
        "$REQ_METEO ${fmt(lat)},${fmt(lon)}" + (altitude?.let { " @$it" } ?: "")

    /** Analyse un SMS entrant ; null si ce n'est pas une requête. */
    fun parseRequest(body: String): Request? {
        val t = body.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return null
        val first = t.substringBefore(' ')
        val head = Normalizer.strip(first).uppercase(Locale.ROOT)
        val rest = t.substringAfter(' ', "").trim()
        val plain: Boolean
        val isBera: Boolean
        when (head) {
            REQ_BERA -> { plain = false; isBera = true }
            REQ_METEO -> { plain = false; isBera = false }
            "BERA", "BRA", "AVALANCHE" -> { plain = true; isBera = true }
            "METEO", "MTO", "WEATHER" -> { plain = true; isBera = false }
            "AIDE", "HELP", "NV?", "?" -> return if (rest.isEmpty()) Request.Help else null
            else -> return null
        }
        if (rest.isEmpty()) return if (plain) Request.Help else null

        // Options finales : nombre de SMS et/ou @altitude
        var maxSms = if (plain) 2 else 3
        var altitude: Int? = null
        val tokens = rest.split(' ').toMutableList()
        while (tokens.size > 1) {
            val last = tokens.last()
            when {
                last.startsWith("@") && last.drop(1).toIntOrNull() != null -> { altitude = last.drop(1).toInt(); tokens.removeAt(tokens.lastIndex) }
                last.lowercase().removeSuffix("m").toIntOrNull()?.let { it >= 300 } == true && !isBera ->
                    { altitude = last.lowercase().removeSuffix("m").toInt(); tokens.removeAt(tokens.lastIndex) }
                last.toIntOrNull() in 1..MAX_SMS ->
                    { maxSms = last.toInt(); tokens.removeAt(tokens.lastIndex) }
                last.startsWith("*") && last.drop(1).toIntOrNull() in 1..MAX_SMS -> { maxSms = last.drop(1).toInt(); tokens.removeAt(tokens.lastIndex) }
                else -> break
            }
        }
        val target = tokens.joinToString(" ")
        val m = coord.find(target)
        if (m != null) {
            val lat = m.groupValues[1].replace(',', '.').toDouble()
            val lon = m.groupValues[2].replace(',', '.').toDouble()
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return if (isBera) Request.BeraByPoint(lat, lon, maxSms, plain) else Request.MeteoAt(lat, lon, altitude?.coerceIn(0, 4810), plain)
        }
        if (!isBera) return null
        val massif = Massifs.find(target) ?: return Request.BeraByMassif(-1, maxSms, plain)
        return Request.BeraByMassif(massif.id, maxSms, plain)
    }

    fun isResponse(body: String) = findResponseStart(body) >= 0

    private fun findResponseStart(body: String): Int {
        val r = Regex("""(?:^|\s)(N[BME][12])""").find(body) ?: return -1
        return r.groups[1]!!.range.first
    }

    /** Décode une réponse (SMS reçu ou texte collé). */
    fun parseResponse(raw: String): Response {
        val start = findResponseStart(raw)
        if (start < 0) throw DecodeException("aucune réponse Meteo Neige SMS reconnue (NB1, NB2, NM1 ou NE1)")
        val body = raw.substring(start).replace("\r", "").trim()
        val prefix = body.take(3)
        val after = body.drop(3)
        return when (prefix) {
            RESP_ERROR -> {
                val p = after.trim()
                val code = p.substringBefore(' ').toIntOrNull() ?: ErrorCodes.INTERNAL
                Response.Error(code, p.substringAfter(' ', "").trim())
            }
            RESP_BERA2 -> {
                // Données binaires jusqu'au premier espace, puis texte codé. Les applications SMS
                // insèrent parfois des espaces ou retours à la ligne : on les retire tous du code.
                val compact = after.trimStart()
                val payload = compact.takeWhile { Alphabet.isPayloadChar(it) }
                val code = compact.drop(payload.length).filterNot { it.isWhitespace() }
                val fields = if (code.isEmpty()) emptyMap() else TextDico.decodeFields(code)
                Response.BeraResp(BeraCodec.decodePayload(payload, "", fields))
            }
            "NM2", "NE2" -> throw DecodeException("format $prefix inconnu : mettez l'application à jour")
            RESP_METEO -> {
                val payload = after.trim().takeWhile { Alphabet.isPayloadChar(it) }
                Response.MeteoResp(MeteoCodec.decodePayload(payload))
            }
            else -> {
                // Les applis SMS peuvent insérer des retours à la ligne : on les retire de la charge.
                val compact = after.trimStart()
                val payload = compact.takeWhile { Alphabet.isPayloadChar(it) }
                val text = compact.drop(payload.length).replace('\n', ' ').trim()
                Response.BeraResp(BeraCodec.decodePayload(payload, text))
            }
        }
    }

    fun beraResponse(payload: String, text: String) = if (text.isBlank()) "$RESP_BERA$payload" else "$RESP_BERA$payload $text"
    /** Réponse NB2 : données binaires + texte codé par dictionnaire, dans [maxSms] SMS. */
    fun beraResponseCoded(payload: String, fields: Map<Int, String>, maxSms: Int): String {
        val head = RESP_BERA2 + payload + " "
        val limit = Gsm7.capacity(maxSms) - head.length
        val code = TextDico.fit(fields, limit)
        return if (code.isEmpty()) RESP_BERA2 + payload else head + code
    }

    /**
     * Code d'accès optionnel du serveur : le mot doit figurer dans le SMS (sauf en 1re position),
     * sans tenir compte de la casse ni des accents. Renvoie le SMS sans ce mot, ou null s'il manque.
     */
    fun stripAccessCode(body: String, code: String): String? {
        val want = Normalizer.strip(code.trim()).lowercase(Locale.ROOT)
        if (want.isEmpty()) return body
        val tokens = body.trim().split(Regex("\\s+"))
        val i = tokens.withIndex().indexOfFirst { (k, t) -> k > 0 && Normalizer.strip(t).lowercase(Locale.ROOT) == want }
        if (i < 0) return null
        return tokens.filterIndexed { k, _ -> k != i }.joinToString(" ")
    }

    /** Ajoute le code d'accès (s'il est défini) à la fin d'une requête. */
    fun withAccessCode(request: String, code: String): String =
        if (code.isBlank()) request else "$request ${code.trim()}"

    fun meteoResponse(payload: String) = "$RESP_METEO$payload"
    fun errorResponse(code: Int, message: String) = Gsm7.truncate(Gsm7.sanitize("$RESP_ERROR $code $message"), Gsm7.SINGLE)

    const val HELP_TEXT = "Meteo Neige SMS: envoyez BERA <massif ou lat,lon> (ex: BERA Couserans) ou METEO <lat,lon> [@altitude] (ex: METEO 45.92,6.87 @2500). Appli: NVB/NVM."
}
