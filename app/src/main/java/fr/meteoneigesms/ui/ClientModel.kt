package fr.meteoneigesms.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.meteoneigesms.Graph

/** État de l'écran client (conservé pendant la vie du processus). */
object ClientModel {
    var beraTab by mutableStateOf(true)
    var beraStep by mutableIntStateOf(0)
    var meteoStep by mutableIntStateOf(0)
    var point by mutableStateOf(
        Graph.settings.value.let { s -> if (s.lastLat != null && s.lastLon != null) s.lastLat to s.lastLon else null }
    )
    var massif by mutableStateOf(Graph.settings.value.lastMassif)
    var waitingSinceBera by mutableLongStateOf(0L)
    var waitingSinceMeteo by mutableLongStateOf(0L)
    var lastError by mutableStateOf<String?>(null)
}
