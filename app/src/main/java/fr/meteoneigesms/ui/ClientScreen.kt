package fr.meteoneigesms.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import fr.meteoneigesms.Graph
import fr.meteoneigesms.proto.Massifs
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Response
import fr.meteoneigesms.server.SendState
import fr.meteoneigesms.server.SmsSender
import kotlinx.coroutines.delay

private const val KIND_BERA = "bera"
private const val KIND_METEO = "meteo"

@Composable
fun ClientScreen(bera: Boolean) {
    val step = if (bera) ClientModel.beraStep else ClientModel.meteoStep
    fun go(s: Int) { if (bera) ClientModel.beraStep = s else ClientModel.meteoStep = s }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (step) {
                0 -> PickStep(bera) { go(1) }
                1 -> WaitStep(bera) { go(2) }
                else -> ResultStep(bera)
            }
        }
        StepBar(step) { go(it.coerceIn(0, 2)) }
    }
}

/** Barre d'étapes : pastilles numérotées 1, 2, 3, cliquables pour aller directement à l'étape. */
@Composable
internal fun StepBar(step: Int, onGo: (Int) -> Unit) {
    val labels = listOf("Position", "Réponse", "Bulletin")
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onGo(step - 1) }, enabled = step > 0) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Précédent") }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { i, l ->
                val on = i == step
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp)).clickable { onGo(i) }.padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background(if (on) Navy else Color(0xFFB0B7C3)),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(4.dp))
                    Text(l, style = MaterialTheme.typography.labelMedium, color = if (on) Navy else Color.DarkGray,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
        IconButton(onClick = { onGo(step + 1) }, enabled = step < 2) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Suivant") }
    }
}

@Composable
private fun PickStep(bera: Boolean, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val settings by Graph.settings.state.collectAsState()
    var center by remember { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    // Altitude de la prévision : 0 = automatique (relief du point)
    var altitude by remember { mutableFloatStateOf((settings.meteoAltitude ?: 0).toFloat()) }

    fun setPoint(lat: Double, lon: Double, fromGps: Boolean) {
        ClientModel.point = lat to lon
        if (bera) Graph.geo.nearest(lat, lon, 5.0)?.let { ClientModel.massif = it }
        Graph.settings.update { it.copy(lastLat = lat, lastLon = lon, lastMassif = ClientModel.massif) }
        if (fromGps) center++
    }

    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) {
            locating = true
            currentLocation(ctx) { l -> locating = false; if (l != null) setPoint(l.latitude, l.longitude, true)
                else Toast.makeText(ctx, "Position indisponible (activez la localisation)", Toast.LENGTH_LONG).show() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            OfflineMap(
                modifier = Modifier.fillMaxSize(),
                point = ClientModel.point,
                showMassifs = bera,
                selectedMassif = if (bera) ClientModel.massif else null,
                centerRequest = center,
                onPick = { lat, lon -> setPoint(lat, lon, false) },
            )
            FloatingActionButton(
                onClick = { locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
            ) {
                if (locating) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(NvIcons.Target, "Me géolocaliser")
            }
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
            val p = ClientModel.point
            val message: String? = if (bera) {
                MassifSelector(ClientModel.massif) { ClientModel.massif = it; Graph.settings.update { s -> s.copy(lastMassif = it) } }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nombre de SMS : ", style = MaterialTheme.typography.bodyMedium)
                    SingleChoiceSegmentedButtonRow {
                        (1..Protocol.MAX_SMS).forEach { n ->
                            SegmentedButton(
                                selected = settings.beraSms == n,
                                onClick = { Graph.settings.update { it.copy(beraSms = n) } },
                                shape = SegmentedButtonDefaults.itemShape(n - 1, Protocol.MAX_SMS),
                            ) { Text("$n") }
                        }
                    }
                }
                when {
                    ClientModel.massif != null -> Protocol.beraRequest(ClientModel.massif!!, settings.beraSms)
                    p != null -> Protocol.beraRequest(p.first, p.second, settings.beraSms)
                    else -> null
                }?.let { Protocol.withAccessCode(it, settings.clientCode) }
            } else {
                if (p == null) Text("Touchez la carte ou utilisez la géolocalisation.", style = MaterialTheme.typography.bodyMedium)
                val alt = altitude.roundToInt()
                Text(
                    "Altitude de la prévision : " + if (alt == 0) "auto (relief du point)" else "$alt m",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = altitude,
                    onValueChange = { altitude = (it / 100f).roundToInt() * 100f },
                    onValueChangeFinished = { Graph.settings.update { it.copy(meteoAltitude = altitude.roundToInt().takeIf { a -> a > 0 }) } },
                    valueRange = 0f..5000f,
                    steps = 49,
                    modifier = Modifier.fillMaxWidth(),
                )
                p?.let { Protocol.withAccessCode(Protocol.meteoRequest(it.first, it.second, alt.takeIf { a -> a > 0 }), settings.clientCode) }
            }
            Spacer(Modifier.height(8.dp))
            if (message == null) Text("Choisissez un massif ou un point sur la carte.", color = Color.Gray)
            else SendControls(message, bera, onSent)
        }
    }
}

