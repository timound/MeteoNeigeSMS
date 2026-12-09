package fr.meteoneigesms.server

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import fr.meteoneigesms.Graph
import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.FetchedBra
import fr.meteoneigesms.proto.Massifs
import fr.meteoneigesms.store.BraCache
import fr.meteoneigesms.store.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

data class BraSyncResult(
    val total: Int,
    val upToDate: Int,
    val outdated: Int,
    val missing: Int,
) {
    /** Vrai lorsque tous les massifs disposent d'un bulletin daté du jour (ou plus récent). */
    val complete get() = upToDate >= total
}

data class BraSyncState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = Massifs.all.size,
    val upToDate: Int = 0,
    val cached: Int = 0,
    val lastStatus: String = "",
    val nextRetry: Int = 0,
)

/**
 * Téléchargement automatique des 36 BERA chaque soir à 17 h (heure de Paris),
 * avec jusqu'à 3 reprises toutes les heures si un bulletin manque ou est antérieur
 * à la date du jour.
 */
object BraSync {
    const val DAILY_HOUR = 17
    const val MAX_RETRIES = 3
    const val RETRY_DELAY_MS = 60 * 60 * 1000L
    const val ACTION_SYNC = "fr.meteoneigesms.ACTION_BRA_SYNC"
    const val EXTRA_RETRY = "retry"

    private const val REQ_CODE = 1700
    private val busy = AtomicBoolean(false)
    val state = MutableStateFlow(BraSyncState())
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    /** Prochaine échéance à 17 h 00 (aujourd'hui si avant 17 h, sinon demain). */
    fun nextDailyTrigger(now: ZonedDateTime): ZonedDateTime {
        val todayAt17 = now.with(LocalTime.of(DAILY_HOUR, 0, 0, 0))
        return if (now.isBefore(todayAt17)) todayAt17 else todayAt17.plusDays(1)
    }

    /** Détermine s'il faut planifier une reprise horaire après [result] à l'essai [retry]. */
    fun shouldRetry(result: BraSyncResult, retry: Int): Boolean =
        !result.complete && retry < MAX_RETRIES

    /**
     * Télécharge les BERA manquants (ou tous si [onlyMissingOrOld] est faux).
     * Indépendant d'Android pour être testé unitairement.
     */
    fun runSync(
        fetchFn: (Int) -> FetchedBra,
        cache: BraCache,
        onlyMissingOrOld: Boolean,
        today: LocalDate = LocalDate.now(BraFetcher.PARIS),
        massifIds: List<Int> = Massifs.all.map { it.id },
        onProgress: (done: Int, total: Int, upToDate: Int, cached: Int) -> Unit = { _, _, _, _ -> },
    ): BraSyncResult {
        val total = massifIds.size
        var upToDate = 0
        var outdated = 0
        var missing = 0
        massifIds.forEachIndexed { idx, id ->
            val alreadyFresh = onlyMissingOrOld && cache.isUpToDate(id, today)
            if (alreadyFresh) {
                upToDate++
            } else {
                val fetched = runCatching { fetchFn(id) }.getOrNull()
                if (fetched != null) {
                    val saved = cache.put(id, fetched)
                    if (!saved.bra.parsed.bera.bulletinDate.isBefore(today)) upToDate++ else outdated++
                } else {
                    val old = cache.get(id)
                    if (old == null) missing++
                    else if (!old.bra.parsed.bera.bulletinDate.isBefore(today)) upToDate++
                    else outdated++
                }
            }
            onProgress(idx + 1, total, upToDate, upToDate + outdated)
        }
        return BraSyncResult(total, upToDate, outdated, missing)
    }

