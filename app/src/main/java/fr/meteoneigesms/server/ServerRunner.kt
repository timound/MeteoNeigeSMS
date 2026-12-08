package fr.meteoneigesms.server

import android.app.Application
import android.content.Context
import android.os.PowerManager
import fr.meteoneigesms.Graph
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Request
import fr.meteoneigesms.store.LogEntry
import fr.meteoneigesms.store.Phone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class ServerStats(val handled: Int = 0, val lastEvent: String = "")

/** File de traitement des requêtes reçues par SMS. */
class ServerRunner(private val app: Application) {
    val stats = MutableStateFlow(ServerStats())
    private val gate = Semaphore(2)

    fun submit(number: String, body: String) {
        Graph.scope.launch {
            gate.withPermit {
                val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
                val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeteoNeigeSMS:server")
                wl.acquire(3 * 60 * 1000L)
                try { process(number, body) } finally { if (wl.isHeld) wl.release() }
            }
        }
    }

    private fun refuse(number: String, body: String, why: String) {
        Graph.log.add(LogEntry(System.currentTimeMillis(), true, number, body, why, "serveur"))
        stats.value = stats.value.copy(lastEvent = "$number : $why")
    }

    private fun process(number: String, body: String) {
        val s = Graph.settings.value
        if (Phone.isShortOrAlpha(number)) return refuse(number, body, "ignoré (numéro court ou alphanumérique)")
        if (s.whitelistEnabled && s.whitelistNumbers.none { Phone.same(it, number) })
            return refuse(number, body, "refusé (hors liste blanche)")
        val recent = Graph.log.recentFrom(number, System.currentTimeMillis() - 3600_000L)
        if (s.ratePerHour > 0 && recent > s.ratePerHour) return refuse(number, body, "ignoré (quota ${s.ratePerHour}/h dépassé)")
        // Code d'accès (optionnel) : filtre cumulatif avec la liste blanche. Refus silencieux.
        var text = body
        if (s.codeEnabled && s.accessCode.isNotBlank()) {
            text = Protocol.stripAccessCode(body, s.accessCode)
                ?: return if (Protocol.parseRequest(body) != null) refuse(number, body, "refusé (code absent)") else Unit
        }
        val req = Protocol.parseRequest(text) ?: return
        if (req.plain && req !is Request.Help && !s.acceptPlain) return refuse(number, body, "ignoré (requêtes en clair désactivées)")
        val reply = Graph.engine.handle(req)
        SmsSender.send(app, number, reply.text, "serveur")
        stats.value = ServerStats(stats.value.handled + 1, "$number : ${body.take(30)} -> ${reply.text.length} car. ${reply.note}")
        ListeningService.refresh(app)
    }
}
