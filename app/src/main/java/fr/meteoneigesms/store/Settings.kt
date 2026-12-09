package fr.meteoneigesms.store

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AppSettings(
    val serverMode: Boolean = false,
    // Client
    val serverNumber: String = "",
    val beraSms: Int = 3,
    val lastLat: Double? = null,
    val lastLon: Double? = null,
    val lastMassif: Int? = null,
    val meteoAltitude: Int? = null,
    val clientCode: String = "",         // code d'accès ajouté aux requêtes (si le serveur en exige un)
    // Serveur
    val listening: Boolean = false,
    val meteoFranceKey: String = "",
    val serverNb1: Boolean = false,      // ancien format NB1 au lieu de NB2
    val codeEnabled: Boolean = false,    // ne répondre qu'aux SMS contenant le code d'accès
    val accessCode: String = "",
    val serverMaxSms: Int = 3,
    val whitelistEnabled: Boolean = false,
    val whitelist: String = "",
    val ratePerHour: Int = 10,
    val logAllSms: Boolean = true,
    val acceptPlain: Boolean = true,
    val autoDownloadBera: Boolean = true, // téléchargement auto de tous les BERA à 17 h
) {
    val whitelistNumbers get() = whitelist.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
}

/** Réglages persistants (SharedPreferences privées de l'application). */
class Settings(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state
    val value get() = _state.value

    private fun SharedPreferences.dbl(k: String) = if (contains(k)) getString(k, null)?.toDoubleOrNull() else null
    private fun SharedPreferences.intOrNull(k: String) = if (contains(k)) getInt(k, 0) else null

    private fun load() = AppSettings(
        serverMode = p.getBoolean("serverMode", false),
        serverNumber = p.getString("serverNumber", "") ?: "",
        beraSms = p.getInt("beraSms", 3).coerceIn(1, 4),
        lastLat = p.dbl("lastLat"), lastLon = p.dbl("lastLon"),
        lastMassif = p.intOrNull("lastMassif"), meteoAltitude = p.intOrNull("meteoAltitude"),
        listening = p.getBoolean("listening", false),
        meteoFranceKey = p.getString("meteoFranceKey", "") ?: "",
        serverNb1 = p.getBoolean("serverNb1", false),
        codeEnabled = p.getBoolean("codeEnabled", false),
        accessCode = p.getString("accessCode", "") ?: "",
        clientCode = p.getString("clientCode", "") ?: "",
        serverMaxSms = p.getInt("serverMaxSms", 3).coerceIn(1, 4),
        whitelistEnabled = p.getBoolean("whitelistEnabled", false),
        whitelist = p.getString("whitelist", "") ?: "",
        ratePerHour = p.getInt("ratePerHour", 10),
        logAllSms = p.getBoolean("logAllSms", true),
        acceptPlain = p.getBoolean("acceptPlain", true),
        autoDownloadBera = p.getBoolean("autoDownloadBera", true),
    )

    @Synchronized
    fun update(f: (AppSettings) -> AppSettings) {
        val s = f(_state.value)
        p.edit().apply {
            putBoolean("serverMode", s.serverMode)
            putString("serverNumber", s.serverNumber)
            putInt("beraSms", s.beraSms)
            if (s.lastLat != null && s.lastLon != null) { putString("lastLat", s.lastLat.toString()); putString("lastLon", s.lastLon.toString()) }
            if (s.lastMassif != null) putInt("lastMassif", s.lastMassif) else remove("lastMassif")
            if (s.meteoAltitude != null) putInt("meteoAltitude", s.meteoAltitude) else remove("meteoAltitude")
            putBoolean("listening", s.listening)
            putString("meteoFranceKey", s.meteoFranceKey)
            remove("aiProvider"); remove("aiBaseUrl"); remove("aiKey"); remove("aiModel") // anciens réglages IA
            putBoolean("serverNb1", s.serverNb1)
            putBoolean("codeEnabled", s.codeEnabled)
            putString("accessCode", s.accessCode)
            putString("clientCode", s.clientCode)
            putInt("serverMaxSms", s.serverMaxSms)
            putBoolean("whitelistEnabled", s.whitelistEnabled)
            putString("whitelist", s.whitelist)
            putInt("ratePerHour", s.ratePerHour)
            putBoolean("logAllSms", s.logAllSms)
            putBoolean("acceptPlain", s.acceptPlain)
            putBoolean("autoDownloadBera", s.autoDownloadBera)
        }.apply()
        _state.value = s
    }
}
