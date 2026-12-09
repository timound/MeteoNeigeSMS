package fr.meteoneigesms

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.MassifGeo
import fr.meteoneigesms.proto.TextDico
import fr.meteoneigesms.server.BraSync
import fr.meteoneigesms.server.ServerEngine
import fr.meteoneigesms.server.ServerRunner
import fr.meteoneigesms.store.BraCache
import fr.meteoneigesms.store.ResultStore
import java.io.File
import fr.meteoneigesms.store.Settings
import fr.meteoneigesms.store.SmsLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow

data class IncomingSms(val number: String, val body: String, val time: Long)

/** Dépendances partagées de l'application. */
object Graph {
    lateinit var app: Application
    lateinit var settings: Settings
    lateinit var log: SmsLog
    lateinit var results: ResultStore
    lateinit var braCache: BraCache
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Réponses Meteo Neige SMS reçues (côté client). */
    val inbox = MutableSharedFlow<IncomingSms>(replay = 1, extraBufferCapacity = 8)

    val geo: MassifGeo by lazy { MassifGeo(app.assets.open("massifs.geojson").bufferedReader().readText()) }
    val engine: ServerEngine by lazy {
        ServerEngine(
            fetcher = BraFetcher { settings.value.meteoFranceKey },
            geo = { geo },
            maxSmsCap = { settings.value.serverMaxSms },
            useNb1 = { settings.value.serverNb1 },
            cache = braCache,
        )
    }
    val server by lazy { ServerRunner(app) }

    const val CH_SERVER = "server"
    const val CH_EVENTS = "events"
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.app = this
        Graph.settings = Settings(this)
        Graph.log = SmsLog(this)
        Graph.results = ResultStore(this)
        Graph.braCache = BraCache(File(filesDir, "bra_cache"))
        // Dictionnaire NB2, chargé une seule fois (client : décodage ; serveur : encodage).
        runCatching { TextDico.load(assets.open("bera_dico.txt")) }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(Graph.CH_SERVER, "Serveur à l'écoute", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(Graph.CH_EVENTS, "Réponses reçues", NotificationManager.IMPORTANCE_DEFAULT))
        runCatching { BraSync.refreshSchedule(this) }
    }
}
