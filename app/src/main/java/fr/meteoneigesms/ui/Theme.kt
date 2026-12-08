package fr.meteoneigesms.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

val Navy = Color(0xFF1F4E79)
val Ok = Color(0xFF2E7D32)
val Bad = Color(0xFFC62828)

/** Couleurs européennes des niveaux de risque. */
fun riskColor(r: Int): Color = when (r) {
    1 -> Color(0xFFCCFF66)
    2 -> Color(0xFFFFFF00)
    3 -> Color(0xFFFF9900)
    4 -> Color(0xFFFF0000)
    5 -> Color(0xFF8B0000)
    else -> Color(0xFFBDBDBD)
}
fun riskTextColor(r: Int): Color = if (r >= 5) Color.White else Color.Black

@Composable
fun NeigeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy, onPrimary = Color.White,
            secondary = Color(0xFF3A7CA5), tertiary = Color(0xFFE07A1F),
            primaryContainer = Color(0xFFD6E6F5), onPrimaryContainer = Color(0xFF0B2740),
            surfaceVariant = Color(0xFFEEF2F6),
        ),
        content = content,
    )
}

object NvIcons {
    val Mountain: ImageVector = ImageVector.Builder("mountain", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(2f, 20f); lineTo(9f, 7f); lineTo(13f, 13f); lineTo(15f, 10f); lineTo(22f, 20f); close()
        }
    }.build()
    val Cloud: ImageVector = ImageVector.Builder("cloud", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 19f); lineTo(18f, 19f)
            curveTo(21f, 19f, 23f, 17f, 23f, 14.5f); curveTo(23f, 12f, 21f, 10f, 18.5f, 10f)
            curveTo(17.8f, 6.5f, 15f, 4f, 11.5f, 4f); curveTo(8.5f, 4f, 6f, 6f, 5.3f, 9f)
            curveTo(2.8f, 9.4f, 1f, 11.5f, 1f, 14f); curveTo(1f, 16.8f, 3.2f, 19f, 6f, 19f); close()
        }
    }.build()
    val Antenna: ImageVector = ImageVector.Builder("antenna", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 9f); lineTo(13f, 9f); lineTo(15f, 22f); lineTo(13f, 22f); lineTo(12f, 15f); lineTo(11f, 22f); lineTo(9f, 22f); close()
            moveTo(12f, 5f); curveTo(13.1f, 5f, 14f, 5.9f, 14f, 7f); curveTo(14f, 8.1f, 13.1f, 9f, 12f, 9f)
            curveTo(10.9f, 9f, 10f, 8.1f, 10f, 7f); curveTo(10f, 5.9f, 10.9f, 5f, 12f, 5f); close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f) {
            moveTo(7.5f, 3f); curveTo(5f, 5.5f, 5f, 8.5f, 7.5f, 11f)
            moveTo(16.5f, 3f); curveTo(19f, 5.5f, 19f, 8.5f, 16.5f, 11f)
        }
    }.build()
    val Gear: ImageVector = ImageVector.Builder("gear", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f) {
            moveTo(12f, 8f); curveTo(14.2f, 8f, 16f, 9.8f, 16f, 12f); curveTo(16f, 14.2f, 14.2f, 16f, 12f, 16f)
            curveTo(9.8f, 16f, 8f, 14.2f, 8f, 12f); curveTo(8f, 9.8f, 9.8f, 8f, 12f, 8f); close()
            moveTo(12f, 2f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 22f)
            moveTo(2f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(22f, 12f)
            moveTo(4.9f, 4.9f); lineTo(7f, 7f); moveTo(17f, 17f); lineTo(19.1f, 19.1f)
            moveTo(4.9f, 19.1f); lineTo(7f, 17f); moveTo(17f, 7f); lineTo(19.1f, 4.9f)
        }
    }.build()
    val ListIcon: ImageVector = ImageVector.Builder("list", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(4f, 6f); lineTo(20f, 6f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 18f); lineTo(20f, 18f)
        }
    }.build()
    val Target: ImageVector = ImageVector.Builder("target", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
            moveTo(12f, 5f); curveTo(15.9f, 5f, 19f, 8.1f, 19f, 12f); curveTo(19f, 15.9f, 15.9f, 19f, 12f, 19f)
            curveTo(8.1f, 19f, 5f, 15.9f, 5f, 12f); curveTo(5f, 8.1f, 8.1f, 5f, 12f, 5f); close()
            moveTo(12f, 1f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 23f)
            moveTo(1f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(23f, 12f)
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 9f); curveTo(13.7f, 9f, 15f, 10.3f, 15f, 12f); curveTo(15f, 13.7f, 13.7f, 15f, 12f, 15f)
            curveTo(10.3f, 15f, 9f, 13.7f, 9f, 12f); curveTo(9f, 10.3f, 10.3f, 9f, 12f, 9f); close()
        }
    }.build()
}
