package fr.meteoneigesms.server

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import fr.meteoneigesms.Graph
import fr.meteoneigesms.store.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class SendState { SENDING, SENT, FAILED }

/** Envoi direct de SMS (nécessite la permission SEND_SMS) avec suivi de l'accusé d'envoi. */
object SmsSender {
    private val seq = AtomicInteger((System.currentTimeMillis() % 100000).toInt())
    private class Pending(val number: String, val body: String, val role: String, var remaining: Int, var failed: Boolean = false, var error: String = "")
    private val pending = ConcurrentHashMap<Int, Pending>()
    val states = MutableStateFlow<Map<Int, SendState>>(emptyMap())

    private fun manager(ctx: Context): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()

    /** Renvoie un identifiant suivi dans [states]. */
    fun send(ctx: Context, number: String, text: String, role: String): Int {
        val id = seq.incrementAndGet()
        try {
            val sms = manager(ctx)
            val parts = sms.divideMessage(text)
            pending[id] = Pending(number, text, role, parts.size)
            setState(id, SendState.SENDING)
            val intents = ArrayList<PendingIntent>()
            for (i in parts.indices) {
                val it = Intent(ctx, SentReceiver::class.java).setAction("fr.meteoneigesms.SENT")
                    .putExtra("id", id).putExtra("part", i)
                intents += PendingIntent.getBroadcast(ctx, id * 8 + i, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            if (parts.size == 1) sms.sendTextMessage(number, null, text, intents[0], null)
            else sms.sendMultipartTextMessage(number, null, parts, intents, null)
        } catch (e: Exception) {
            pending.remove(id)
            setState(id, SendState.FAILED)
            Graph.log.add(LogEntry(System.currentTimeMillis(), false, number, text, "échec : ${e.message}", role))
        }
        return id
    }

    private fun setState(id: Int, s: SendState) { states.value = states.value + (id to s) }

    internal fun onPartResult(id: Int, ok: Boolean, code: Int) {
        val p = pending[id] ?: return
        synchronized(p) {
            if (!ok) { p.failed = true; p.error = "code $code" }
            p.remaining--
            if (p.remaining > 0) return
        }
        pending.remove(id)
        setState(id, if (p.failed) SendState.FAILED else SendState.SENT)
        Graph.log.add(LogEntry(System.currentTimeMillis(), false, p.number, p.body, if (p.failed) "échec d'envoi (${p.error})" else "envoyé", p.role))
    }
}

class SentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ok = resultCode == Activity.RESULT_OK
        SmsSender.onPartResult(intent.getIntExtra("id", -1), ok, resultCode)
    }
}
