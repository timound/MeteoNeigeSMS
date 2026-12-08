package fr.meteoneigesms.data

import fr.meteoneigesms.proto.Bera
import fr.meteoneigesms.proto.BeraMeteo
import fr.meteoneigesms.proto.BeraTexts
import fr.meteoneigesms.proto.FreshSnow
import fr.meteoneigesms.proto.Labels
import fr.meteoneigesms.proto.SnowLevel
import fr.meteoneigesms.proto.TextDico
import org.w3c.dom.Element
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import javax.xml.parsers.DocumentBuilderFactory

class BraParseException(msg: String) : Exception(msg)

/** [fields] : texte complet par champ pour NB2 (indices TextDico.F_*). */
data class ParsedBra(
    val bera: Bera,
    val texts: BeraTexts,
    val bulletinDateTime: LocalDateTime,
    val fields: Map<Int, String> = emptyMap(),
)

/** Lecture du XML « BULLETINS_NEIGE_AVALANCHE » de Météo-France. */
object BraXmlParser {

    fun parse(input: InputStream): ParsedBra {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        val doc = try { f.newDocumentBuilder().parse(input) } catch (e: Exception) { throw BraParseException("XML illisible : ${e.message}") }
        // Deux structures : racine BULLETINS_NEIGE_AVALANCHE, ou Bulletins/BULLETINS_NEIGE_AVALANCHE.
        var root = doc.documentElement
        if (root.tagName == "Bulletins") root = root.child("BULLETINS_NEIGE_AVALANCHE")
            ?: throw BraParseException("Bulletins sans BULLETINS_NEIGE_AVALANCHE")
        if (root.tagName != "BULLETINS_NEIGE_AVALANCHE") throw BraParseException("document inattendu : ${root.tagName}")
        return parse(root)
    }

    private fun Element.child(name: String): Element? {
        val nl = childNodes
        for (i in 0 until nl.length) { val n = nl.item(i); if (n is Element && n.tagName == name) return n }
        return null
    }
    private fun Element.children(name: String): List<Element> {
        val out = ArrayList<Element>(); val nl = childNodes
        for (i in 0 until nl.length) { val n = nl.item(i); if (n is Element && n.tagName == name) out.add(n) }
        return out
    }
    private fun Element.path(vararg names: String): Element? {
        var e: Element? = this
        for (n in names) e = e?.child(n)
        return e
    }
    private fun Element.attrInt(name: String): Int? = getAttribute(name).trim().toIntOrNull()
    private fun Element?.text(): String = this?.textContent?.replace("\r", "")?.trim() ?: ""

    private fun dateTime(s: String): LocalDateTime? = runCatching { LocalDateTime.parse(s.trim()) }.getOrNull()

