package fr.meteoneigesms.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteoneigesms.proto.Labels
import fr.meteoneigesms.proto.Meteo
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayFmt = DateTimeFormatter.ofPattern("EEE d", Locale.FRENCH)
private val dayLong = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

private fun amount(v: Double) = if (v < 0.05) "" else if (v < 1) "%.1f".format(Locale.FRENCH, v) else v.roundToInt().toString()

@Composable
fun MeteoView(m: Meteo, raw: String, receivedAt: Long) {
    val ctx = LocalContext.current
    var showRaw by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Section("") {
            Text("Météo", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = Navy)
            Text("Altitude de la prévision : ${m.elevation?.let { "$it m" } ?: "?"}")
            Text("À partir du ${m.start.format(dayLong)} à ${m.start.hour} h · pas de ${m.stepHours} h", style = MaterialTheme.typography.bodySmall)
        }
        Section("Températures et précipitations") { TempChart(m, Modifier.fillMaxWidth().height(170.dp)) }
        Section("Détail par ${m.stepHours} h") {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Column(Modifier.width(78.dp)) {
                    listOf("Heure", "Temps", "Temp.", "Pluie mm", "Neige cm", "Vent km/h", "Rafales", "Iso 0 °C", "Nuages").forEach {
                        Text(it, Modifier.height(22.dp), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    }
                }
                m.steps.forEachIndexed { i, s ->
                    val t = m.stepTime(i)
                    val bg = if (t.hour < 6 || t.hour >= 21) Color(0xFFEFF1F5) else Color.Transparent
                    Column(Modifier.width(70.dp).background(bg).padding(horizontal = 2.dp)) {
                        @Composable fun cell(v: String, bold: Boolean = false, color: Color = Color.Unspecified) =
                            Text(v, Modifier.height(22.dp), style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color, maxLines = 1)
                        cell(if (t.hour == 0 || i == 0) t.format(dayFmt).take(3) + " ${t.hour}h" else "${t.hour}h", true)
                        cell(if (s.code == 0 && (t.hour < 7 || t.hour >= 19)) "Clair" else Labels.WMO_SHORT[s.code] ?: "–")
                        cell(s.temp?.let { "$it°" } ?: "–", true, if ((s.temp ?: 0) < 0) Color(0xFF1565C0) else Color(0xFFC62828))
                        cell(amount(s.precip), color = Color(0xFF2E7D32))
                        cell(amount(s.snow), color = Color(0xFF1565C0))
                        cell("${Labels.SLOPES_FR[s.dir]} ${s.wind ?: "–"}")
                        cell(s.gust?.toString() ?: "–")
                        cell(s.iso0?.toString() ?: "–")
                        cell(s.cloud?.let { "$it %" } ?: "–")
                    }
                }
            }
        }
        if (m.days.isNotEmpty()) Section("Jours suivants") {
            m.days.forEachIndexed { k, d ->
                val day = m.firstDay.plusDays(k.toLong())
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFF1F4F8)).padding(8.dp)) {
                    Text(day.format(dayFmt), Modifier.width(70.dp), fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Text("${Labels.wmoLabel(d.code)} · ${d.tmin ?: "?"}° / ${d.tmax ?: "?"}°")
                        Text(
                            listOfNotNull(
                                d.precip.takeIf { it >= 0.1 }?.let { "pluie ${amount(it)} mm" },
                                d.snow.takeIf { it >= 0.5 }?.let { "neige ${amount(it)} cm" },
                                "vent ${Labels.SLOPES_FR[d.dir]} ${d.windMax ?: "?"} km/h, raf. ${d.gustMax ?: "?"}",
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        Section("SMS reçu") {
            Text("Reçu le " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(receivedAt)) + " · ${raw.length} caractères",
                style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Masquer" else "Afficher le SMS brut") }
                TextButton(onClick = { copyText(ctx, "Météo", raw) }) { Text("Copier") }
            }
            if (showRaw) MonoBox(raw)
            Text("Données Open-Meteo (CC BY 4.0), modèles Météo-France AROME/ARPEGE.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TempChart(m: Meteo, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    Canvas(modifier) {
        val temps = m.steps.map { it.temp }
        val valid = temps.filterNotNull()
        if (valid.isEmpty()) return@Canvas
        val tMin = (valid.min() - 2).toFloat(); val tMax = (valid.max() + 2).toFloat()
        val left = 28.dp.toPx(); val bottom = size.height - 18.dp.toPx(); val top = 8.dp.toPx()
        val w = size.width - left
        val n = m.steps.size
        val dx = w / n
        fun y(t: Float) = bottom - (bottom - top) * (t - tMin) / (tMax - tMin)
        // Précipitations (barres)
        val pMax = m.steps.maxOf { maxOf(it.precip, it.snow) }.coerceAtLeast(2.0)
        m.steps.forEachIndexed { i, s ->
            val x = left + dx * i
            if (s.precip > 0) {
                val hh = ((bottom - top) * 0.5f * (s.precip / pMax)).toFloat()
                drawRect(Color(0x662E7D32), Offset(x + dx * 0.15f, bottom - hh), Size(dx * 0.35f, hh))
            }
            if (s.snow > 0) {
                val hh = ((bottom - top) * 0.5f * (s.snow / pMax)).toFloat()
                drawRect(Color(0x991565C0), Offset(x + dx * 0.5f, bottom - hh), Size(dx * 0.35f, hh))
            }
        }
        // Ligne 0 °C
        if (tMin < 0 && tMax > 0) drawLine(Color(0xFF90CAF9), Offset(left, y(0f)), Offset(size.width, y(0f)), 2f)
        // Courbe de température
        val path = Path()
        var started = false
        temps.forEachIndexed { i, t ->
            if (t == null) return@forEachIndexed
            val p = Offset(left + dx * i + dx / 2, y(t.toFloat()))
            if (!started) { path.moveTo(p.x, p.y); started = true } else path.lineTo(p.x, p.y)
        }
        drawPath(path, Color(0xFFC62828), style = Stroke(3f))
        // Axes et heures
        val style = TextStyle(fontSize = 9.sp, color = Color.Gray)
        listOf(tMin + 2, (tMin + tMax) / 2, tMax - 2).forEach { t ->
            val r = tm.measure("${t.roundToInt()}°", style)
            drawText(r, topLeft = Offset(0f, y(t) - r.size.height / 2))
        }
        m.steps.indices.filter { m.stepTime(it).hour % 12 == 0 }.forEach { i ->
            val t = m.stepTime(i)
            val r = tm.measure(if (t.hour == 0) t.format(dayFmt).take(3) else "12h", style)
            drawText(r, topLeft = Offset(left + dx * i, bottom + 3.dp.toPx()))
            drawLine(Color(0x22000000), Offset(left + dx * i, top), Offset(left + dx * i, bottom), 1f)
        }
    }
}
