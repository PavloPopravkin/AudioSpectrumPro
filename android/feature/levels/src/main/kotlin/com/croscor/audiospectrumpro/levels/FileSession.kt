package com.croscor.audiospectrumpro.levels

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.croscor.audiospectrumpro.data.Analytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loudness of a chosen file. */
internal class FileSession(private val analytics: Analytics, private val goodMoment: () -> Unit) {
    sealed interface State {
        data object Empty : State
        data class Measuring(val name: String, val progress: Double) : State
        data class Done(val file: FileLoudness) : State
        data class Failed(val problem: FileProblem) : State
    }

    var state by mutableStateOf<State>(State.Empty)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null

    fun open(context: Context, uri: Uri) {
        val app = context.applicationContext
        work?.cancel()
        state = State.Measuring("", 0.0)
        work = scope.launch {
            val name = withContext(Dispatchers.IO) { nameOf(app, uri) }
            state = State.Measuring(name, 0.0)
            try {
                val file = FileLoudness.measure(app, uri, name) { share ->
                    // Stops with the work, so that no late report brings a finished or a cancelled state back.
                    launch { (state as? State.Measuring)?.let { if (share > it.progress) state = it.copy(progress = share) } }
                }
                state = State.Done(file)
                analytics.event("levels_file", mapOf("result" to "done"))
                goodMoment()
            } catch (error: FileLoudnessException) {
                state = State.Failed(error.problem)
                analytics.event("levels_file", mapOf("result" to "failed"))
            }
        }
    }

    fun cancel() {
        work?.cancel()
        state = State.Empty
    }

    private fun nameOf(context: Context, uri: Uri): String {
        val shown = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        return shown ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')
    }
}
