package fr.meteoneigesms.proto

import java.io.InputStream

/**
 * Texte du BERA compressé par dictionnaire (réponses « NB2 »).
 *
 * Alphabet de sortie : A-Za-z0-9+/ (le même que les données binaires NB1).
 * Le dictionnaire (assets/bera_dico.txt) doit être STRICTEMENT identique côté serveur et
 * côté application.
 *
 * RÈGLE DE VERSION : le préfixe « NB2 » correspond à la version 1 du dictionnaire
 * (22 137 entrées, en-tête « 16 40 »). Toute modification du dictionnaire (ajout, retrait,
 * changement d'ordre ou de L1/P2) impose un nouveau préfixe (NB3, NB4…), sinon les anciennes
 * applications décoderaient un texte faux sans s'en apercevoir. [DICT_VERSION] et
 * [DICT_ENTRIES] servent de garde-fou au chargement.
 *
 * Schéma de codes (rang r = numéro de ligne après l'en-tête, à partir de 0) :
 *  - r < L1                : 1 caractère  ALPHA[r]
 *  - r < L1 + 64·P2        : 2 caractères ALPHA[L1 + q/64], ALPHA[q%64]           (q = r − L1)
 *  - sinon                 : 3 caractères ALPHA[L1 + P2 + q/4096], ALPHA[(q/64)%64], ALPHA[q%64]
 *                                                                                  (q = r − L1 − 64·P2)
 * Le premier caractère indique donc la longueur du code.
 *
 * Champs : chaque champ est précédé du marqueur U+E000 + indice du champ (voir F_*).
 */
object TextDico {
    const val ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    /** Version du dictionnaire transportée par le préfixe NB2. */
    const val DICT_VERSION = 1
    const val DICT_ENTRIES = 22137
    private const val MARK0 = 0xE000

    // Indices de champs (marqueur = U+E000 + indice).
    const val F_NATUREL = 0                 // CARTOUCHERISQUE/NATUREL
    const val F_ACCIDENTEL = 1              // CARTOUCHERISQUE/ACCIDENTEL
    const val F_PENTE = 2                   // CARTOUCHERISQUE/PENTE@COMMENTAIRE
    const val F_RISQUE_J2 = 3               // CARTOUCHERISQUE/CommentaireRisqueJ2
    const val F_TITRE = 4                   // STABILITE/TITRE
    const val F_STABILITE = 5               // STABILITE/TEXTE
    const val F_STABILITE_SANS_TITRE = 6    // STABILITE/TEXTESANSTITRE
    const val F_QUALITE = 7                 // QUALITE/TEXTE
    const val F_METEO = 8                   // METEO/COMMENTAIRE
    const val FIELD_COUNT = 9

    /** Ordre d'ajout des champs quand la place manque. */
    val PRIORITY = intArrayOf(
        F_NATUREL, F_ACCIDENTEL, F_TITRE, F_STABILITE, F_STABILITE_SANS_TITRE,
        F_PENTE, F_QUALITE, F_METEO, F_RISQUE_J2,
    )

    private val IDX = IntArray(128) { -1 }.also { t -> ALPHA.forEachIndexed { i, c -> t[c.code] = i } }

    @Volatile private var tokens: List<String> = emptyList()
    var l1 = 0; private set
    var p2 = 0; private set
    val size get() = tokens.size
    val isLoaded get() = tokens.isNotEmpty()
    fun entry(rank: Int): String = tokens[rank]

    /** Index d'encodage (construit à la première utilisation : seul le serveur encode). */
    private class Index(
        val single: HashMap<Char, Int>,          // entrées d'un seul caractère
        val byPrefix: HashMap<Int, IntArray>,     // 2 premiers caractères -> rangs (plus longues d'abord)
    )
    @Volatile private var index: Index? = null

    fun load(input: InputStream) = input.use { load(it.bufferedReader(Charsets.UTF_8).readLines()) }

