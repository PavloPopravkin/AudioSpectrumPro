package com.croscor.audiospectrumpro.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What goes out beside the picture. */
class ShareExtras(val text: String? = null, val files: List<TextFile> = emptyList()) {
    /** For example "room.csv", "text/csv". */
    class TextFile(val name: String, val type: String, val content: String)
}

/** Hands results over to the other apps of the phone. */
class Sharing {
    /** Saves the picture and the files where only the chosen app may read them, then opens the list of apps. */
    suspend fun send(context: Context, title: String, picture: Bitmap, extras: ShareExtras) {
        val uris = withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
            val image = File(folder, "AudioSpectrumPro.png").apply { outputStream().use { if (!picture.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() } }
            val files = extras.files.map { file -> File(folder, file.name).apply { writeText(file.content) } }
            ArrayList((listOf(image) + files).map { FileProvider.getUriForFile(context, "${context.packageName}.share", it) })
        }
        context.startActivity(Intent.createChooser(intent(title, uris, extras), null))
    }

    fun sendText(context: Context, text: String) =
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    internal fun intent(title: String, uris: ArrayList<Uri>, extras: ShareExtras): Intent {
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        intent.putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TITLE, title)
        extras.text?.let { intent.putExtra(Intent.EXTRA_TEXT, it) }
        // The list of apps shows the picture only when the right to read it travels in the clip.
        intent.clipData = ClipData.newRawUri(title, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/**
 * Shares a picture of a result: a title, the date, the content and the name of the app underneath. The picture is made
 * at the moment of the tap, always in the light palette, so that it reads in a chat and on paper.
 *
 * [title] is the heading of the picture, [screen] the value of the `share` event, [date] the time of the measurement
 * (null = now). [content] has 544 dp of width.
 */
@Composable
fun ShareButton(
    env: AppEnvironment,
    title: String,
    screen: String,
    date: Date? = null,
    extras: () -> ShareExtras = { ShareExtras() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    var isAsked by remember { mutableStateOf(false) }
    val currentExtras by rememberUpdatedState(extras)
    BarButton(R.drawable.ic_share_network, textOf(R.string.app_share), { isAsked = true }, isEnabled = !isAsked)
    if (isAsked) {
        val layer = rememberGraphicsLayer()
        Offscreen(layer) { SharePicture(title, date ?: remember { Date() }, content) }
        LaunchedEffect(Unit) {
            try {
                // The layer is filled when the first frame is drawn.
                withFrameNanos {}
                withFrameNanos {}
                val picture = layer.toImageBitmap().asAndroidBitmap()
                env.share.send(context, title, picture, currentExtras())
                env.analytics.event("share", mapOf("screen" to screen))
            } catch (_: IOException) {
                // The phone is full: there is nothing to hand over.
            } finally {
                isAsked = false
            }
        }
    }
}

/** Lays [content] out and draws it into [layer], but not on the screen. Two pixels per dp, whatever the phone has. */
@Composable
private fun Offscreen(layer: GraphicsLayer, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDensity provides Density(2f, 1f)) {
        Box(
            Modifier.clearAndSetSemantics {}
                .layout { measurable, _ ->
                    val picture = measurable.measure(Constraints())
                    layout(0, 0) { picture.place(0, 0) }
                }
                .drawWithContent { layer.record(size = IntSize(size.width.toInt(), size.height.toInt())) { this@drawWithContent.drawContent() } },
        ) { content() }
    }
}

/** What a shared picture looks like. A test takes it from here. */
@Composable
fun SharePicture(title: String, date: Date, content: @Composable ColumnScope.() -> Unit) = AppTheme(Theme.LIGHT) {
    val palette = LocalPalette.current
    Column(Modifier.width(600.dp).background(palette.background).padding(28.dp), Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AppText(title, style = Type.title2)
            AppText(LocalFmt.current.date(date), style = Type.subheadline, color = palette.secondary)
        }
        content()
        AppText("Audio Spectrum Pro", style = Type.footnote.medium(), color = palette.secondary)
    }
}
