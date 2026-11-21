package com.example.goalpreceptor

import android.content.Context
import android.net.Uri
import com.example.goalpreceptor.cube.CubeClipboard
import com.example.goalpreceptor.cube.CubeContent
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Snapshot the bytes so edits to a source file cannot affect the copied branch. */
internal suspend fun copyClipboardMedia(context: Context, clipboard: CubeClipboard): CubeClipboard =
    withContext(Dispatchers.IO) {
        val files = mutableListOf<File>()
        val copies = mutableMapOf<String, String>()
        var finished = false
        try {
            val entries = clipboard.entries.map { entry ->
                entry.copy(content = entry.content.map media@ { block ->
                    val sourceUri = when (block) {
                        is CubeContent.Image -> block.uri
                        is CubeContent.Attachment -> block.uri
                        else -> return@media block
                    }
                    val uri = copies.getOrPut(sourceUri) {
                        val source = Uri.parse(sourceUri)
                        val target = newAttachmentFile(context, ".bin")
                        files.add(target)
                        val input = if (source.scheme == "file") {
                            val path = source.path ?: throw IOException("Missing attachment path")
                            File(path).inputStream()
                        } else context.contentResolver.openInputStream(source)
                            ?: throw IOException("Could not open the cube attachment")
                        input.use { stream -> target.outputStream().use { stream.copyTo(it) } }
                        Uri.fromFile(target).toString()
                    }
                    when (block) {
                        is CubeContent.Image -> block.copy(uri = uri)
                        is CubeContent.Attachment -> block.copy(uri = uri)
                        else -> block
                    }
                })
            }
            finished = true
            CubeClipboard(entries)
        } catch (failure: SecurityException) {
            throw IOException("Could not access the cube attachment", failure)
        } finally {
            if (!finished) files.forEach { it.delete() }
        }
    }