    private fun parse(root: Element): ParsedBra {
        val id = root.attrInt("ID") ?: throw BraParseException("ID de massif absent")
        val bulletinDt = dateTime(root.getAttribute("DATEBULLETIN")) ?: throw BraParseException("DATEBULLETIN absente")
        val validDt = dateTime(root.getAttribute("DATEVALIDITE")) ?: bulletinDt.plusDays(1)
        val validDate = validDt.toLocalDate()
        val amendment = root.getAttribute("AMENDEMENT").equals("true", true) ||
            root.getAttribute("TYPEBULLETIN").equals("AMENDEMENT", true)

        val cart = root.child("CARTOUCHERISQUE") ?: throw BraParseException("CARTOUCHERISQUE absent (bulletin vide ?)")
        val risk = cart.child("RISQUE") ?: throw BraParseException("RISQUE absent")
        val loc1 = risk.getAttribute("LOC1").trim()
        val locType = when {
            loc1.startsWith("<") || loc1.startsWith(">") -> 1
            loc1.equals("E", true) || loc1.equals("W", true) || loc1.equals("O", true) -> 2
            loc1.equals("S", true) || loc1.equals("N", true) -> 3
            else -> 0
        }
        val altitude = risk.attrInt("ALTITUDE") ?: loc1.trim('<', '>').toIntOrNull()
        val risk1 = risk.attrInt("RISQUE1") ?: 0
        val riskMax = risk.attrInt("RISQUEMAXI") ?: risk1
        // Normalisation : pour E/O et S/N, risk1 = E (resp. S), risk2 = O (resp. N)
        var r1 = risk1; var e1 = risk.attrInt("EVOLURISQUE1") ?: 0
        var r2 = risk.attrInt("RISQUE2") ?: 0; var e2 = risk.attrInt("EVOLURISQUE2") ?: 0
        if ((locType == 2 && (loc1.equals("W", true) || loc1.equals("O", true))) || (locType == 3 && loc1.equals("N", true))) {
            r1 = r2.also { r2 = r1 }; e1 = e2.also { e2 = e1 }
        }
        if (locType == 1 && loc1.startsWith(">")) { r1 = r2.also { r2 = r1 }; e1 = e2.also { e2 = e1 } }

        val pente = cart.child("PENTE")
        var slopes = 0
        Labels.SLOPES.forEachIndexed { i, k -> if (pente?.getAttribute(k).equals("true", true)) slopes = slopes or (1 shl (7 - i)) }

        val avisTxt = cart.child("AVIS").text()
        val avis = when {
            avisTxt.isEmpty() -> 0
            avisTxt.contains("FORT RISQUE", true) -> 1
            else -> 2
        }

        val stab = root.child("STABILITE")
        val sat = stab?.child("SitAvalTyp")
        val sat1 = sat?.attrInt("SAT1") ?: 0
        val sat2 = sat?.attrInt("SAT2") ?: 0

        val enn = root.child("ENNEIGEMENT")
        val levels = enn?.children("NIVEAU")?.mapNotNull { n ->
            n.attrInt("ALTI")?.let { SnowLevel(it, n.attrInt("N"), n.attrInt("S")) }
        } ?: emptyList()

        val nf = root.child("NEIGEFRAICHE")
        val nfDays = nf?.children("NEIGE24H") ?: emptyList()
        val freshStart = nfDays.firstOrNull()?.let { dateTime(it.getAttribute("DATE"))?.toLocalDate() } ?: validDate.minusDays(5)
        val fresh = nfDays.map { FreshSnow(it.attrInt("SS24Min"), it.attrInt("SS24Max"), it.attrInt("RR24")) }

        val met = root.child("METEO")
        val ech = met?.children("ECHEANCE") ?: emptyList()
        val firstEch = ech.firstOrNull()?.let { dateTime(it.getAttribute("DATE")) }
        val meteoStart = firstEch?.let { ChronoUnit.HOURS.between(validDate.minusDays(1).atStartOfDay(), it).toInt() } ?: 30
        val meteo = ech.map { e ->
            BeraMeteo(
                ff1 = e.attrInt("FF1"), dd1 = Labels.dirIndex(e.getAttribute("DD1")),
                ff2 = e.attrInt("FF2"), dd2 = Labels.dirIndex(e.getAttribute("DD2")),
                iso0 = e.attrInt("ISO0")?.takeIf { it >= 0 },
                rainSnow = e.attrInt("PLUIENEIGE")?.takeIf { it >= 0 },
                ts = e.attrInt("TEMPSSENSIBLE"),
                cloudSea = e.attrInt("MERNUAGES")?.takeIf { it >= 0 },
            )
        }

        val hist = root.path("BSH", "RISQUES")?.children("RISQUE")
            ?.sortedBy { it.getAttribute("DATE") }
            ?.map { it.attrInt("RISQUEMAXI") ?: 0 } ?: emptyList()

        val bera = Bera(
            massifId = id,
            validDate = validDate,
            bulletinDate = bulletinDt.toLocalDate(),
            bulletinHour = bulletinDt.hour,
            amendment = amendment,
            risk1 = r1, evol1 = e1, locType = locType, altitude = if (locType == 1) altitude else null,
            risk2 = r2, evol2 = e2, riskMax = riskMax, riskMaxJ2 = risk.attrInt("RISQUEMAXIJ2") ?: 0,
            slopes = slopes, sat1 = sat1, sat2 = sat2, avis = avis,
            snowLimitS = enn?.attrInt("LimiteSud"), snowLimitN = enn?.attrInt("LimiteNord"),
            snowLevels = levels,
            freshAlt = nf?.attrInt("ALTITUDESS"), freshStart = freshStart, fresh = fresh,
            windAlt1 = met?.attrInt("ALTITUDEVENT1"), windAlt2 = met?.attrInt("ALTITUDEVENT2"),
            meteoStartHour = meteoStart, meteo = meteo, history = hist,
        )
        val stabText = stab?.child("TEXTESANSTITRE").text().ifEmpty { stab?.child("TEXTE").text() }
        val texts = BeraTexts(
            title = stab?.child("TITRE").text(),
            stability = stabText,
            quality = root.path("QUALITE", "TEXTE").text(),
            resume = cart.child("RESUME").text(),
            accidentel = cart.child("ACCIDENTEL").text(),
            naturel = cart.child("NATUREL").text(),
            j2Comment = cart.child("CommentaireRisqueJ2").text(),
            meteoComment = met?.child("COMMENTAIRE").text(),
            pentesComment = pente?.getAttribute("COMMENTAIRE")?.trim() ?: "",
            riskComment = risk.getAttribute("COMMENTAIRE").trim(),
        )
        // Champs bruts pour NB2 (la normalisation est faite par TextDico).
        fun raw(e: Element?) = e?.textContent?.replace("\r", "") ?: ""
        val fields = mapOf(
            TextDico.F_NATUREL to raw(cart.child("NATUREL")),
            TextDico.F_ACCIDENTEL to raw(cart.child("ACCIDENTEL")),
            TextDico.F_PENTE to (pente?.getAttribute("COMMENTAIRE")?.replace("\r", "") ?: ""),
            TextDico.F_RISQUE_J2 to raw(cart.child("CommentaireRisqueJ2")),
            TextDico.F_TITRE to raw(stab?.child("TITRE")),
            TextDico.F_STABILITE to raw(stab?.child("TEXTE")),
            TextDico.F_STABILITE_SANS_TITRE to raw(stab?.child("TEXTESANSTITRE")),
            TextDico.F_QUALITE to raw(root.path("QUALITE", "TEXTE")),
            TextDico.F_METEO to raw(met?.child("COMMENTAIRE")),
        ).filterValues { it.isNotBlank() }
        return ParsedBra(bera, texts, bulletinDt, fields)
    }

    @Suppress("unused")
    private fun LocalDate.days(o: LocalDate) = ChronoUnit.DAYS.between(this, o)
}
