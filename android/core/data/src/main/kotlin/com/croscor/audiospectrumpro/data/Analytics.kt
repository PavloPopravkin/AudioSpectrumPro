package com.croscor.audiospectrumpro.data

import android.content.Context
import android.os.Build
import android.view.WindowManager
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** Anonymous statistics: which screens and functions are used. Never sound, a name, a place or a number of the device. */
interface Analytics {
    /** Whether anything can leave the phone. Without it the settings have nothing to ask about. */
    val isOn: Boolean

    /** A screen came up: "/spectrum". Later events belong to it. */
    fun screen(path: String)

    fun event(name: String, data: Map<String, String> = emptyMap())
}

/** Debug builds, demos and tests must not count as people. */
object SilentAnalytics : Analytics {
    override val isOn = false
    override fun screen(path: String) = Unit
    override fun event(name: String, data: Map<String, String>) = Unit
}

/**
 * Sends to an Umami server, on its own thread, and forgets what does not arrive.
 * [endpoint] and [website] come from the build and are not in the source.
 */
class UmamiAnalytics(
    private val endpoint: String,
    private val website: String,
    private val settings: Settings,
    version: String,
    screen: String,
    private val language: () -> String = { Locale.getDefault().toLanguageTag() },
) : Analytics {
    override val isOn = endpoint.isNotEmpty() && website.isNotEmpty()

    // Umami drops what does not look like a phone without a word.
    private val agent = "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}) AudioSpectrumPro/$version Mobile"
    private val size = screen
    private var path = "/"
    /** Given back by the server, so that it need not work out the visit again. Only the sending thread uses it. */
    private var visit: String? = null

    /** The thread goes when there is nothing to send. Without a network at most 50 events wait. */
    private val sender = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue(50),
        { Thread(it, "statistics").apply { isDaemon = true } }, ThreadPoolExecutor.DiscardPolicy()).apply { allowCoreThreadTimeOut(true) }

    override fun screen(path: String) {
        this.path = path
        send(path, null, emptyMap())
    }

    override fun event(name: String, data: Map<String, String>) = send(path, name, data)

    private fun send(path: String, name: String?, data: Map<String, String>) {
        if (settings.isOptedOut.value || !isOn) return
        val body = body(path, name, data)
        // Asked again when its turn comes: what waited must not leave after a "no".
        sender.execute { if (!settings.isOptedOut.value) runCatching { post(body) } }
    }

    internal fun body(path: String, name: String?, data: Map<String, String>): String {
        val payload = JSONObject()
            .put("website", website)
            .put("hostname", "audiospectrum.android")
            .put("screen", size)
            .put("language", language())
            .put("url", path)
        if (name != null) payload.put("name", name)
        if (data.isNotEmpty()) payload.put("data", JSONObject(data))
        return JSONObject().put("type", "event").put("payload", payload).toString()
    }

    private fun post(body: String) {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", agent)
            visit?.let { connection.setRequestProperty("x-umami-cache", it) }
            connection.outputStream.use { it.write(body.toByteArray()) }
            val answer = connection.inputStream.bufferedReader().use { it.readText() }
            visit = JSONObject(answer).optString("cache").ifEmpty { visit }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** "1080x2400", the whole screen held upright. */
        fun screenSize(context: Context): String {
            val manager = context.getSystemService(WindowManager::class.java)
            val (width, height) = if (Build.VERSION.SDK_INT >= 30) {
                manager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            } else {
                context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
            }
            return "${minOf(width, height)}x${maxOf(width, height)}"
        }
    }
}
