package fr.meteoneigesms.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import fr.meteoneigesms.Graph
import fr.meteoneigesms.IncomingSms
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.store.LogEntry

/**
 * Réception des SMS (diffusion SMS_RECEIVED, exemptée des restrictions de diffusion implicite).
 * L'application n'a pas besoin d'être l'appli SMS par défaut : les SMS restent aussi dans l'appli Messages.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Les SMS longs arrivent en plusieurs segments : on les regroupe par expéditeur.
        val grouped = LinkedHashMap<String, StringBuilder>()
        for (m in msgs) grouped.getOrPut(m.originatingAddress ?: "?") { StringBuilder() }.append(m.messageBody ?: "")
        val s = Graph.settings.value
        val now = System.currentTimeMillis()
        for ((number, sb) in grouped) {
            val body = sb.toString()
            val isResponse = Protocol.isResponse(body)
            val isRequest = Protocol.parseRequest(body) != null
            when {
                s.serverMode && s.listening && isRequest -> {
                    Graph.log.add(LogEntry(now, true, number, body, "requête", "serveur"))
                    Graph.server.submit(number, body)
                }
                !s.serverMode && isResponse -> {
                    Graph.log.add(LogEntry(now, true, number, body, "réponse", "client"))
                    Graph.inbox.tryEmit(IncomingSms(number, body, now))
                    ClientNotifier.notifyResponse(context, body)
                }
                s.serverMode && s.logAllSms -> Graph.log.add(LogEntry(now, true, number, body, if (s.listening) "ignoré" else "serveur arrêté", "serveur"))
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val s = Graph.settings.value
        if (s.serverMode && s.listening) ListeningService.start(context)
        runCatching { BraSync.refreshSchedule(context) }
    }
}
