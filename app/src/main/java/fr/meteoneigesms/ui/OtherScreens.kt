package fr.meteoneigesms.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.meteoneigesms.Graph
import fr.meteoneigesms.proto.Protocol

@Composable
fun SettingsScreen() {
    val s by Graph.settings.state.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Section("Client") {
            OutlinedTextField(s.serverNumber, { v -> Graph.settings.update { it.copy(serverNumber = v.trim()) } }, Modifier.fillMaxWidth(),
                label = { Text("Numéro du téléphone serveur") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Text("C'est le numéro du téléphone qui fait tourner Meteo Neige SMS en mode serveur.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SMS demandés pour le BERA", Modifier.weight(1f))
                (1..Protocol.MAX_SMS).forEach { n ->
                    TextButton(onClick = { Graph.settings.update { it.copy(beraSms = n) } }) {
                        Text(if (s.beraSms == n) "[$n]" else "$n", fontWeight = if (s.beraSms == n) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Text("1 SMS : données et début du texte · 3 à 4 SMS : texte complet du bulletin (dans la limite de la place).",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            OutlinedTextField(s.clientCode, { v -> Graph.settings.update { it.copy(clientCode = v.filter { c -> !c.isWhitespace() }.take(20)) } },
                Modifier.fillMaxWidth(), label = { Text("Code d'accès du serveur (facultatif)") }, singleLine = true)
            Text("Si le serveur exige un code, il est ajouté à la fin de chaque demande. L'altitude météo se règle sur l'écran Météo.",
                style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        Section("Utilisation sans l'application") {
            Text("Depuis n'importe quel téléphone, envoyez au serveur :\n${Protocol.HELP_TEXT}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun AboutScreen() {
    val ctx = LocalContext.current
    fun open(u: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Section("Meteo Neige SMS") {
            Text("Bulletins d'estimation du risque d'avalanche (BERA) et météo de montagne par SMS, sans réseau de données.")
            Text("Avertissement : l'information transmise peut être abrégée. Elle ne remplace ni le bulletin officiel complet, ni l'observation sur le terrain, ni la formation à la sécurité en montagne.",
                style = MaterialTheme.typography.bodySmall, color = Bad)
        }
        Section("Données et licences") {
            listOf(
                "Bulletins avalanche : Météo-France, Licence Ouverte Etalab" to "https://www.data.gouv.fr/dataservices/api-bulletin-avalanche",
                "Prévisions météo : Open-Meteo.com (CC BY 4.0), modèles Météo-France" to "https://open-meteo.com/",
                "Fond de carte : © contributeurs OpenStreetMap (ODbL)" to "https://www.openstreetmap.org/copyright",
                "Tuiles vectorielles : Protomaps" to "https://protomaps.com/",
                "Contours des massifs : vigie-api / Météo-France (Licence Ouverte 2.0)" to "https://github.com/Axellum/vigie-api",
                "Moteur de carte : MapLibre Native (BSD 2-Clause)" to "https://maplibre.org/",
                "Polices : Noto Sans (SIL OFL 1.1)" to "https://fonts.google.com/noto",
            ).forEach { (t, u) -> TextButton(onClick = { open(u) }) { Text(t) } }
        }
    }
}
