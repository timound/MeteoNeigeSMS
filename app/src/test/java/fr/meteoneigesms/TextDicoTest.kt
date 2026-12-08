package fr.meteoneigesms

import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.proto.AccessCode
import fr.meteoneigesms.proto.BeraCodec
import fr.meteoneigesms.proto.DecodeException
import fr.meteoneigesms.proto.Gsm7
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Response
import fr.meteoneigesms.proto.TextDico
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/** Tests du format NB2 (texte codé par dictionnaire). */
class TextDicoTest {
    companion object {
        @BeforeClass @JvmStatic fun load() {
            if (!TextDico.isLoaded) TextDico.load(File("src/main/assets/bera_dico.txt").inputStream())
        }
    }

    private fun res(dir: String) = File(javaClass.classLoader!!.getResource(dir)!!.toURI())
    private fun corpus() = res("bra").listFiles()!!.filter { it.name.endsWith(".xml") }.sorted()
        .map { f -> f.name to f.inputStream().use { BraXmlParser.parse(it) } }
    private fun onlyAlpha(s: String) = s.all { it in TextDico.ALPHA }

    @Test fun chargement() {
        assertEquals(22137, TextDico.size)
        assertEquals(16, TextDico.l1)
        assertEquals(40, TextDico.p2)
        val all = (0 until TextDico.size).map { TextDico.entry(it) }
        assertEquals("entrées uniques", all.size, all.toSet().size)
        for (k in 0..8) assertTrue("marqueur $k", all.contains((0xE000 + k).toChar().toString()))
    }

    @Test fun allerRetourAccents() {
        val champs = mapOf(
            TextDico.F_TITRE to "Neige fraîche et ventée au-dessus de 1900 m",
            TextDico.F_STABILITE to "L'œil exercé repère les plaques, déjà formées ; ça glisse.\nPrudence en pente raide.",
            TextDico.F_ACCIDENTEL to "Déclenchements provoqués : possibles au passage d'un skieur.",
            TextDico.F_METEO to "Ciel voilé, isotherme 0 °C vers 2000 m.",
        )
        val code = TextDico.fit(champs, 2000)
        assertTrue(onlyAlpha(code))
        val back = TextDico.decodeFields(code)
        val norm = TextDico.prepare(champs)
        assertEquals(norm.keys, back.keys)
        for ((k, v) in norm) {
            val d = back.getValue(k)
            // Égalité exacte, sauf caractères absents du dictionnaire (supprimés à l'encodage).
            if (d != v) {
                assertTrue("$k : « $d » doit être une sous-suite de « $v »", isSubsequence(d, v))
                val lost = removed(d, v)
                for (c in lost) assertFalse("« $c » ne devait pas être perdu", c.isLetterOrDigit() && c in "éèàçœ'\n")
            }
        }
        assertEquals("1900 m", Regex("1900 m").find(back.getValue(TextDico.F_TITRE))?.value)
        assertTrue(back.getValue(TextDico.F_STABILITE).contains("\n"))
        assertTrue(back.getValue(TextDico.F_STABILITE).contains("œ"))
        assertTrue(back.getValue(TextDico.F_STABILITE).contains("ça"))
        assertFalse("libellé retiré", back.getValue(TextDico.F_ACCIDENTEL).contains("provoqués"))
    }

    private fun isSubsequence(a: String, b: String): Boolean { var i = 0; for (c in b) if (i < a.length && a[i] == c) i++; return i == a.length }
    private fun removed(a: String, b: String): List<Char> { val out = ArrayList<Char>(); var i = 0; for (c in b) if (i < a.length && a[i] == c) i++ else out.add(c); return out }

