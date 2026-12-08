package fr.meteoneigesms.store

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File

data class LogEntry(
    val time: Long,
    val incoming: Boolean,
    val number: String,
    val body: String,
    val status: String = "",   // envoyé, échec, ignoré, refusé…
    val role: String = "",     // client / serveur
)

/** Journal de tous les SMS reçus et envoyés (fichier JSON-lines privé, 2000 entrées max). */
class SmsLog(context: Context) {
    private val file = File(context.filesDir, "sms_log.jsonl")
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<LogEntry>> = _entries

    private fun load(): List<LogEntry> = runCatching {
        if (!file.exists()) emptyList() else file.readLines().mapNotNull { line ->
            runCatching {
                val o = Json.parseToJsonElement(line).jsonObject
                LogEntry(
                    o["t"]!!.jsonPrimitive.long, o["in"]!!.jsonPrimitive.boolean,
                    o["n"]?.jsonPrimitive?.contentOrNull ?: "", o["b"]?.jsonPrimitive?.contentOrNull ?: "",
                    o["s"]?.jsonPrimitive?.contentOrNull ?: "", o["r"]?.jsonPrimitive?.contentOrNull ?: "",
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun LogEntry.json() = buildJsonObject {
        put("t", time); put("in", incoming); put("n", number); put("b", body); put("s", status); put("r", role)
    }.toString()

    @Synchronized
    fun add(e: LogEntry) {
        val list = (_entries.value + e).takeLast(2000)
        _entries.value = list
        if (list.size == 2000 && file.exists()) file.writeText(list.joinToString("\n", postfix = "\n") { it.json() })
        else file.appendText(e.json() + "\n")
    }

    @Synchronized
    fun clear() { _entries.value = emptyList(); file.delete() }

    fun recentFrom(number: String, sinceMs: Long): Int =
        _entries.value.count { it.incoming && it.time >= sinceMs && Phone.same(it.number, number) && it.role == "serveur" }
}

object Phone {
    fun digits(n: String) = n.filter { it.isDigit() }
    /** Compare deux numéros sur les 9 derniers chiffres (06… = +336…). */
    fun same(a: String, b: String): Boolean {
        val x = digits(a); val y = digits(b)
        if (x.length < 6 || y.length < 6) return a.trim().equals(b.trim(), true)
        return x.takeLast(9) == y.takeLast(9)
    }
    fun isShortOrAlpha(n: String) = n.any { it.isLetter() } || digits(n).length < 8
}
