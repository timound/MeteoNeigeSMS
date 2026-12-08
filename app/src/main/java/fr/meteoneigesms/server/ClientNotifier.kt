package fr.meteoneigesms.server

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fr.meteoneigesms.Graph
import fr.meteoneigesms.MainActivity
import fr.meteoneigesms.R

object ClientNotifier {
    fun notifyResponse(ctx: Context, body: String) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33) return
        val kind = when { body.contains("NB1") || body.contains("NB2") -> "Bulletin avalanche"; body.contains("NM1") -> "Prévision météo"; else -> "Message du serveur" }
        val pi = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, Graph.CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Meteo Neige SMS : réponse reçue")
            .setContentText(kind)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(7, n) }
    }
}