@Composable
private fun MassifSelector(selected: Int?, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selected?.let { "Massif : ${Massifs.name(it)} ($it)" } ?: "Choisir un massif…")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            var chain = ""
            Massifs.all.forEach { m ->
                if (m.chain != chain) {
                    chain = m.chain
                    Text(chain, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = Navy, fontWeight = FontWeight.Bold)
                }
                DropdownMenuItem(text = { Text("${m.name} (${m.id})") }, onClick = { onSelect(m.id); open = false })
            }
        }
    }
}

@Composable
private fun SendControls(message: String, bera: Boolean, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val settings by Graph.settings.state.collectAsState()
    var sendId by remember { mutableIntStateOf(-1) }
    val states by SmsSender.states.collectAsState()
    var numberField by remember { mutableStateOf(settings.serverNumber) }

    fun markWaiting() {
        val now = System.currentTimeMillis()
        if (bera) ClientModel.waitingSinceBera = now else ClientModel.waitingSinceMeteo = now
        ClientModel.lastError = null
    }
    fun openSmsApp() {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${settings.serverNumber}")).putExtra("sms_body", message)
        runCatching { ctx.startActivity(i) }.onFailure { Toast.makeText(ctx, "Aucune application SMS", Toast.LENGTH_LONG).show() }
        markWaiting(); onSent()
    }
    fun sendDirect() {
        sendId = SmsSender.send(ctx, settings.serverNumber, message, "client")
    }
    val sendPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.SEND_SMS] == true) sendDirect() else openSmsApp()
    }

    Text("SMS à envoyer au serveur :", style = MaterialTheme.typography.labelLarge)
    MonoBox(message)
    if (settings.serverNumber.isBlank()) {
        OutlinedTextField(
            value = numberField, onValueChange = { numberField = it },
            label = { Text("Numéro du téléphone serveur") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { Graph.settings.update { it.copy(serverNumber = numberField.trim()) } }) { Text("Enregistrer le numéro") }
    } else {
        Text("Destinataire : ${settings.serverNumber}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { copyText(ctx, "requête", message) }) { Text("Copier") }
        FilledTonalButton(onClick = { openSmsApp() }, enabled = settings.serverNumber.isNotBlank()) { Text("Appli SMS") }
        Button(
            onClick = {
                val perms = arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS)
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) sendDirect()
                else sendPerm.launch(perms)
            },
            enabled = settings.serverNumber.isNotBlank(),
        ) { Text("Envoyer") }
    }

    val st = states[sendId]
    if (sendId >= 0 && st != null) {
        when (st) {
            SendState.SENDING -> AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text("Envoi du SMS…") },
                text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Spacer(Modifier.width(16.dp)); Text("Patientez") } },
            )
            SendState.SENT -> LaunchedEffect(sendId) { markWaiting(); sendId = -1; onSent() }
            SendState.FAILED -> AlertDialog(
                onDismissRequest = { sendId = -1 },
                confirmButton = { TextButton(onClick = { sendId = -1 }) { Text("OK") } },
                dismissButton = { TextButton(onClick = { sendId = -1; openSmsApp() }) { Text("Utiliser l'appli SMS") } },
                title = { Text("Échec de l'envoi") },
                text = { Text("Le SMS n'a pas pu être envoyé (réseau, crédit, numéro ?).") },
            )
        }
    }
}