    @Test fun allerRetourCorpus() {
        var exact = 0; var total = 0
        for ((name, p) in corpus()) {
            val norm = TextDico.prepare(p.fields)
            val back = TextDico.decodeFields(TextDico.fit(p.fields, 100_000))
            assertEquals(name, norm.keys, back.keys)
            for ((k, v) in norm) { total++; if (back[k] == v) exact++ else assertTrue("$name/$k", isSubsequence(back[k]!!, v)) }
        }
        println("NB2 : $exact/$total champs restitués à l'identique")
    }

    @Test fun caractereInconnuSupprime() {
        val code = TextDico.fit(mapOf(TextDico.F_TITRE to "Neige ☃ fraîche"), 500)
        val d = TextDico.decodeFields(code).getValue(TextDico.F_TITRE)
        assertFalse(d.contains('☃'))
        assertTrue(d.startsWith("Neige"))
    }

    @Test fun budget() {
        val files = corpus()
        for (limit in listOf(100, 200, 370)) {
            for ((name, p) in files) {
                val norm = TextDico.prepare(p.fields)
                val code = TextDico.fit(p.fields, limit)
                assertTrue("$name $limit : ${code.length}", code.length <= limit)
                assertTrue(onlyAlpha(code))
                val back = TextDico.decodeFields(code)
                // Priorité respectée : les champs présents forment un préfixe de l'ordre de priorité.
                val order = TextDico.PRIORITY.filter { it in norm }
                val got = back.keys.toList()
                assertEquals("$name $limit ordre", order.take(got.size), got)
                // Tous les champs sauf le dernier sont complets ; le dernier est complet ou coupé en fin de phrase.
                got.forEachIndexed { i, k ->
                    val full = norm.getValue(k); val d = back.getValue(k)
                    val complete = TextDico.decodeFields(TextDico.fit(mapOf(k to full), 100_000)).getValue(k)
                    if (i < got.lastIndex) assertEquals("$name $limit champ $k complet", complete, d)
                    else if (d != complete) assertTrue("$name $limit coupe en fin de phrase : « ${d.takeLast(20)} »",
                        d.trimEnd().last() in ".!?;")
                }
                // Arrêt au premier champ qui ne tient pas : aucun champ après lui.
                if (got.size < order.size) {
                    val next = order[got.size]
                    assertFalse(back.containsKey(next))
                }
            }
        }
    }

    @Test fun protocoleNb2() {
        var maxLen = 0
        for ((name, p) in corpus()) {
            val payload = BeraCodec.encodePayload(p.bera)
            val nb1 = Protocol.parseResponse("NB1$payload résumé") as Response.BeraResp
            for (n in 1..4) {
                val sms = Protocol.beraResponseCoded(payload, p.fields, n)
                assertTrue("$name $n : ${sms.length}", sms.length <= Gsm7.capacity(n))
                assertTrue(sms.startsWith("NB2"))
                assertTrue(sms.drop(3).all { it in TextDico.ALPHA || it == ' ' })
                assertTrue(sms.count { it == ' ' } <= 1)
                if (n == 3) { assertTrue(sms.length <= 459); maxLen = maxOf(maxLen, sms.length) }
                val r = Protocol.parseResponse(sms) as Response.BeraResp
                assertEquals(name, nb1.bera.copy(text = "", fields = emptyMap()), r.bera.copy(text = "", fields = emptyMap()))
                // Retours à la ligne et espaces insérés par une appli SMS : tolérés.
                val head = sms.substringBefore(' ')
                val tail = sms.substringAfter(' ', "")
                val mangled = if (tail.isEmpty()) head else head + " " + tail.chunked(40).joinToString("\n ")
                val r2 = Protocol.parseResponse("Fwd: $mangled") as Response.BeraResp
                assertEquals(name, r.bera, r2.bera)
            }
        }
        println("NB2 3 SMS : longueur max $maxLen")
    }

    @Test fun nb2SansTexte() {
        val p = corpus().first().second
        val payload = BeraCodec.encodePayload(p.bera)
        val sms = Protocol.beraResponseCoded(payload, emptyMap(), 1)
        assertEquals("NB2$payload", sms)
        val r = Protocol.parseResponse(sms) as Response.BeraResp
        assertTrue(r.bera.fields.isEmpty())
    }

