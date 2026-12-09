package fr.meteoneigesms.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import fr.meteoneigesms.Graph
import fr.meteoneigesms.server.BraSync

private enum class Overlay { NONE, LOG, SETTINGS, ABOUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeigeApp() {
    val s by Graph.settings.state.collectAsState()
    var menu by rememberSaveable { mutableStateOf(false) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    var serverTab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = overlay != Overlay.NONE) { overlay = Overlay.NONE }

    val title = when (overlay) {
        Overlay.LOG -> "Journal des SMS"
        Overlay.SETTINGS -> "Paramètres"
        Overlay.ABOUT -> "À propos"
        Overlay.NONE -> if (s.serverMode) "Meteo Neige SMS · Serveur" else if (ClientModel.beraTab) "Meteo Neige SMS · BERA" else "Meteo Neige SMS · Météo"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (overlay != Overlay.NONE) IconButton(onClick = { overlay = Overlay.NONE }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy, titleContentColor = Color.White,
                    actionIconContentColor = Color.White, navigationIconContentColor = Color.White),
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text((if (!s.serverMode) "● " else "○ ") + "Mode client") },
                            leadingIcon = { Icon(NvIcons.Mountain, null) },
                            onClick = { Graph.settings.update { it.copy(serverMode = false) }; runCatching { BraSync.refreshSchedule(Graph.app) }; overlay = Overlay.NONE; menu = false })
                        DropdownMenuItem(text = { Text((if (s.serverMode) "● " else "○ ") + "Mode serveur") },
                            leadingIcon = { Icon(NvIcons.Antenna, null) },
                            onClick = { Graph.settings.update { it.copy(serverMode = true) }; runCatching { BraSync.refreshSchedule(Graph.app) }; overlay = Overlay.NONE; menu = false })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Journal des SMS") }, leadingIcon = { Icon(NvIcons.ListIcon, null) },
                            onClick = { overlay = Overlay.LOG; menu = false })
                        DropdownMenuItem(text = { Text("Paramètres") }, leadingIcon = { Icon(Icons.Filled.Settings, null) },
                            onClick = { overlay = Overlay.SETTINGS; menu = false })
                        DropdownMenuItem(text = { Text("À propos") }, leadingIcon = { Icon(Icons.Filled.Info, null) },
                            onClick = { overlay = Overlay.ABOUT; menu = false })
                    }
                },
            )
        },
        bottomBar = {
            if (overlay == Overlay.NONE) NavigationBar {
                if (!s.serverMode) {
                    NavigationBarItem(ClientModel.beraTab, { ClientModel.beraTab = true }, { Icon(NvIcons.Mountain, null) }, label = { Text("BERA") })
                    NavigationBarItem(!ClientModel.beraTab, { ClientModel.beraTab = false }, { Icon(NvIcons.Cloud, null) }, label = { Text("Météo") })
                } else {
                    NavigationBarItem(serverTab == 0, { serverTab = 0 }, { Icon(NvIcons.Antenna, null) }, label = { Text("Écoute") })
                    NavigationBarItem(serverTab == 1, { serverTab = 1 }, { Icon(NvIcons.Gear, null) }, label = { Text("Configuration") })
                    NavigationBarItem(serverTab == 2, { serverTab = 2 }, { Icon(NvIcons.ListIcon, null) }, label = { Text("Journal") })
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (overlay) {
                Overlay.LOG -> LogScreen()
                Overlay.SETTINGS -> SettingsScreen()
                Overlay.ABOUT -> AboutScreen()
                Overlay.NONE -> if (!s.serverMode) {
                    // clé distincte : chaque onglet garde son propre état
                    if (ClientModel.beraTab) ClientScreen(true) else ClientScreen(false)
                } else when (serverTab) {
                    0 -> ServerHome()
                    1 -> ServerConfig()
                    else -> LogScreen()
                }
            }
        }
    }
}