/** Traite un texte de réponse (reçu ou collé). Renvoie un message d'erreur ou null si décodé. */
fun acceptResponse(raw: String, bera: Boolean): String? = try {
    when (val r = Protocol.parseResponse(raw)) {
        is Response.Error -> "Le serveur répond : ${r.message} (code ${r.code})"
        is Response.BeraResp -> { Graph.results.save(KIND_BERA, raw); if (!bera) "Bulletin BERA reçu (voir l'onglet BERA)" else null }
        is Response.MeteoResp -> { Graph.results.save(KIND_METEO, raw); if (bera) "Prévision météo reçue (voir l'onglet Météo)" else null }
    }
} catch (e: Exception) { "Impossible de décoder : ${e.message}" }

@Composable
private fun WaitStep(bera: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val since = if (bera) ClientModel.waitingSinceBera else ClientModel.waitingSinceMeteo
    val canReceive = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var pasted by remember { mutableStateOf("") }
    val prefixes = if (bera) listOf(Protocol.RESP_BERA, Protocol.RESP_BERA2) else listOf(Protocol.RESP_METEO)
    val prefix = prefixes.last()

    LaunchedEffect(since) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(since) {
        Graph.inbox.collect { sms ->
            if (since > 0 && sms.time >= since - 5000 && (prefixes.any { sms.body.contains(it) } || sms.body.contains(Protocol.RESP_ERROR))) {
                val err = acceptResponse(sms.body, bera)
                ClientModel.lastError = err
                if (err == null) onDone()
            }
        }
    }
    val recvPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (since > 0 && canReceive) {
            CircularProgressIndicator(Modifier.size(56.dp))
            Spacer(Modifier.height(12.dp))
            val s = ((now - since) / 1000).coerceAtLeast(0)
            Text("En attente de la réponse du serveur… %d:%02d".format(s / 60, s % 60), style = MaterialTheme.typography.titleMedium)
            Text("La réponse arrive en général en moins d'une minute (jusqu'à 4 SMS).", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        } else if (!canReceive) {
            Text("L'application n'a pas l'autorisation de lire les SMS reçus : copiez-collez la réponse ci-dessous.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { recvPerm.launch(Manifest.permission.RECEIVE_SMS) }) { Text("Autoriser la réception des SMS") }
        } else {
            Text("Aucune demande en cours. Vous pouvez coller une réponse reçue ci-dessous.", color = Color.Gray)
        }
        ClientModel.lastError?.let {
            Spacer(Modifier.height(12.dp))
            Section("Message") { Text(it, color = Bad) }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Text("Saisie manuelle de la réponse", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = pasted, onValueChange = { pasted = it },
            placeholder = { Text("$prefix…") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pasted = pasteText(ctx) }) { Text("Coller") }
            Button(onClick = {
                val err = acceptResponse(pasted, bera)
                ClientModel.lastError = err
                if (err == null) { pasted = ""; onDone() }
            }, enabled = pasted.isNotBlank()) { Text("Décoder") }
        }
        Text("Astuce : si la réponse est en plusieurs SMS, collez-les à la suite dans l'ordre.", color = Color.Gray,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ResultStep(bera: Boolean) {
    val kind = if (bera) KIND_BERA else KIND_METEO
    val raw = remember(ClientModel.beraStep, ClientModel.meteoStep) { Graph.results.get(kind) }
    if (raw == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Aucun ${if (bera) "bulletin" else "prévision"} reçu pour l'instant.", color = Color.Gray)
        }
        return
    }
    val decoded = remember(raw) { runCatching { Protocol.parseResponse(raw) } }
    decoded.onSuccess { r ->
        when (r) {
            is Response.BeraResp -> BeraView(r.bera, raw, Graph.results.time(kind))
            is Response.MeteoResp -> MeteoView(r.meteo, raw, Graph.results.time(kind))
            is Response.Error -> Text(r.message)
        }
    }.onFailure { Text("Réponse illisible : ${it.message}", Modifier.padding(16.dp), color = Bad) }
}
