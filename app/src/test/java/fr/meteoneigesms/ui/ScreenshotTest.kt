package fr.meteoneigesms.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import fr.meteoneigesms.server.Summary
import fr.meteoneigesms.data.BraXmlParser
import fr.meteoneigesms.data.OpenMeteoClient
import fr.meteoneigesms.proto.BeraCodec
import fr.meteoneigesms.proto.Gsm7
import fr.meteoneigesms.proto.MeteoCodec
import fr.meteoneigesms.proto.Protocol
import fr.meteoneigesms.proto.Response
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime

/** Génère des PNG des écrans dans app/build/screens (activé par -Dscreens=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2200dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, content: @Composable () -> Unit) {
        Assume.assumeTrue(System.getProperty("screens") == "true")
        rule.setContent { NeigeTheme { content() } }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val out = File(System.getProperty("user.dir"), "build/screens/$name.png").apply { parentFile!!.mkdirs() }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun res(path: String) = File(javaClass.classLoader!!.getResource(path)!!.toURI())

    @Test fun bera() {
        val p = res("bra").listFiles()!!.first { it.name.contains("COUSERANS", true) || it.name.contains("Couserans") }.inputStream().use { BraXmlParser.parse(it) }
        val head = Protocol.RESP_BERA + BeraCodec.encodePayload(p.bera)
        val text = Summary.extractive(p.texts, Gsm7.capacity(3) - head.length - 1)
        val sms = "$head $text"
        val b = (Protocol.parseResponse(sms) as Response.BeraResp).bera
        shot("bera") { BeraView(b, sms, System.currentTimeMillis()) }
    }

    @Test fun beraNb2() {
        val p = res("bra").listFiles()!!.first { it.name.contains("Couserans") }.inputStream().use { BraXmlParser.parse(it) }
        val sms = Protocol.beraResponseCoded(BeraCodec.encodePayload(p.bera), p.fields, 4)
        val b = (Protocol.parseResponse(sms) as Response.BeraResp).bera
        shot("bera_nb2") { BeraView(b, sms, System.currentTimeMillis()) }
    }

    @Test fun meteo() {
        val json = res("meteo/chamonix.json").readText()
        val m = OpenMeteoClient.parse(json, 45.92, 6.87, 3, LocalDateTime.of(2026, 12, 7, 14, 20))
        val sms = Protocol.meteoResponse(MeteoCodec.encodeFitting(m, Gsm7.SINGLE - 3))
        val d = (Protocol.parseResponse(sms) as Response.MeteoResp).meteo
        shot("meteo") { MeteoView(d, sms, System.currentTimeMillis()) }
    }

    @Test fun stepBar() = shot("stepbar") { androidx.compose.foundation.layout.Column { StepBar(0) {}; StepBar(1) {}; StepBar(2) {} } }
    @Test fun serverHome() = shot("server_home") { ServerHome() }
    @Test fun serverConfig() = shot("server_config") { fr.meteoneigesms.Graph.settings.update { it.copy(codeEnabled = true, accessCode = "myrtille") }; ServerConfig() }
    @Test fun settings() = shot("settings") { SettingsScreen() }
    @Test fun app() = shot("app_server") { fr.meteoneigesms.Graph.settings.update { it.copy(serverMode = true) }; NeigeApp() }
}
