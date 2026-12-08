package fr.meteoneigesms.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteoneigesms.proto.Bera
import fr.meteoneigesms.proto.Labels
import fr.meteoneigesms.proto.TextDico
import fr.meteoneigesms.proto.Massifs
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val longDate = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)
private val shortDate = DateTimeFormatter.ofPattern("EEE dd/MM", Locale.FRENCH)
private val dm = DateTimeFormatter.ofPattern("dd/MM")

@OptIn(ExperimentalLayoutApi::class)
/** Titres des champs NB2 (les libellés retirés par TextDico.normalize sont réaffichés ici). */
private val FIELD_TITLES = mapOf(
    TextDico.F_NATUREL to "Départs spontanés",
    TextDico.F_ACCIDENTEL to "Déclenchements provoqués",
    TextDico.F_TITRE to "Titre",
    TextDico.F_STABILITE to "Stabilité",
    TextDico.F_STABILITE_SANS_TITRE to "Stabilité",
    TextDico.F_QUALITE to "Qualité de la neige",
    TextDico.F_METEO to "Météo",
    TextDico.F_PENTE to "Pentes",
    TextDico.F_RISQUE_J2 to "Risque J+2",
)
private val FIELD_ORDER = listOf(
    TextDico.F_NATUREL, TextDico.F_ACCIDENTEL, TextDico.F_TITRE, TextDico.F_STABILITE,
    TextDico.F_STABILITE_SANS_TITRE, TextDico.F_QUALITE, TextDico.F_METEO, TextDico.F_PENTE, TextDico.F_RISQUE_J2,
)

