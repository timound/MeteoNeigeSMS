package fr.meteoneigesms.store

import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.data.FetchedBra
import fr.meteoneigesms.proto.Massifs
import java.io.ByteArrayInputStream
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

data class CachedBra(val fetchedAt: Long, val bra: FetchedBra)

data class BraCacheSummary(
    val total: Int,
    val cached: Int,
    val upToDate: Int,
    val lastSyncMs: Long,
)

/**
 * Cache mémoire + disque des bulletins BERA téléchargés côté serveur.
 * Permet de répondre même si l'API Météo-France ou la connexion internet est indisponible.
 */
class BraCache(private val dir: File) {
    private val mem = ConcurrentHashMap<Int, CachedBra>()

    init {
        runCatching { dir.mkdirs() }
    }

    private fun xmlFile(id: Int) = File(dir, "bra_$id.xml")
    private fun metaFile(id: Int) = File(dir, "bra_$id.meta")

    fun get(massifId: Int): CachedBra? {
        mem[massifId]?.let { return it }
        val xf = xmlFile(massifId)
        val mf = metaFile(massifId)
        if (!xf.isFile) return null
        return runCatching {
            val bytes = xf.readBytes()
            val lines = if (mf.isFile) mf.readLines() else emptyList()
            val fetchedAt = lines.getOrNull(0)?.toLongOrNull() ?: xf.lastModified()
            val source = lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "cache local"
            val parsed = BraXmlParser.parse(ByteArrayInputStream(bytes))
            CachedBra(fetchedAt, FetchedBra(parsed, source, bytes)).also { mem[massifId] = it }
        }.getOrNull()
    }

    /**
     * Enregistre un bulletin. Si le cache contient déjà un bulletin strictement plus récent
     * (par DATEBULLETIN), on conserve le plus récent pour ne pas régresser vers l'archive.
     */
    @Synchronized
    fun put(massifId: Int, bra: FetchedBra, fetchedAt: Long = System.currentTimeMillis()): CachedBra {
        val existing = get(massifId)
        if (existing != null && existing.bra.parsed.bulletinDateTime.isAfter(bra.parsed.bulletinDateTime)) {
            return existing
        }
        val entry = CachedBra(fetchedAt, bra)
        mem[massifId] = entry
        if (bra.xml.isNotEmpty()) {
            runCatching {
                dir.mkdirs()
                val tmp = File(dir, "bra_$massifId.tmp")
                tmp.writeBytes(bra.xml)
                tmp.renameTo(xmlFile(massifId))
                metaFile(massifId).writeText("$fetchedAt\n${bra.source}")
            }
        }
        return entry
    }

    fun isUpToDate(massifId: Int, today: LocalDate = LocalDate.now(BraFetcher.PARIS)): Boolean {
        val c = get(massifId) ?: return false
        return !c.bra.parsed.bera.bulletinDate.isBefore(today)
    }

    fun summary(today: LocalDate = LocalDate.now(BraFetcher.PARIS)): BraCacheSummary {
        var cached = 0
        var upToDate = 0
        var lastMs = 0L
        for (m in Massifs.all) {
            val c = get(m.id) ?: continue
            cached++
            if (!c.bra.parsed.bera.bulletinDate.isBefore(today)) upToDate++
            if (c.fetchedAt > lastMs) lastMs = c.fetchedAt
        }
        return BraCacheSummary(Massifs.all.size, cached, upToDate, lastMs)
    }

    /** Vide le cache mémoire (sans effacer le cache disque de secours). */
    fun clearMemory() { mem.clear() }

    /** Vide entièrement le cache (mémoire et disque). */
    @Synchronized
    fun clearAll() {
        mem.clear()
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }
}
