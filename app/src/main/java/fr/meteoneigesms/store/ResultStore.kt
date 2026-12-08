package fr.meteoneigesms.store

import android.content.Context

/** Dernières réponses reçues par le client (texte brut du SMS, redécodé à l'affichage). */
class ResultStore(context: Context) {
    private val p = context.getSharedPreferences("results", Context.MODE_PRIVATE)
    fun save(kind: String, raw: String) = p.edit().putString(kind, raw).putLong("${kind}_t", System.currentTimeMillis()).apply()
    fun get(kind: String): String? = p.getString(kind, null)
    fun time(kind: String): Long = p.getLong("${kind}_t", 0)
}
