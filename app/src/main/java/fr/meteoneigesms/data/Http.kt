package fr.meteoneigesms.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpException(val code: Int, val body: String) : IOException("HTTP $code ${body.take(200)}")

/** Client HTTP minimal (HttpURLConnection, sans dépendance). */
object Http {
    var userAgent = "MeteoNeigeSMS/1.0 (Android)"

    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20000): ByteArray =
        request("GET", url, headers, null, timeoutMs)

    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 60000): String =
        String(request("POST", url, headers + ("Content-Type" to "application/json"), json.toByteArray(), timeoutMs), Charsets.UTF_8)

    fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMs: Int): ByteArray {
        var current = url
        repeat(5) {
            val c = URL(current).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = timeoutMs
                c.readTimeout = timeoutMs
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", userAgent)
                c.setRequestProperty("Accept-Encoding", "identity")
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body) } }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw HttpException(code, "redirection sans Location")
                    current = URL(URL(current), loc).toString()
                    return@repeat
                }
                val stream = if (code >= 400) c.errorStream else c.inputStream
                val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
                if (code >= 400) throw HttpException(code, String(bytes, Charsets.UTF_8))
                return bytes
            } finally { c.disconnect() }
        }
        throw IOException("trop de redirections")
    }
}