    @Test fun regleStabiliteSansTitre() {
        val f = mapOf(TextDico.F_STABILITE to "Titre. Texte complet de stabilité.", TextDico.F_STABILITE_SANS_TITRE to "Texte complet de stabilité.")
        assertFalse(TextDico.prepare(f).containsKey(TextDico.F_STABILITE_SANS_TITRE))
        val g = mapOf(TextDico.F_STABILITE to "Autre chose.", TextDico.F_STABILITE_SANS_TITRE to "Texte différent.")
        assertTrue(TextDico.prepare(g).containsKey(TextDico.F_STABILITE_SANS_TITRE))
    }

    @Test fun racineBulletins() {
        val f = corpus().first()
        val xml = res("bra").listFiles()!!.first { it.name == f.first }.readText()
        val body = xml.substringAfter("?>", xml).trim()
        val wrapped = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Bulletins>$body</Bulletins>"
        val p = BraXmlParser.parse(wrapped.byteInputStream())
        assertEquals(f.second.bera, p.bera)
        assertEquals(f.second.fields, p.fields)
    }

    private fun expectError(code: String, word: String) {
        try { TextDico.decode(code); fail("exception attendue pour $code") }
        catch (e: DecodeException) { assertTrue("${e.message} doit contenir « $word »", e.message!!.contains(word)) }
    }

    @Test fun erreurs() {
        expectError("AB-C", "caractère invalide")
        expectError("AB é", "caractère invalide")
        // Premier caractère d'un code à 3 caractères (indice >= L1+P2 = 56) suivi d'un seul caractère.
        expectError("4A", "tronqué")
        expectError("4", "tronqué")
        // Code à 2 caractères : premier caractère ALPHA[16] puis rien.
        expectError("Q", "tronqué")
        // Dernier code possible : rang bien au-delà des 22 137 entrées.
        expectError("///", "inconnu")
        try { Protocol.parseResponse("NB2AAAA ///"); fail() } catch (e: DecodeException) { assertTrue(e.message!!.contains("inconnu")) }
    }

    @Test fun nb1Inchange() {
        val p = corpus().first().second
        val payload = BeraCodec.encodePayload(p.bera)
        val r = Protocol.parseResponse("NB1$payload Texte en clair.") as Response.BeraResp
        assertEquals("Texte en clair.", r.bera.text)
        assertTrue(r.bera.fields.isEmpty())
    }

    @Test fun quatreSms() {
        assertEquals(4, (Protocol.parseRequest("NVB 69 4") as fr.meteoneigesms.proto.Request.BeraByMassif).maxSms)
        assertEquals("NVB 69 4", Protocol.beraRequest(69, 4))
        assertEquals("NVB 69 4", Protocol.beraRequest(69, 9))
    }

    @Test fun codeAcces() {
        assertEquals("NVB 69 3", Protocol.stripAccessCode("NVB 69 3 Myrtille", "myrtille"))
        assertEquals("NVB 69 3", Protocol.stripAccessCode("NVB 69 3 gentiane", "Gentiané"))
        assertNull(Protocol.stripAccessCode("NVB 69 3", "myrtille"))
        assertNull(Protocol.stripAccessCode("myrtille NVB 69", "myrtille"))
        assertEquals("NVB 69 3 myrtille", Protocol.withAccessCode("NVB 69 3", " myrtille "))
        assertEquals("NVB 69 3", Protocol.withAccessCode("NVB 69 3", ""))
        val c = AccessCode.candidates()
        assertTrue(c.size > 500)
        assertTrue(c.all { it.matches(Regex("[a-z]{6,10}")) })
        val g = AccessCode.generate()
        assertNotNull(Protocol.parseRequest(Protocol.stripAccessCode(Protocol.withAccessCode("NVB 69 3", g), g)!!))
    }
}
