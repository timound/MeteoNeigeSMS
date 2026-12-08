package fr.meteoneigesms.proto

/**
 * Codage binaire compact transporté en SMS.
 *
 * Les bits sont regroupés par 6 et transcrits avec un alphabet de 64 caractères
 * qui appartiennent tous à l'alphabet GSM 03.38 de base (1 caractère = 7 bits
 * dans le SMS, donc 160 caractères par SMS simple, 153 par segment concaténé).
 * Un caractère GSM ne peut porter au mieux que 7 bits : la rose des pentes
 * (8 orientations = 8 bits = 256 combinaisons) tient donc dans 1,33 caractère.
 */
object Alphabet {
    const val CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val INDEX = IntArray(128) { -1 }.also { t -> CHARS.forEachIndexed { i, c -> t[c.code] = i } }
    fun indexOf(c: Char): Int = if (c.code < 128) INDEX[c.code] else -1
    fun isPayloadChar(c: Char) = indexOf(c) >= 0
}

class BitWriter {
    private val bits = ArrayList<Boolean>(1024)
    val size get() = bits.size

    fun write(value: Int, n: Int) {
        require(n in 0..31)
        val max = (1L shl n) - 1
        require(value >= 0 && value <= max) { "valeur $value hors plage pour $n bits" }
        for (i in n - 1 downTo 0) bits.add((value shr i) and 1 == 1)
    }

    fun bool(b: Boolean) = write(if (b) 1 else 0, 1)

    /** Entier optionnel : null est codé par la valeur maximale (sentinelle). */
    fun opt(value: Int?, n: Int, scale: Int = 1, offset: Int = 0) {
        val sentinel = (1 shl n) - 1
        if (value == null) { write(sentinel, n); return }
        val q = Math.round((value - offset).toDouble() / scale).toInt().coerceIn(0, sentinel - 1)
        write(q, n)
    }

    /** Entier borné (pas de sentinelle). */
    fun clamp(value: Int, n: Int, scale: Int = 1, offset: Int = 0) {
        val max = (1 shl n) - 1
        write(Math.round((value - offset).toDouble() / scale).toInt().coerceIn(0, max), n)
    }

    fun bitsCopy(): List<Boolean> = ArrayList(bits)

    /** Ajoute le CRC-12 puis encode en caractères. */
    fun toPayload(): String {
        val crc = Crc12.compute(bits)
        write(crc, 12)
        val sb = StringBuilder()
        var i = 0
        while (i < bits.size) {
            var v = 0
            for (j in 0 until 6) {
                v = v shl 1
                if (i + j < bits.size && bits[i + j]) v = v or 1
            }
            sb.append(Alphabet.CHARS[v])
            i += 6
        }
        return sb.toString()
    }
}

class BitReader private constructor(private val bits: List<Boolean>) {
    private var pos = 0
    val remaining get() = bits.size - pos

    fun read(n: Int): Int {
        if (pos + n > bits.size) throw DecodeException("message tronqué")
        var v = 0
        for (i in 0 until n) { v = (v shl 1) or (if (bits[pos++]) 1 else 0) }
        return v
    }

    fun bool() = read(1) == 1

    fun opt(n: Int, scale: Int = 1, offset: Int = 0): Int? {
        val v = read(n)
        return if (v == (1 shl n) - 1) null else v * scale + offset
    }

    fun clamp(n: Int, scale: Int = 1, offset: Int = 0): Int = read(n) * scale + offset

    companion object {
        /**
         * Décode les caractères. Le nombre exact de bits utiles n'est pas transmis
         * (bourrage de 0 à 5 bits) : on renvoie toutes les longueurs dont le CRC-12
         * est valide ; le décodeur garde celle qui se lit exactement jusqu'au bout.
         */
        fun candidates(payload: String, minBits: Int = 24): List<BitReader> {
            val all = ArrayList<Boolean>(payload.length * 6)
            for (c in payload) {
                val v = Alphabet.indexOf(c)
                if (v < 0) throw DecodeException("caractère invalide '$c'")
                for (i in 5 downTo 0) all.add((v shr i) and 1 == 1)
            }
            val out = ArrayList<BitReader>()
            for (pad in 0..5) {
                val total = all.size - pad
                if (total < minBits + 12) continue
                if ((total until all.size).any { all[it] }) continue
                val data = all.subList(0, total - 12)
                var crc = 0
                for (i in total - 12 until total) crc = (crc shl 1) or (if (all[i]) 1 else 0)
                if (Crc12.compute(data) == crc) out.add(BitReader(ArrayList(data)))
            }
            if (out.isEmpty()) throw DecodeException("contrôle CRC invalide : message incomplet ou altéré")
            return out
        }

        /** Essaie chaque longueur candidate ; [block] doit tout consommer. */
        fun <T> decodeWith(payload: String, block: (BitReader) -> T): T {
            var last: Exception? = null
            for (r in candidates(payload)) {
                try {
                    val v = block(r)
                    if (r.remaining == 0) return v
                } catch (e: Exception) { last = e }
            }
            throw DecodeException(last?.message ?: "structure du message invalide")
        }
    }
}

class DecodeException(msg: String) : Exception(msg)

object Crc12 {
    // Polynôme CRC-12 (0x80F), valeur initiale 0xFFF.
    fun compute(bits: List<Boolean>): Int {
        var crc = 0xFFF
        for (b in bits) {
            val top = (crc shr 11) and 1 == 1
            crc = (crc shl 1) and 0xFFF
            if (top != b) crc = crc xor 0x80F
        }
        return crc
    }
}
