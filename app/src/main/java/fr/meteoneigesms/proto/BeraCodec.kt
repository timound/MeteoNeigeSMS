package fr.meteoneigesms.proto

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Format binaire du BERA (version 1, préfixe SMS « NB1 »). Environ 500 bits,
 * soit ~84 caractères, puis un espace et le résumé en texte.
 */
object BeraCodec {
    val EPOCH: LocalDate = LocalDate.of(2024, 1, 1)

    fun encodePayload(b: Bera): String {
        val w = BitWriter()
        w.write(b.massifId.coerceIn(0, 127), 7)
        w.clamp(ChronoUnit.DAYS.between(EPOCH, b.validDate).toInt(), 13)
        w.clamp(ChronoUnit.DAYS.between(b.bulletinDate, b.validDate).toInt(), 2)
        w.clamp(b.bulletinHour, 5)
        w.bool(b.amendment)

        w.clamp(b.risk1, 3); w.clamp(b.evol1, 3); w.clamp(b.locType, 2)
        w.opt(b.altitude, 6, 100)
        w.clamp(b.risk2, 3); w.clamp(b.evol2, 3); w.clamp(b.riskMax, 3); w.clamp(b.riskMaxJ2, 3)

        w.write(b.slopes and 0xFF, 8)
        w.clamp(b.sat1, 3); w.clamp(b.sat2, 3); w.clamp(b.avis, 2)

        w.opt(b.snowLimitS, 7, 50); w.opt(b.snowLimitN, 7, 50)
        val lv = b.snowLevels.take(3)
        w.write(lv.size, 2)
        for (l in lv) { w.clamp(l.alt, 6, 100); w.opt(l.north, 9); w.opt(l.south, 9) }

        w.opt(b.freshAlt, 6, 100)
        w.clamp(ChronoUnit.DAYS.between(b.freshStart, b.validDate).toInt(), 3)
        val fr = b.fresh.take(7)
        w.write(fr.size, 3)
        for (f in fr) { w.opt(f.min, 7); w.opt(f.max, 7); w.opt(f.rain, 7) }

        w.opt(b.windAlt1, 4, 500); w.opt(b.windAlt2, 4, 500)
        w.clamp(b.meteoStartHour / 6, 3)
        val me = b.meteo.take(7)
        w.write(me.size, 3)
        for (m in me) {
            w.opt(m.ff1, 5, 5); w.opt(m.dd1, 4); w.opt(m.ff2, 5, 5); w.opt(m.dd2, 4)
            w.opt(m.iso0, 6, 100); w.opt(m.rainSnow, 6, 100)
            w.write(tsIndex(m.ts), 5)
            w.opt(m.cloudSea, 6, 100)
        }
        val h = b.history.takeLast(7)
        w.write(h.size, 3)
        for (r in h) w.clamp(r, 3)
        return w.toPayload()
    }

    fun decodePayload(payload: String, text: String = "", fields: Map<Int, String> = emptyMap()): Bera = BitReader.decodeWith(payload) { r ->
        val massif = r.read(7)
        val valid = EPOCH.plusDays(r.read(13).toLong())
        val bulletin = valid.minusDays(r.read(2).toLong())
        val hour = r.read(5)
        val amend = r.bool()
        val risk1 = r.read(3); val evol1 = r.read(3); val loc = r.read(2)
        val alt = r.opt(6, 100)
        val risk2 = r.read(3); val evol2 = r.read(3); val rmax = r.read(3); val rj2 = r.read(3)
        val slopes = r.read(8); val sat1 = r.read(3); val sat2 = r.read(3); val avis = r.read(2)
        val limS = r.opt(7, 50); val limN = r.opt(7, 50)
        val levels = List(r.read(2)) { SnowLevel(r.clamp(6, 100), r.opt(9), r.opt(9)) }
        val freshAlt = r.opt(6, 100)
        val freshStart = valid.minusDays(r.read(3).toLong())
        val fresh = List(r.read(3)) { FreshSnow(r.opt(7), r.opt(7), r.opt(7)) }
        val wa1 = r.opt(4, 500); val wa2 = r.opt(4, 500)
        val mStart = r.read(3) * 6
        val meteo = List(r.read(3)) {
            BeraMeteo(r.opt(5, 5), r.opt(4), r.opt(5, 5), r.opt(4), r.opt(6, 100), r.opt(6, 100),
                tsCode(r.read(5)), r.opt(6, 100))
        }
        val hist = List(r.read(3)) { r.read(3) }
        Bera(massif, valid, bulletin, hour, amend, risk1, evol1, loc, alt, risk2, evol2, rmax, rj2,
            slopes, sat1, sat2, avis, limS, limN, levels, freshAlt, freshStart, fresh, wa1, wa2,
            mStart, meteo, hist, text, fields)
    }

    private fun tsIndex(code: Int?): Int {
        if (code == null) return 31
        val i = Labels.TS_CODES.indexOf(code)
        return if (i >= 0) i else Labels.TS_UNKNOWN_INDEX
    }

    private fun tsCode(i: Int): Int? = when {
        i == 31 -> null
        i < Labels.TS_CODES.size -> Labels.TS_CODES[i]
        else -> -1
    }
}
