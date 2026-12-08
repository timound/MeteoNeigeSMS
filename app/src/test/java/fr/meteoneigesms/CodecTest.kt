package fr.meteoneigesms

import fr.meteoneigesms.server.Summary
import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.data.OpenMeteoClient
import fr.meteoneigesms.proto.BeraCodec
import fr.meteoneigesms.proto.Gsm7
import fr.meteoneigesms.proto.MeteoCodec
import fr.meteoneigesms.proto.PlainText
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Request
import fr.meteoneigesms.proto.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class CodecTest {
    private fun res(dir: String) = File(javaClass.classLoader!!.getResource(dir)!!.toURI())

    @Test
    fun beraRoundTripOnCorpus() {
        val files = res("bra").listFiles()!!.filter { it.name.endsWith(".xml") }.sorted()
        assertTrue(files.size > 100)
        var maxLen = 0; var sumLen = 0
        for (f in files) {
            val p = f.inputStream().use { BraXmlParser.parse(it) }
            val b = p.bera
            val payload = BeraCodec.encodePayload(b)
            maxLen = maxOf(maxLen, payload.length); sumLen += payload.length
            val d = BeraCodec.decodePayload(payload)
            val msg = f.name
            assertEquals(msg, b.massifId, d.massifId)
            assertEquals(msg, b.validDate, d.validDate)
            assertEquals(msg, b.bulletinDate, d.bulletinDate)
            assertEquals(msg, b.bulletinHour, d.bulletinHour)
            assertEquals(msg, listOf(b.risk1, b.evol1, b.risk2, b.evol2, b.riskMax, b.riskMaxJ2, b.locType),
                listOf(d.risk1, d.evol1, d.risk2, d.evol2, d.riskMax, d.riskMaxJ2, d.locType))
            assertEquals(msg, b.altitude, d.altitude)
            assertEquals(msg, b.slopes, d.slopes)
            assertEquals(msg, listOf(b.sat1, b.sat2, b.avis), listOf(d.sat1, d.sat2, d.avis))
            assertEquals(msg, b.snowLimitN, d.snowLimitN); assertEquals(msg, b.snowLimitS, d.snowLimitS)
            assertEquals(msg, b.snowLevels, d.snowLevels)
            assertEquals(msg, b.freshAlt, d.freshAlt); assertEquals(msg, b.freshStart, d.freshStart)
            assertEquals(msg, b.fresh, d.fresh)
            assertEquals(msg, b.windAlt1, d.windAlt1); assertEquals(msg, b.windAlt2, d.windAlt2)
            assertEquals(msg, b.meteoStartHour, d.meteoStartHour)
            assertEquals(msg, b.meteo, d.meteo)
            assertEquals(msg, b.history, d.history)
            assertEquals(msg, b.amendment, d.amendment)

            // Réponse complète (résumé extractif) pour 1, 2 et 3 SMS
            for (n in 1..3) {
                val head = Protocol.RESP_BERA + payload
                val budget = Gsm7.capacity(n) - head.length - 1
                val text = Summary.extractive(p.texts, budget)
                val full = "$head $text"
                assertTrue("$msg $n SMS : ${full.length}", full.length <= Gsm7.capacity(n))
                assertTrue("$msg GSM-7", Gsm7.isGsm(full))
                val r = Protocol.parseResponse(full) as Response.BeraResp
                assertEquals(text, r.bera.text)
                assertEquals(b.slopes, r.bera.slopes)
                val plain = PlainText.beraHeader(b)
                assertTrue(Gsm7.isGsm(plain))
            }
        }
        println("BERA : ${files.size} bulletins, charge max $maxLen car., moyenne ${sumLen / files.size} car.")
        println("Exemple 1 SMS : " + files.first().inputStream().use { BraXmlParser.parse(it) }.let {
            val h = Protocol.RESP_BERA + BeraCodec.encodePayload(it.bera)
            "$h ${Summary.extractive(it.texts, 160 - h.length - 1)}"
        })
    }

    @Test
    fun meteoRoundTrip() {
        for (f in res("meteo").listFiles()!!) {
            val m = OpenMeteoClient.parse(f.readText(), 45.9237, 6.8694, 3, LocalDateTime.of(2026, 12, 7, 14, 20))
            assertTrue(m.steps.size >= 16)
            val payload = MeteoCodec.encodeFitting(m, Gsm7.SINGLE - 3)
            val sms = Protocol.meteoResponse(payload)
            assertTrue(sms.length <= 160)
            val d = (Protocol.parseResponse(sms) as Response.MeteoResp).meteo
            println("Météo ${f.name}: ${sms.length} car., ${d.steps.size} pas de ${d.stepHours} h + ${d.days.size} jours : $sms")
            assertEquals(16, d.steps.size)
            assertTrue(d.days.size >= 3)
            assertEquals(m.start, d.start)
            for (i in d.steps.indices) {
                assertEquals(m.steps[i].temp, d.steps[i].temp)
                assertEquals(m.steps[i].code, d.steps[i].code)
            }
            assertEquals(m.elevation, d.elevation)
            val plain = PlainText.meteo(m)
            println("En clair (${plain.length}) : $plain")
            assertTrue(plain.length <= 160 && Gsm7.isGsm(plain))
        }
    }

    @Test
    fun requests() {
        assertEquals(Request.BeraByMassif(69, 3, false), Protocol.parseRequest("NVB 69 3"))
        assertEquals(Request.BeraByMassif(69, 2, true), Protocol.parseRequest("bera couserans"))
        assertEquals(Request.BeraByMassif(70, 1, true), Protocol.parseRequest("BERA Haute-Ariège 1"))
        assertEquals(Request.BeraByMassif(3, 2, true), Protocol.parseRequest("Bera mont blanc"))
        assertEquals(Request.BeraByPoint(45.9237, 6.8694, 2, false), Protocol.parseRequest("NVB 45.9237,6.8694 2"))
        assertEquals(Request.MeteoAt(45.9237, 6.8694, 2500, false), Protocol.parseRequest("NVM 45.9237,6.8694 @2500"))
        assertEquals(Request.MeteoAt(45.92, 6.87, null, true), Protocol.parseRequest("Météo 45,92 6,87"))
        assertEquals(Request.MeteoAt(42.8, 1.1, 2200, true), Protocol.parseRequest("METEO 42.8,1.1 2200m"))
        assertEquals(Request.Help, Protocol.parseRequest("aide"))
        assertEquals(null, Protocol.parseRequest("Salut, ça va ?"))
        assertEquals(null, Protocol.parseRequest("NB1ABCD"))
        assertEquals(Protocol.beraRequest(45.9, 6.8, 3), "NVB 45.9000,6.8000 3")
        val e = Protocol.parseResponse(Protocol.errorResponse(1, "pas de bulletin")) as Response.Error
        assertEquals(1, e.code)
    }

    @Test
    fun gsm() {
        val s = Gsm7.sanitize("Crêtes « ventées » : névé, glaçe, œil — 2 000 m’ [test]")
        assertTrue(s, Gsm7.isGsm(s))
        println(s)
    }
}