@Composable
fun BeraView(b: Bera, raw: String, receivedAt: Long) {
    val ctx = LocalContext.current
    var showRaw by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        // En-tête
        Section("") {
            Text("BERA · ${b.massifName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Navy)
            Text("${Massifs.byId(b.massifId)?.chain ?: ""} · massif n° ${b.massifId}", color = Color.Gray)
            Text("Estimation pour le ${b.validDate.format(longDate)}", fontWeight = FontWeight.Medium)
            Text("Rédigé le ${b.bulletinDate.format(dm)} à ${b.bulletinHour} h" + if (b.amendment) " · AMENDEMENT" else "",
                style = MaterialTheme.typography.bodySmall)
            if (b.validDate.isBefore(today)) {
                Spacer(Modifier.height(4.dp))
                Text("Attention : ce bulletin concerne une date passée.", color = Bad, fontWeight = FontWeight.Bold)
            }
        }
        if (b.avis == 1) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp)).background(Bad).padding(10.dp)) {
                Text("FORT RISQUE D'AVALANCHE", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        // Risque
        Section("Risque d'avalanche") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RiskBadge(b.riskMax, 52)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("${b.riskMax} – ${Labels.RISK_WORD[b.riskMax] ?: "?"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Risque maximal sur le massif", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                RiskMountain(b, Modifier.size(170.dp, 140.dp))
                SlopeRose(b.slopes, Modifier.size(130.dp))
            }
            Text(slopeText(b), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
        // Texte : NB2 = texte complet par champ ; NB1 = résumé en clair
        if (b.fields.isNotEmpty()) {
            for (f in FIELD_ORDER) {
                val t = b.fields[f]?.trim().orEmpty()
                if (t.isNotEmpty()) Section(FIELD_TITLES.getValue(f)) { Text(t, style = MaterialTheme.typography.bodyLarge) }
            }
        } else if (b.text.isNotBlank()) {
            Section("Situation avalancheuse") { Text(b.text, style = MaterialTheme.typography.bodyLarge) }
        }
        // Situations typiques
        val sats = listOf(b.sat1, b.sat2).filter { it in 1..6 }.distinct()
        if (sats.isNotEmpty()) Section("Situations avalancheuses typiques") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sats.forEachIndexed { i, s -> AssistChip(onClick = {}, label = { Text((if (i == 0) "1. " else "2. ") + Labels.SAT[s]) }) }
            }
        }
        // Tendance et historique
        Section("Tendance et 7 derniers jours") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lendemain (J+2) : ")
                RiskBadge(b.riskMaxJ2, 30)
                Spacer(Modifier.width(8.dp))
                Text(when {
                    b.riskMaxJ2 == 0 -> "non précisé"
                    b.riskMaxJ2 > b.riskMax -> "en hausse"
                    b.riskMaxJ2 < b.riskMax -> "en baisse"
                    else -> "stable"
                })
            }
            if (b.history.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    b.history.forEachIndexed { i, r ->
                        val d = b.validDate.minusDays((b.history.size - i).toLong())
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            RiskBadge(r, 28)
                            Text(d.format(DateTimeFormatter.ofPattern("EEE", Locale.FRENCH)).take(3), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        // Enneigement
        Section("Enneigement (cm)") {
            Row(Modifier.fillMaxWidth()) {
                Text("Altitude", Modifier.weight(1f), color = Color.Gray)
                Text("Nord", Modifier.weight(1f), color = Color.Gray)
                Text("Sud", Modifier.weight(1f), color = Color.Gray)
            }
            b.snowLevels.sortedByDescending { it.alt }.forEach { l ->
                Row(Modifier.fillMaxWidth()) {
                    Text("${l.alt} m", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text(l.north?.toString() ?: "–", Modifier.weight(1f))
                    Text(l.south?.toString() ?: "–", Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Limite de l'enneigement : nord ${b.snowLimitN?.let { "$it m" } ?: "–"} · sud ${b.snowLimitS?.let { "$it m" } ?: "–"}",
                style = MaterialTheme.typography.bodySmall)
        }
        // Neige fraîche
        if (b.fresh.isNotEmpty()) Section("Neige fraîche à ${b.freshAlt?.let { "$it m" } ?: "?"} (cm / 24 h)") {
            FreshChart(b, Modifier.fillMaxWidth().height(130.dp))
        }
        // Météo
        if (b.meteo.isNotEmpty()) Section("Aperçu météo") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val base = b.validDate.minusDays(1).atStartOfDay().plusHours(b.meteoStartHour.toLong())
                b.meteo.forEachIndexed { i, m ->
                    val t = base.plusHours(6L * i)
                    Column(
                        Modifier.width(118.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF1F4F8)).padding(8.dp)
                    ) {
                        Text("${t.format(DateTimeFormatter.ofPattern("EEE", Locale.FRENCH))} ${t.hour} h", fontWeight = FontWeight.Bold)
                        Text(Labels.tsLabel(m.ts), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                        Text("Iso 0 °C : ${m.iso0?.let { "$it m" } ?: "–"}", style = MaterialTheme.typography.bodySmall)
                        if (m.rainSnow != null) Text("Pluie-neige : ${m.rainSnow} m", style = MaterialTheme.typography.bodySmall)
                        if (m.cloudSea != null) Text("Mer de nuages : ${m.cloudSea} m", style = MaterialTheme.typography.bodySmall)
                        Text("Vent ${b.windAlt1 ?: "?"} m : ${wind(m.ff1, m.dd1)}", style = MaterialTheme.typography.bodySmall)
                        Text("Vent ${b.windAlt2 ?: "?"} m : ${wind(m.ff2, m.dd2)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Section("SMS reçu") {
            Text("Reçu le " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(receivedAt)) + " · ${raw.length} caractères",
                style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Masquer" else "Afficher le SMS brut") }
                TextButton(onClick = { copyText(ctx, "BERA", raw) }) { Text("Copier") }
            }
            if (showRaw) MonoBox(raw)
            Text("Source : Météo-France (BRA), Licence Ouverte. Ne remplace pas le bulletin officiel complet.",
                style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun wind(ff: Int?, dd: Int?): String =
    if (ff == null) "–" else "${dd?.let { Labels.DIRS.getOrNull(it) } ?: ""} $ff km/h".trim()

private fun slopeText(b: Bera): String = when (b.slopes) {
    0 -> "Aucune orientation plus particulièrement exposée"
    0xFF -> "Toutes orientations"
    else -> "Pentes les plus dangereuses : " + (0..7).filter { b.slope(it) }.joinToString(", ") { Labels.SLOPES_FR[it] }
}

private fun DrawScope.label(tm: TextMeasurer, s: String, center: Offset, size: Int = 12, bold: Boolean = true, color: Color = Color.Black) {
    val r = tm.measure(s, TextStyle(fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color))
    drawText(r, topLeft = Offset(center.x - r.size.width / 2f, center.y - r.size.height / 2f))
}

private fun DrawScope.badge(tm: TextMeasurer, r: Int, evol: Int, c: Offset, side: Float) {
    val txt = if (evol > 0 && evol != r) "$r→$evol" else "$r"
    val w = if (txt.length > 1) side * 1.9f else side
    drawRoundRect(riskColor(r), Offset(c.x - w / 2, c.y - side / 2), Size(w, side), androidx.compose.ui.geometry.CornerRadius(6f))
    drawRoundRect(Color.Black, Offset(c.x - w / 2, c.y - side / 2), Size(w, side), androidx.compose.ui.geometry.CornerRadius(6f), style = Stroke(1.5f))
    label(tm, txt, c, 15, true, riskTextColor(r))
}

/** Montagne avec la répartition du risque (altitude, E/O ou S/N). */
@Composable
fun RiskMountain(b: Bera, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val peak = Offset(w * 0.5f, h * 0.05f)
        val path = Path().apply { moveTo(w * 0.05f, h * 0.95f); lineTo(peak.x, peak.y); lineTo(w * 0.95f, h * 0.95f); close() }
        drawPath(path, Color(0xFFE3ECF4))
        drawPath(path, Color(0xFF5B7894), style = Stroke(3f))
        val side = 30.dp.toPx()
        when (b.locType) {
            1 -> {
                val y = h * 0.5f
                drawLine(Color(0xFF1F4E79), Offset(w * 0.02f, y), Offset(w * 0.98f, y), 3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                label(tm, "${b.altitude ?: "?"} m", Offset(w * 0.86f, y - 12.dp.toPx()), 11, false)
                badge(tm, b.risk2, b.evol2, Offset(w * 0.5f, h * 0.32f), side)
                badge(tm, b.risk1, b.evol1, Offset(w * 0.5f, h * 0.74f), side)
            }
            2, 3 -> {
                drawLine(Color(0xFF1F4E79), peak, Offset(w * 0.5f, h * 0.95f), 3f)
                val (l, r) = if (b.locType == 2) "O" to "E" else "N" to "S"
                // risk1 = E (ou S), risk2 = O (ou N)
                badge(tm, b.risk2, b.evol2, Offset(w * 0.33f, h * 0.72f), side)
                badge(tm, b.risk1, b.evol1, Offset(w * 0.67f, h * 0.72f), side)
                label(tm, l, Offset(w * 0.1f, h * 0.55f)); label(tm, r, Offset(w * 0.9f, h * 0.55f))
            }
            else -> badge(tm, b.risk1.takeIf { it > 0 } ?: b.riskMax, b.evol1, Offset(w * 0.5f, h * 0.62f), side)
        }
    }
}

/** Rose des 8 orientations (secteurs foncés = pentes les plus dangereuses). */
@Composable
fun SlopeRose(slopes: Int, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val rOut = size.minDimension / 2 - 14.dp.toPx()
        val rIn = rOut * 0.28f
        for (i in 0 until 8) {
            val a0 = Math.toRadians(-90.0 + i * 45 - 22.5); val a1 = Math.toRadians(-90.0 + i * 45 + 22.5)
            val p = Path().apply {
                moveTo(c.x + rIn * cos(a0).toFloat(), c.y + rIn * sin(a0).toFloat())
                lineTo(c.x + rOut * cos(a0).toFloat(), c.y + rOut * sin(a0).toFloat())
                lineTo(c.x + rOut * cos(a1).toFloat(), c.y + rOut * sin(a1).toFloat())
                lineTo(c.x + rIn * cos(a1).toFloat(), c.y + rIn * sin(a1).toFloat())
                close()
            }
            val on = (slopes shr (7 - i)) and 1 == 1
            drawPath(p, if (on) Color(0xFF1F2F3F) else Color(0xFFF2F2F2))
            drawPath(p, Color(0xFF7A8A99), style = Stroke(1.5f))
            val la = Math.toRadians(-90.0 + i * 45)
            val lr = rOut + 8.dp.toPx()
            label(tm, Labels.SLOPES_FR[i], Offset(c.x + lr * cos(la).toFloat(), c.y + lr * sin(la).toFloat()), 10, i % 2 == 0)
        }
    }
}

@Composable
private fun FreshChart(b: Bera, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    Canvas(modifier) {
        val n = b.fresh.size
        val maxV = (b.fresh.maxOf { maxOf(it.max ?: 0, it.rain ?: 0) }).coerceAtLeast(10).toFloat()
        val bottom = size.height - 18.dp.toPx(); val top = 14.dp.toPx()
        val colW = size.width / n
        b.fresh.forEachIndexed { i, f ->
            val x = colW * i + colW / 2
            val d = b.freshStart.plusDays(i.toLong())
            label(tm, d.format(shortDate).take(6), Offset(x, size.height - 8.dp.toPx()), 10, false)
            val mx = f.max ?: 0; val mn = f.min ?: 0
            val hMax = (bottom - top) * mx / maxV; val hMin = (bottom - top) * mn / maxV
            val bw = colW * 0.45f
            drawRect(Color(0xFFB7D3EC), Offset(x - bw / 2, bottom - hMax), Size(bw, hMax))
            drawRect(Color(0xFF3A7CA5), Offset(x - bw / 2, bottom - hMin), Size(bw, hMin))
            label(tm, if (mx == mn) "$mx" else "$mn-$mx", Offset(x, bottom - hMax - 8.dp.toPx()), 10, true)
            f.rain?.takeIf { it > 0 }?.let { label(tm, "pluie $it mm", Offset(x, bottom - hMax - 20.dp.toPx()), 9, false, Color(0xFF2E7D32)) }
        }
        drawLine(Color.Gray, Offset(0f, bottom), Offset(size.width, bottom), 1.5f)
    }
}
