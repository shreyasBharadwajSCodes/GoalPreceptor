package com.example.goalpreceptor

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.example.goalpreceptor.cube.CubeContent
import java.io.File
import java.io.IOException

internal fun newAttachmentFile(context: Context, suffix: String): File {
    val directory = File(context.filesDir, "cube-attachments")
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not prepare attachment storage")
    return File.createTempFile("cube-", suffix, directory)
}

internal fun copyAttachment(context: Context, uri: Uri, suffix: String): File {
    val file = newAttachmentFile(context, suffix)
    try {
        val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Attachment could not be opened")
        source.use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    } catch (failure: Exception) {
        file.delete()
        throw failure
    }
}

@Composable
internal fun CubeAttachment(block: CubeContent.Attachment) {
    if (block.mimeType.startsWith("audio/")) {
        VoiceNote(block)
        return
    }
    val context = LocalContext.current
    var failed by remember(block) { mutableStateOf(false) }
    TextButton(onClick = {
        failed = !openDocumentLink {
            val stored = Uri.parse(block.uri)
            val uri = if (stored.scheme == "file") {
                FileProvider.getUriForFile(context, "${context.packageName}.attachments", File(requireNotNull(stored.path)))
            } else stored
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, block.mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }) { Text(block.name) }
    if (failed) Text(stringResource(R.string.cube_attachment_failed))
}

internal fun isWebLink(value: String): Boolean {
    val uri = Uri.parse(value)
    return (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) && !uri.host.isNullOrBlank()
}

@Composable
internal fun CubeLink(block: CubeContent.Link) {
    val context = LocalContext.current
    var failed by remember(block) { mutableStateOf(false) }
    TextButton(onClick = {
        failed = !isWebLink(block.url) || !openDocumentLink {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(block.url)))
        }
    }) { Text(block.url) }
    if (failed) Text(stringResource(R.string.cube_attachment_failed))
}

private inline fun openDocumentLink(open: () -> Unit): Boolean = try {
    open()
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
} catch (_: SecurityException) {
    false
}

@Composable
private fun VoiceNote(block: CubeContent.Attachment) {
    val context = LocalContext.current
    var player by remember(block) { mutableStateOf<MediaPlayer?>(null) }
    var failed by remember(block) { mutableStateOf(false) }
    fun stop() {
        player?.release()
        player = null
    }
    DisposableEffect(block) { onDispose { stop() } }
    TextButton(onClick = {
        if (player != null) {
            stop()
        } else {
            failed = false
            val media = MediaPlayer()
            player = media
            try {
                media.setDataSource(context, Uri.parse(block.uri))
                media.setOnPreparedListener { if (player === it) it.start() }
                media.setOnCompletionListener { if (player === it) stop() }
                media.setOnErrorListener { device, _, _ ->
                    if (player === device) {
                        failed = true
                        stop()
                    }
                    true
                }
                media.prepareAsync()
            } catch (_: IOException) {
                failed = true
                stop()
            } catch (_: RuntimeException) {
                failed = true
                stop()
            }
        }
    }) { Text(if (player == null) block.name else stringResource(R.string.stop_voice_note)) }
    if (failed) Text(stringResource(R.string.cube_attachment_failed))
}
