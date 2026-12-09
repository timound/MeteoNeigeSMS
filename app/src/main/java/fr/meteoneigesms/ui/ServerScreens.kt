package fr.meteoneigesms.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import fr.meteoneigesms.Graph
import fr.meteoneigesms.data.BraFetcher
import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.proto.BeraCodec
import fr.meteoneigesms.proto.Gsm7
import fr.meteoneigesms.proto.AccessCode
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.server.BraSync
import fr.meteoneigesms.server.ListeningService
import fr.meteoneigesms.server.SmsSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

@SuppressLint("BatteryLife")
@Composable
fun ServerHome() {
    val ctx = LocalContext.current
    val settings by Graph.settings.state.collectAsState()
    val running by ListeningService.running.collectAsState()
    val stats by Graph.server.stats.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    val smsOk = remember(refresh) { granted(ctx, Manifest.permission.RECEIVE_SMS) && granted(ctx, Manifest.permission.SEND_SMS) }
    val notifOk = remember(refresh) { Build.VERSION.SDK_INT < 33 || granted(ctx, Manifest.permission.POST_NOTIFICATIONS) }
    val batteryOk = remember(refresh) { (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName) }
    val listening = settings.listening && running && smsOk

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Section("État du serveur") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    StatusDot(listening, if (listening) "À l'écoute des SMS" else "Arrêté")
                    Text("${stats.handled} requête(s) traitée(s) depuis le démarrage", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                Switch(checked = settings.listening, onCheckedChange = { on ->
                    Graph.settings.update { it.copy(listening = on) }
                    if (on) {
                        val need = buildList {
                            add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.SEND_SMS)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }.filter { !granted(ctx, it) }
                        if (need.isNotEmpty()) perms.launch(need.toTypedArray())
                        ListeningService.start(ctx)
                    } else ListeningService.stop(ctx)
                })
            }
            if (stats.lastEvent.isNotEmpty()) Text("Dernier : ${stats.lastEvent}", style = MaterialTheme.typography.bodySmall)
        }
        Section("Autorisations") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { StatusDot(smsOk, "Recevoir et envoyer des SMS") }
                if (!smsOk) TextButton(onClick = { perms.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS)) }) { Text("Autoriser") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { StatusDot(notifOk, "Notifications") }
                if (!notifOk && Build.VERSION.SDK_INT >= 33) TextButton(onClick = { perms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }) { Text("Autoriser") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { StatusDot(batteryOk, "Sans restriction de batterie") }
                if (!batteryOk) TextButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                    }
                    refresh++
                }) { Text("Régler") }
            }
            if (!smsOk) Text("Android 13+ : si l'autorisation SMS est grisée (« paramètre restreint »), ouvrez Infos sur l'appli > menu ⋮ > Autoriser les paramètres restreints.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            TextButton(onClick = {
                ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            }) { Text("Ouvrir les infos de l'application") }
        }
        ManualRequest(scope)
        Section("Conseils") {
            Text("• Téléphone dédié, branché sur secteur, avec forfait SMS illimité et données mobiles ou Wi-Fi.\n" +
                "• Une clé API Météo-France donne le bulletin dès sa diffusion (vers 16 h) ; sans clé, l'archive publique a 1 à 2 jours de retard.\n" +
                "• Requêtes acceptées : NVB/NVM (appli) et BERA/METEO en clair, AIDE.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ManualRequest(scope: kotlinx.coroutines.CoroutineScope) {
    val ctx = LocalContext.current
    var req by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var dest by remember { mutableStateOf("") }
    Section("Traiter une requête manuellement") {
        Text("Collez un SMS de demande (ex. « NVB 69 3 » ou « METEO 45.92,6.87 ») pour voir la réponse produite.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        OutlinedTextField(req, { req = it }, Modifier.fillMaxWidth(), label = { Text("Requête") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { req = pasteText(ctx) }) { Text("Coller") }
            Button(enabled = req.isNotBlank() && !busy, onClick = {
                val st = Graph.settings.value
                val r = Protocol.parseRequest(if (st.codeEnabled) Protocol.stripAccessCode(req, st.accessCode) ?: req else req)
                if (r == null) { reply = null; note = "Requête non reconnue"; return@Button }
                busy = true
                scope.launch {
                    val out = withContext(Dispatchers.IO) { Graph.engine.handle(r) }
                    reply = out.text; note = out.note; busy = false
                }
            }) { Text("Traiter") }
            if (busy) CircularProgressIndicator(Modifier.padding(start = 8.dp))
        }
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        reply?.let { text ->
            Spacer(Modifier.height(6.dp))
            Text("Réponse : ${text.length} caractères · ${Gsm7.parts(text.length)} SMS" + if (!Gsm7.isGsm(text)) " (UCS-2 !)" else "",
                style = MaterialTheme.typography.labelLarge)
            MonoBox(text)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { copyText(ctx, "réponse", text) }) { Text("Copier") }
                OutlinedTextField(dest, { dest = it }, Modifier.weight(1f), label = { Text("Envoyer à") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                TextButton(enabled = dest.isNotBlank(), onClick = { SmsSender.send(ctx, dest.trim(), text, "serveur") }) { Text("Envoyer") }
            }
        }
    }
}

@Composable
fun ServerConfig() {
    val ctx = LocalContext.current
    val s by Graph.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    var mfTest by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    val sync by BraSync.state.collectAsState()
    val cacheSummary = remember(sync.running, sync.done) { runCatching { Graph.braCache.summary() }.getOrNull() }

    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Section("API Météo-France (bulletins avalanche)") {
            Text("Gratuit : créez un compte sur le portail, souscrivez à l'API « Bulletin Avalanche » (DPBRA) puis générez une clé de type API Key avec une durée longue.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { open("https://portail-api.meteofrance.fr/") }) { Text("Ouvrir portail-api.meteofrance.fr") }
            OutlinedTextField(s.meteoFranceKey, { v -> Graph.settings.update { it.copy(meteoFranceKey = v.trim()) } },
                Modifier.fillMaxWidth(), label = { Text("Clé API (apikey)") }, singleLine = true,
                visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation())
            Row {
                TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Masquer les clés" else "Afficher les clés") }
                TextButton(enabled = !busy, onClick = {
                    busy = true; mfTest = "Test en cours…"
                    scope.launch {
                        mfTest = withContext(Dispatchers.IO) {
                            runCatching { BraFetcher { s.meteoFranceKey }.fetch(69) }.fold(
                                { "OK (${it.source}) : Couserans, bulletin du ${it.parsed.bulletinDateTime}, risque ${it.parsed.bera.riskMax}/5" },
                                { "Échec : ${it.message}" })
                        }
                        Graph.engine.clearCache(); busy = false
                    }
                }) { Text("Tester") }
            }
            if (mfTest.isNotEmpty()) Text(mfTest, style = MaterialTheme.typography.bodySmall)
        }

        Section("Téléchargement des BERA") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Téléchargement auto à 17 h", Modifier.weight(1f))
                Switch(s.autoDownloadBera, { v ->
                    Graph.settings.update { it.copy(autoDownloadBera = v) }
                    runCatching { BraSync.refreshSchedule(ctx) }
                })
            }
            Text("Télécharge les 36 massifs chaque soir à 17 h en cache local. Retente jusqu'à 3 fois toutes les heures si un bulletin manque ou date d'avant aujourd'hui.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            cacheSummary?.let { cs ->
                Text("Cache local : ${cs.cached}/${cs.total} massifs (${cs.upToDate} du jour)",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (sync.lastStatus.isNotEmpty()) {
                Text(sync.lastStatus, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !sync.running, onClick = { BraSync.syncNow(ctx) }) {
                    Text(if (sync.running) "Téléchargement ${sync.done}/${sync.total}…" else "Télécharger tous les BERA")
                }
                if (sync.running) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }

        Section("Réponses") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SMS max. par réponse BERA", Modifier.weight(1f))
                (1..Protocol.MAX_SMS).forEach { n ->
                    TextButton(onClick = { Graph.settings.update { it.copy(serverMaxSms = n) }; Graph.engine.clearCache() }) {
                        Text(if (s.serverMaxSms == n) "[$n]" else "$n", fontWeight = if (s.serverMaxSms == n) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ancien format NB1 (résumé court)", Modifier.weight(1f))
                Switch(s.serverNb1, { v -> Graph.settings.update { it.copy(serverNb1 = v) } })
            }
            Text(if (s.serverNb1) "NB1 : données + résumé en clair. À n'utiliser que pour d'anciennes versions de l'application."
                else "NB2 : données + texte complet du bulletin compressé par dictionnaire (recommandé).",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Requêtes en clair (BERA / METEO)", Modifier.weight(1f))
                Switch(s.acceptPlain, { v -> Graph.settings.update { it.copy(acceptPlain = v) } })
            }
            OutlinedTextField(s.ratePerHour.toString(), { v -> v.toIntOrNull()?.let { n -> Graph.settings.update { it.copy(ratePerHour = n.coerceIn(0, 999)) } } },
                Modifier.fillMaxWidth(), label = { Text("Requêtes max. par numéro et par heure (0 = illimité)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Journaliser tous les SMS reçus", Modifier.weight(1f))
                Switch(s.logAllSms, { v -> Graph.settings.update { it.copy(logAllSms = v) } })
            }
        }

        Section("Liste blanche") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("N'accepter que les numéros listés", Modifier.weight(1f))
                Switch(s.whitelistEnabled, { v -> Graph.settings.update { it.copy(whitelistEnabled = v) } })
            }
            Text("Par défaut tous les numéros sont acceptés.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            OutlinedTextField(s.whitelist, { v -> Graph.settings.update { it.copy(whitelist = v) } },
                Modifier.fillMaxWidth().heightIn(min = 100.dp), label = { Text("Un numéro par ligne (06… ou +336…)") },
                enabled = s.whitelistEnabled)
        }
        Section("Code d'accès") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ne répondre qu'aux SMS contenant le code", Modifier.weight(1f))
                Switch(s.codeEnabled, { v ->
                    Graph.settings.update { it.copy(codeEnabled = v, accessCode = it.accessCode.ifBlank { AccessCode.generate() }) }
                })
            }
            Text("Le code (un mot) est ajouté à la fin de la demande, ex. « NVB 69 3 ${s.accessCode.ifBlank { "motcode" }} ». " +
                "Sans code, le SMS est ignoré sans réponse. Se cumule avec la liste blanche.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(s.accessCode, { v -> Graph.settings.update { it.copy(accessCode = v.filter { c -> !c.isWhitespace() }.take(20)) } },
                    Modifier.weight(1f), label = { Text("Code") }, singleLine = true, enabled = s.codeEnabled)
                TextButton(enabled = s.codeEnabled, onClick = { Graph.settings.update { it.copy(accessCode = AccessCode.generate()) } }) { Text("Générer") }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun Modifier.clickableText(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)

@Composable
fun LogScreen() {
    val ctx = LocalContext.current
    val entries by Graph.log.entries.collectAsState()
    var filter by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRENCH) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), label = { Text("Filtrer (numéro, texte)") }, singleLine = true)
            TextButton(onClick = { confirm = true }) { Text("Effacer") }
        }
        val list = entries.asReversed().filter { filter.isBlank() || it.number.contains(filter) || it.body.contains(filter, true) || it.status.contains(filter, true) }
        Text("${list.size} SMS", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium, color = Color.Gray)
        LazyColumn(Modifier.fillMaxSize()) {
            items(list) { e ->
                var open by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().clickableText { open = !open }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (e.incoming) "⬇ Reçu" else "⬆ Envoyé", color = if (e.incoming) Navy else Ok, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(e.number, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))
                        Text(fmt.format(java.util.Date(e.time)), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                    Text("${e.role} · ${e.status} · ${e.body.length} car.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    Text(e.body, maxLines = if (open) Int.MAX_VALUE else 2, style = MaterialTheme.typography.bodySmall)
                    if (open) TextButton(onClick = { copyText(ctx, "sms", e.body) }) { Text("Copier") }
                }
                androidx.compose.material3.HorizontalDivider()
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        confirmButton = { TextButton(onClick = { Graph.log.clear(); confirm = false }) { Text("Effacer") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler") } },
        title = { Text("Effacer le journal ?") },
    )
}