    private fun pendingIntent(ctx: Context, retry: Int): PendingIntent {
        val intent = Intent(ctx, BraSyncReceiver::class.java)
            .setAction(ACTION_SYNC)
            .putExtra(EXTRA_RETRY, retry)
        return PendingIntent.getBroadcast(
            ctx,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun refreshSchedule(ctx: Context) {
        val s = Graph.settings.value
        if (s.serverMode && s.autoDownloadBera) scheduleNextDaily(ctx) else cancel(ctx)
    }

    fun scheduleNextDaily(ctx: Context, now: ZonedDateTime = ZonedDateTime.now(BraFetcher.PARIS)) {
        val trigger = nextDailyTrigger(now)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toInstant().toEpochMilli(), pendingIntent(ctx, 0))
    }

    fun scheduleRetry(ctx: Context, nextRetry: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + RETRY_DELAY_MS,
            pendingIntent(ctx, nextRetry),
        )
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(ctx, 0))
    }

    /** Déclenche un téléchargement manuel de tous les BERA (depuis la configuration serveur). */
    fun syncNow(ctx: Context) {
        if (!busy.compareAndSet(false, true)) return
        Graph.scope.launch {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeteoNeigeSMS:brasync")
            wl.acquire(5 * 60 * 1000L)
            try {
                executeSync(ctx, manual = true, retry = 0)
            } finally {
                if (wl.isHeld) wl.release()
                busy.set(false)
            }
        }
    }

    /** Exécuté par l'alarme quotidienne (17 h) ou ses reprises horaires. */
    fun onAlarm(ctx: Context, retry: Int, onDone: () -> Unit) {
        val s = Graph.settings.value
        if (!s.serverMode || !s.autoDownloadBera) {
            cancel(ctx)
            onDone()
            return
        }
        if (!busy.compareAndSet(false, true)) {
            onDone()
            return
        }
        Graph.scope.launch {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeteoNeigeSMS:brasync")
            wl.acquire(5 * 60 * 1000L)
            try {
                val res = executeSync(ctx, manual = false, retry = retry)
                if (shouldRetry(res, retry)) {
                    scheduleRetry(ctx, retry + 1)
                } else {
                    scheduleNextDaily(ctx)
                }
            } finally {
                if (wl.isHeld) wl.release()
                busy.set(false)
                onDone()
            }
        }
    }

    private fun executeSync(ctx: Context, manual: Boolean, retry: Int): BraSyncResult {
        val total = Massifs.all.size
        state.value = state.value.copy(running = true, done = 0, total = total, lastStatus = "Téléchargement en cours…")
        val fetcher = BraFetcher { Graph.settings.value.meteoFranceKey }
        val today = LocalDate.now(BraFetcher.PARIS)
        val res = runSync(
            fetchFn = { fetcher.fetch(it) },
            cache = Graph.braCache,
            onlyMissingOrOld = !manual,
            today = today,
        ) { done, tot, up, cached ->
            state.value = state.value.copy(running = true, done = done, total = tot, upToDate = up, cached = cached)
        }
        val hour = ZonedDateTime.ofInstant(Instant.now(), BraFetcher.PARIS).format(timeFmt)
        val prefix = if (manual) "Téléchargement manuel" else if (retry == 0) "Sync auto 17h" else "Reprise $retry/$MAX_RETRIES"
        val retryNote = if (!manual && shouldRetry(res, retry)) " · nouvelle tentative dans 1 h" else ""
        val msg = "$prefix ($hour) : ${res.upToDate}/${res.total} du jour" +
            (if (res.outdated > 0) ", ${res.outdated} antérieur(s)" else "") +
            (if (res.missing > 0) ", ${res.missing} manquant(s)" else "") +
            retryNote
        state.value = BraSyncState(
            running = false,
            done = res.total,
            total = res.total,
            upToDate = res.upToDate,
            cached = res.upToDate + res.outdated,
            lastStatus = msg,
            nextRetry = if (!manual && shouldRetry(res, retry)) retry + 1 else 0,
        )
        Graph.log.add(LogEntry(System.currentTimeMillis(), false, "BERA", msg, "sync", "serveur"))
        return res
    }
}

class BraSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BraSync.ACTION_SYNC) return
        val retry = intent.getIntExtra(BraSync.EXTRA_RETRY, 0)
        val pending = goAsync()
        BraSync.onAlarm(context.applicationContext, retry) { pending.finish() }
    }
}
