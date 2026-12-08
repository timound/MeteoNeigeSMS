package fr.meteoneigesms

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import fr.meteoneigesms.server.ListeningService
import fr.meteoneigesms.ui.NeigeApp
import fr.meteoneigesms.ui.NeigeTheme

class MainActivity : ComponentActivity() {
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        val s = Graph.settings.value
        if (s.serverMode && s.listening && !ListeningService.running.value) runCatching { ListeningService.start(this) }
        setContent { NeigeTheme { NeigeApp() } }
    }
}
