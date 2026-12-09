package fr.meteoneigesms

import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.data.FetchedBra
import fr.meteoneigesms.data.MassifGeo
import fr.meteoneigesms.proto.Request
import fr.meteoneigesms.proto.TextDico
import fr.meteoneigesms.server.BraSync
import fr.meteoneigesms.server.BraSyncResult
import fr.meteoneigesms.server.ServerEngine
import fr.meteoneigesms.store.BraCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZonedDateTime

class BraSyncTest {
    companion object {
        @BeforeClass @JvmStatic fun loadDico() {
            if (!TextDico.isLoaded) TextDico.load(File("src/main/assets/bera_dico.txt").inputStream())
        }
    }

    private fun sampleXml(dateBulletin: String, massifId: Int = 69): ByteArray {
        val f = File(javaClass.classLoader!!.getResource("bra")!!.toURI())
            .listFiles()!!.first { it.name.contains("Couserans") }
        val txt = f.readText()
            .replace(Regex("""ID="\d+""""), """ID="$massifId"""")
            .replace(Regex("""DATEBULLETIN="[^"]+""""), """DATEBULLETIN="$dateBulletin"""")
        return txt.toByteArray(Charsets.UTF_8)
    }

    private fun fetched(dateBulletin: String, massifId: Int = 69, source: String = "API Météo-France"): FetchedBra {
        val bytes = sampleXml(dateBulletin, massifId)
        return FetchedBra(BraXmlParser.parse(ByteArrayInputStream(bytes)), source, bytes)
    }

    @Test fun calculProchain17h() {
        val paris = BraFetcher.PARIS
        val before = ZonedDateTime.of(2026, 12, 8, 16, 59, 0, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 8, 17, 0, 0, 0, paris), BraSync.nextDailyTrigger(before))

        val exact = ZonedDateTime.of(2026, 12, 8, 17, 0, 0, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 9, 17, 0, 0, 0, paris), BraSync.nextDailyTrigger(exact))

        val after = ZonedDateTime.of(2026, 12, 8, 20, 15, 0, 0, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 9, 17, 0, 0, 0, paris), BraSync.nextDailyTrigger(after))
    }

    @Test fun regleTroisReprises() {
        val incomplet = BraSyncResult(total = 36, upToDate = 30, outdated = 4, missing = 2)
        assertTrue(BraSync.shouldRetry(incomplet, 0))
        assertTrue(BraSync.shouldRetry(incomplet, 1))
        assertTrue(BraSync.shouldRetry(incomplet, 2))
        assertFalse(BraSync.shouldRetry(incomplet, 3))

        val complet = BraSyncResult(total = 36, upToDate = 36, outdated = 0, missing = 0)
        assertFalse(BraSync.shouldRetry(complet, 0))
    }

    @Test fun cacheDisqueEtConservationPlusRecent() {
        val dir = Files.createTempDirectory("bracache").toFile()
        try {
            val cache = BraCache(dir)
            val today = LocalDate.of(2026, 12, 8)
            cache.put(69, fetched("2026-12-08T16:00:00", 69, "API"))
            // Ne doit pas être écrasé par un bulletin antérieur
            cache.put(69, fetched("2026-12-07T16:00:00", 69, "archive"))
            assertTrue(cache.isUpToDate(69, today))

            // Lecture après vidage du cache mémoire (depuis le disque)
            cache.clearMemory()
            val reloaded = cache.get(69)
            assertNotNull(reloaded)
            assertEquals(today, reloaded!!.bra.parsed.bera.bulletinDate)
            assertEquals("API", reloaded.bra.source)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun syncReprisesNeRetenteQueManquantsOuAnterieurs() {
        val dir = Files.createTempDirectory("brasync").toFile()
        try {
            val cache = BraCache(dir)
            val today = LocalDate.of(2026, 12, 8)
            val ids = listOf(1, 2, 3)
            val calls = mutableListOf<Int>()

            // Passage 1 (17h) : 1 à jour, 2 antérieur, 3 en erreur
            val r1 = BraSync.runSync(
                fetchFn = { id ->
                    calls.add(id)
                    when (id) {
                        1 -> fetched("2026-12-08T16:00:00", 1)
                        2 -> fetched("2026-12-07T16:00:00", 2)
                        else -> throw IOException("réseau")
                    }
                },
                cache = cache,
                onlyMissingOrOld = false,
                today = today,
                massifIds = ids,
            )
            assertEquals(listOf(1, 2, 3), calls)
            assertEquals(1, r1.upToDate)
            assertEquals(1, r1.outdated)
            assertEquals(1, r1.missing)
            assertFalse(r1.complete)
            assertTrue(BraSync.shouldRetry(r1, 0))

            // Reprise 1 (18h) : ne doit pas retélécharger 1 (déjà du jour)
            calls.clear()
            val r2 = BraSync.runSync(
                fetchFn = { id ->
                    calls.add(id)
                    fetched("2026-12-08T17:30:00", id)
                },
                cache = cache,
                onlyMissingOrOld = true,
                today = today,
                massifIds = ids,
            )
            assertEquals(listOf(2, 3), calls)
            assertEquals(3, r2.upToDate)
            assertEquals(0, r2.outdated)
            assertEquals(0, r2.missing)
            assertTrue(r2.complete)
            assertFalse(BraSync.shouldRetry(r2, 1))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun serveurRepliSurCacheLocalSiReseauIndisponible() {
        val dir = Files.createTempDirectory("brafallback").toFile()
        try {
            val cache = BraCache(dir)
            // Bulletin pré-téléchargé il y a 2 heures (au-delà du TTL mémoire de 20 min)
            val oldTime = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
            cache.put(69, fetched("2026-12-08T16:00:00", 69, "API Météo-France"), fetchedAt = oldTime)

            val engine = ServerEngine(
                fetcher = BraFetcher { "" },
                geo = { MassifGeo("""{"type":"FeatureCollection","features":[]}""") },
                maxSmsCap = { 4 },
                cache = cache,
                fetchFn = { throw IOException("pas de réseau") },
            )
            val reply = engine.handle(Request.BeraByMassif(69, 3, false))
            assertTrue("doit répondre NB2 depuis le cache : ${reply.text}", reply.text.startsWith("NB2"))
            assertTrue("note doit mentionner cache local : ${reply.note}", reply.note.contains("cache local"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
