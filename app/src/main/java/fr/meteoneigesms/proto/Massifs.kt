package fr.meteoneigesms.proto

data class Massif(val id: Int, val name: String, val fileName: String, val chain: String)

/** Liste officielle des massifs du BRA (identifiants Météo-France). */
object Massifs {
    val all: List<Massif> = listOf(
        Massif(1, "Chablais", "Chablais", "Alpes du Nord"),
        Massif(2, "Aravis", "Aravis", "Alpes du Nord"),
        Massif(3, "Mont-Blanc", "Mont-Blanc", "Alpes du Nord"),
        Massif(4, "Bauges", "Bauges", "Alpes du Nord"),
        Massif(5, "Beaufortain", "Beaufortain", "Alpes du Nord"),
        Massif(6, "Haute-Tarentaise", "Haute-Tarentaise", "Alpes du Nord"),
        Massif(7, "Chartreuse", "Chartreuse", "Alpes du Nord"),
        Massif(8, "Belledonne", "Belledonne", "Alpes du Nord"),
        Massif(9, "Maurienne", "Maurienne", "Alpes du Nord"),
        Massif(10, "Vanoise", "Vanoise", "Alpes du Nord"),
        Massif(11, "Haute-Maurienne", "Haute-Maurienne", "Alpes du Nord"),
        Massif(12, "Grandes-Rousses", "Grandes-Rousses", "Alpes du Nord"),
        Massif(13, "Thabor", "Thabor", "Alpes du Nord"),
        Massif(14, "Vercors", "Vercors", "Alpes du Nord"),
        Massif(15, "Oisans", "Oisans", "Alpes du Nord"),
        Massif(16, "Pelvoux", "Pelvoux", "Alpes du Sud"),
        Massif(17, "Queyras", "Queyras", "Alpes du Sud"),
        Massif(18, "Dévoluy", "Devoluy", "Alpes du Sud"),
        Massif(19, "Champsaur", "Champsaur", "Alpes du Sud"),
        Massif(20, "Embrunais-Parpaillon", "Embrunais Parpaillon", "Alpes du Sud"),
        Massif(21, "Ubaye", "Ubaye", "Alpes du Sud"),
        Massif(22, "Haut-Var Haut-Verdon", "Haut-Var Haut-Verdon", "Alpes du Sud"),
        Massif(23, "Mercantour", "Mercantour", "Alpes du Sud"),
        Massif(40, "Cinto-Rotondo", "Cinto Rotondo", "Corse"),
        Massif(41, "Renoso-Incudine", "Renoso Incudine", "Corse"),
        Massif(64, "Pays Basque", "Pays-Basque", "Pyrénées"),
        Massif(65, "Aspe-Ossau", "Aspe Ossau", "Pyrénées"),
        Massif(66, "Haute-Bigorre", "Haute-Bigorre", "Pyrénées"),
        Massif(67, "Aure-Louron", "Aure Louron", "Pyrénées"),
        Massif(68, "Luchonnais", "Luchonnais", "Pyrénées"),
        Massif(69, "Couserans", "Couserans", "Pyrénées"),
        Massif(70, "Haute-Ariège", "Haute-Ariege", "Pyrénées"),
        Massif(71, "Andorre", "Andorre", "Pyrénées"),
        Massif(72, "Orlu St-Barthélemy", "Orlu St-Barthelemy", "Pyrénées"),
        Massif(73, "Capcir-Puymorens", "Capcir Puymorens", "Pyrénées"),
        Massif(74, "Cerdagne-Canigou", "Cerdagne Canigou", "Pyrénées"),
    )
    private val byId = all.associateBy { it.id }

    fun byId(id: Int): Massif? = byId[id]
    fun name(id: Int): String = byId[id]?.name ?: "Massif $id"

    fun norm(s: String): String = Normalizer.strip(s).lowercase().filter { it.isLetterOrDigit() }

    /** Recherche par identifiant ou par nom (tolérant : accents, tirets, début de nom). */
    fun find(query: String): Massif? {
        val q = query.trim()
        q.toIntOrNull()?.let { return byId[it] }
        val n = norm(q)
        if (n.isEmpty()) return null
        return all.firstOrNull { norm(it.name) == n || norm(it.fileName) == n }
            ?: all.firstOrNull { norm(it.name).startsWith(n) }
            ?: all.firstOrNull { norm(it.name).contains(n) }
    }
}

object Normalizer {
    fun strip(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
}
