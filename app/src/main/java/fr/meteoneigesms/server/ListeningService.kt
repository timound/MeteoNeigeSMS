package fr.meteoneigesms.server

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.meteoneigesms.Graph
import fr.meteoneigesms.MainActivity
import fr.meteoneigesms.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Service au premier plan « serveur à l'écoute » : garde le processus actif
 * pour traiter les requêtes reçues par SMS à tout moment.
 */
class ListeningService : Service() {
    companion object {
        const val ID = 42
        val running = MutableStateFlow(false)

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, ListeningService::class.java))
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, ListeningService::class.java))

        fun notification(ctx: Context): Notification {
            val st = Graph.server.stats.value
            val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(ctx, Graph.CH_SERVER)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Serveur Meteo Neige SMS à l'écoute")
                .setContentText("${st.handled} requête(s) traitée(s)" + if (st.lastEvent.isNotEmpty()) " · ${st.lastEvent}" else "")
                .setOngoing(true)
                .setContentIntent(pi)
                .build()
        }

        fun refresh(ctx: Context) {
            if (!running.value) return
            runCatching { NotificationManagerCompat.from(ctx).notify(ID, notification(ctx)) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, ID, notification(this), type)
        running.value = true
        runCatching { BraSync.refreshSchedule(this) }
        return START_STICKY
    }

    override fun onDestroy() {
        running.value = false
        super.onDestroy()
    }
}