    @Synchronized
    fun load(lines: List<String>) {
        val head = lines.firstOrNull()?.trim()?.split(' ')?.mapNotNull { it.toIntOrNull() }
        require(head != null && head.size == 2) { "en-tête du dictionnaire invalide" }
        val a = head[0]; val b = head[1]
        // Une ligne vide n'est pas une entrée (seule la dernière ligne peut l'être).
        val t = lines.drop(1).filter { it.isNotEmpty() }.map { unescape(it) }
        require(a in 1..63 && b in 0..(63 - a)) { "L1/P2 invalides" }
        require(t.size <= a + 64 * b + 4096 * (64 - a - b)) { "dictionnaire trop grand pour ce schéma de codes" }
        l1 = a; p2 = b; tokens = t; index = null
    }

    private fun unescape(s: String): String {
        if ('\\' !in s) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                sb.append(if (s[i + 1] == 'n') '\n' else s[i + 1]); i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    private fun checkLoaded() { if (tokens.isEmpty()) throw IllegalStateException("dictionnaire NB2 non chargé") }

    // ---------- décodage ----------

    /** Décode un texte codé (sans espaces). Lève [DecodeException] si le code est invalide. */
    fun decode(code: String): String {
        checkLoaded()
        val sb = StringBuilder()
        var i = 0
        fun idx(k: Int, start: Int): Int {
            if (k >= code.length) throw DecodeException("texte codé tronqué (code incomplet en position $start)")
            val ch = code[k]
            val v = if (ch.code < 128) IDX[ch.code] else -1
            if (v < 0) throw DecodeException("caractère invalide « $ch » dans le texte codé (position $k)")
            return v
        }
        while (i < code.length) {
            val start = i
            val c = idx(i, start)
            val r = when {
                c < l1 -> { i += 1; c }
                c < l1 + p2 -> { val v = l1 + (c - l1) * 64 + idx(i + 1, start); i += 2; v }
                else -> { val v = l1 + 64 * p2 + (c - l1 - p2) * 4096 + idx(i + 1, start) * 64 + idx(i + 2, start); i += 3; v }
            }
            sb.append(tokens.getOrNull(r) ?: throw DecodeException("code inconnu du dictionnaire (rang $r, position $start)"))
        }
        return sb.toString()
    }

    /** Texte décodé, séparé par champs (indice de champ -> texte). */
    fun decodeFields(code: String): Map<Int, String> {
        val res = LinkedHashMap<Int, String>()
        val sb = StringBuilder()
        var cur = -1
        for (ch in decode(code)) {
            val k = ch.code - MARK0
            if (k in 0 until FIELD_COUNT) {
                if (cur >= 0) res[cur] = sb.toString()
                sb.setLength(0); cur = k
            } else if (cur >= 0) sb.append(ch)
        }
        if (cur >= 0) res[cur] = sb.toString()
        return res
    }

    // ---------- encodage ----------

    private fun index(): Index {
        index?.let { return it }
        synchronized(this) {
            index?.let { return it }
            checkLoaded()
            val single = HashMap<Char, Int>()
            val lists = HashMap<Int, MutableList<Int>>()
            tokens.forEachIndexed { r, t ->
                if (t.length == 1) single[t[0]] = r
                else lists.getOrPut(key(t[0], t[1])) { ArrayList() }.add(r)
            }
            val byPrefix = HashMap<Int, IntArray>(lists.size * 2)
            for ((k, v) in lists) byPrefix[k] = v.sortedByDescending { tokens[it].length }.toIntArray()
            return Index(single, byPrefix).also { index = it }
        }
    }

    private fun key(a: Char, b: Char) = (a.code shl 16) or b.code

    private fun codeLen(r: Int) = if (r < l1) 1 else if (r < l1 + 64 * p2) 2 else 3

    private fun appendCode(sb: StringBuilder, r: Int) {
        when {
            r < l1 -> sb.append(ALPHA[r])
            r < l1 + 64 * p2 -> { val q = r - l1; sb.append(ALPHA[l1 + q / 64]).append(ALPHA[q % 64]) }
            else -> {
                val q = r - l1 - 64 * p2
                sb.append(ALPHA[l1 + p2 + q / 4096]).append(ALPHA[(q / 64) % 64]).append(ALPHA[q % 64])
            }
        }
    }

    /**
     * Codage le plus court (programmation dynamique, de la fin vers le début).
     * Un caractère qui ne commence aucune entrée du dictionnaire est supprimé (règle voulue).
     */
    fun encodeRaw(text: String): String {
        val ix = index()
        val n = text.length
        val cost = IntArray(n + 1)
        val nLen = IntArray(n)
        val nRank = IntArray(n)
        for (i in n - 1 downTo 0) {
            var best = Int.MAX_VALUE; var bl = 1; var br = -1
            ix.single[text[i]]?.let { r -> best = codeLen(r) + cost[i + 1]; br = r }
            if (i + 1 < n) ix.byPrefix[key(text[i], text[i + 1])]?.let { cands ->
                for (r in cands) {
                    val t = tokens[r]
                    if (t.length > n - i || !text.regionMatches(i, t, 0, t.length)) continue
                    val c = codeLen(r) + cost[i + t.length]
                    if (c < best) { best = c; bl = t.length; br = r }
                }
            }
            if (br < 0) { best = cost[i + 1]; bl = 1 }
            cost[i] = best; nLen[i] = bl; nRank[i] = br
        }
        val sb = StringBuilder()
        var i = 0
        while (i < n) {
            if (nRank[i] >= 0) appendCode(sb, nRank[i])
            i += nLen[i]
        }
        return sb.toString()
    }

    // Libellés fixes réaffichés par l'application d'après le champ.
    private val LABELS = Regex(
        "(d[ée]clenchements provoqu[ée]s|d[ée]parts spontan[ée]s)\\s*:\\s*|-+>\\s*risque\\s+(accidentel|naturel)\\s*:\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val WS = Regex("[ \\t\\u000B\\f]+")
    private val PRIVATE = Regex("[\\uE000-\\uE0FF]")
    private val SENTENCE_END = Regex("(?<=[.!?;])\\s+")

    /** Même normalisation que celle utilisée pour construire le dictionnaire. */
    fun normalize(raw: String): String {
        var t = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFC)
        t = t.replace("\r", "").replace('\u2019', '\'').replace('\u00a0', ' ').replace('\u202f', ' ')
        t = PRIVATE.replace(t, "")
        t = LABELS.replace(t, "")
        val lines = t.split("\n").map { l ->
            val s = WS.replace(l, " ").trim()
            if (s.any { it.isLetter() } && s == s.uppercase()) s.lowercase().replaceFirstChar { it.uppercase() } else s
        }.filter { it.isNotEmpty() }
        t = lines.joinToString("\n")
        return t.replace(Regex("\\bau dessus\\b"), "au-dessus").replace(Regex("\\bau dessous\\b"), "au-dessous")
    }

    private fun mark(f: Int) = (MARK0 + f).toChar().toString()

    /** Champs normalisés, vides retirés, doublon TEXTESANSTITRE ⊂ TEXTE retiré. */
    fun prepare(fields: Map<Int, String>): Map<Int, String> {
        val norm = fields.filterKeys { it in 0 until FIELD_COUNT }.mapValues { normalize(it.value) }.filterValues { it.isNotEmpty() }.toMutableMap()
        val full = norm[F_STABILITE]; val sans = norm[F_STABILITE_SANS_TITRE]
        if (full != null && sans != null && full.contains(sans)) norm.remove(F_STABILITE_SANS_TITRE)
        return norm
    }

    /**
     * Texte codé tenant dans [limit] caractères. Les champs sont ajoutés par ordre de priorité ;
     * le premier qui ne rentre pas entièrement est coupé à une fin de phrase (s'il le peut),
     * puis on s'arrête. [fields] : indice de champ -> texte brut.
     */
    fun fit(fields: Map<Int, String>, limit: Int): String {
        if (limit <= 0) return ""
        val norm = prepare(fields)
        val out = StringBuilder()
        for (f in PRIORITY) {
            val txt = norm[f] ?: continue
            val code = encodeRaw(mark(f) + txt)
            if (out.length + code.length <= limit) { out.append(code); continue }
            val cuts = SENTENCE_END.findAll(txt).map { it.range.first }.toMutableList()
            var best: String? = null
            for (cut in cuts) {
                val c = encodeRaw(mark(f) + txt.substring(0, cut))
                if (out.length + c.length <= limit) best = c else break
            }
            if (best != null) out.append(best)
            return out.toString()
        }
        return out.toString()
    }
}
