package com.example.goalpreceptor

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.goalpreceptor.cube.CubeContent
import java.io.File
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class DraftBlock(val id: Int, val content: CubeContent)

private data class DocumentCursor(val id: Int, val selection: TextRange)
private data class VoiceRecording(val recorder: MediaRecorder, val file: File)
private data class DocumentImport(val uri: Uri, val mime: String)

@Composable
internal fun CubeContentEditor(
    initial: List<CubeContent>,
    onDismiss: () -> Unit,
    onSave: suspend (List<CubeContent>) -> Unit,
) {
    val emptyText = CubeContent.Text("", "text/markdown")
    val initialBlocks = remember {
        if (initial.lastOrNull() is CubeContent.Text) initial else initial + emptyText
    }
    var draft by remember { mutableStateOf(initialBlocks.mapIndexed(::DraftBlock)) }
    var nextId by remember { mutableStateOf(initialBlocks.size) }
    var cursor by remember { mutableStateOf<DocumentCursor?>(null) }
    var saving by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var preview by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var linkDraft by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf<VoiceRecording?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draftFiles = remember { mutableMapOf<String, File>() }
    DisposableEffect(Unit) {
        onDispose { if (!saving) draftFiles.values.forEach { it.delete() } }
    }

    fun replace(id: Int, content: CubeContent) {
        draft = draft.map { if (it.id == id) it.copy(content = content) else it }
    }

    fun insert(blocks: List<CubeContent>, at: DocumentCursor? = cursor) {
        if (blocks.isEmpty()) return
        val index = draft.indexOfFirst { it.id == at?.id && it.content is CubeContent.Text }
        val existing = draft.getOrNull(index)?.content as? CubeContent.Text
        val incoming = blocks.map { DraftBlock(nextId++, it) }
        if (existing == null || at == null) {
            draft = draft + incoming + DraftBlock(nextId++, emptyText)
        } else {
            val start = at.selection.min.coerceIn(0, existing.text.length)
            val end = at.selection.max.coerceIn(start, existing.text.length)
            val prefix = existing.text.substring(0, start)
            val suffix = existing.text.substring(end)
            if (blocks.size == 1 && blocks.first() is CubeContent.Text) {
                val text = (blocks.first() as CubeContent.Text).text
                val replacement = DraftBlock(nextId++, existing.copy(text = prefix + text + suffix))
                draft = draft.take(index) + replacement + draft.drop(index + 1)
                cursor = DocumentCursor(replacement.id, TextRange(start + text.length))
                return
            }
            val before = if (prefix.isEmpty()) emptyList() else listOf(DraftBlock(nextId++, existing.copy(text = prefix)))
            val after = DraftBlock(nextId++, existing.copy(text = suffix))
            draft = draft.take(index) + before + incoming + after + draft.drop(index + 1)
            cursor = DocumentCursor(after.id, TextRange(0))
        }
    }

    fun importContent(imports: List<DocumentImport>) {
        if (imports.isEmpty() || importing) return
        val at = cursor
        importing = true
        error = null
        scope.launch {
            try {
                val blocks = withContext(Dispatchers.IO) {
                    val created = mutableListOf<File>()
                    try {
                        imports.map { (uri, mime) ->
                            val isImage = mime.startsWith("image/")
                            val name = if (isImage) null else context.contentResolver.query(
                                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
                            )?.use { if (it.moveToFirst()) it.getString(0) else null }
                            val file = copyAttachment(context, uri, if (isImage) ".img" else ".pdf")
                            created.add(file)
                            val localUri = Uri.fromFile(file).toString()
                            val block = if (isImage) CubeContent.Image(localUri)
                            else CubeContent.Attachment(localUri, name ?: context.getString(R.string.pdf_attachment), mime)
                            file to block
                        }
                    } catch (failure: Exception) {
                        created.forEach { it.delete() }
                        throw failure
                    }
                }
                blocks.forEach { (file, _) -> draftFiles[Uri.fromFile(file).toString()] = file }
                insert(blocks.map { it.second }, at)
            } catch (_: IOException) {
                error = R.string.cube_attachment_failed
            } catch (_: SecurityException) {
                error = R.string.cube_attachment_failed
            } catch (_: IllegalArgumentException) {
                error = R.string.cube_attachment_failed
            } finally {
                importing = false
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importContent(listOf(DocumentImport(uri, "image/*")))
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importContent(listOf(DocumentImport(uri, "application/pdf")))
    }

    fun startRecording() {
        var file: File? = null
        var recorder: MediaRecorder? = null
        try {
            val target = newAttachmentFile(context, ".m4a")
            file = target
            val device = MediaRecorder(context)
            recorder = device
            device.setAudioSource(MediaRecorder.AudioSource.MIC)
            device.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            device.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            device.setOutputFile(target.absolutePath)
            device.prepare()
            device.start()
            recording = VoiceRecording(device, target)
            error = null
        } catch (_: IOException) {
            error = R.string.voice_recording_failed
        } catch (_: RuntimeException) {
            error = R.string.voice_recording_failed
        } finally {
            if (recording == null) {
                recorder?.release()
                file?.delete()
            }
        }
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else error = R.string.voice_recording_failed
    }
    val currentRecording = recording
    if (currentRecording != null) {
        DisposableEffect(currentRecording) {
            onDispose {
                if (recording === currentRecording) {
                    currentRecording.recorder.release()
                    currentRecording.file.delete()
                }
            }
        }
    }
    val enabled = !saving && !importing && recording == null

    Dialog(
        onDismissRequest = { if (enabled) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.edit_cube_content),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    TextButton(enabled = enabled, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(enabled = enabled, onClick = {
                        saving = true
                        error = null
                        val blocks = draft.map(DraftBlock::content).filterNot { it is CubeContent.Text && it.text.isEmpty() }
                        scope.launch {
                            try {
                                onSave(blocks)
                                blocks.forEach { block ->
                                    when (block) {
                                        is CubeContent.Image -> draftFiles.remove(block.uri)
                                        is CubeContent.Attachment -> draftFiles.remove(block.uri)
                                        else -> Unit
                                    }
                                }
                                saving = false
                                onDismiss()
                            } catch (_: IOException) {
                                error = R.string.cubes_save_failed
                            } catch (_: IllegalArgumentException) {
                                error = R.string.cubes_save_failed
                            } finally {
                                saving = false
                            }
                        }
                    }) { Text(stringResource(R.string.save)) }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        FilledTonalButton(enabled = enabled && !preview, onClick = { menu = true }) {
                            Text(stringResource(R.string.document_insert))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.document_paste)) }, onClick = {
                                menu = false
                                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                                if (clip != null) {
                                    val imports = (0 until clip.itemCount).mapNotNull { index ->
                                        val uri = clip.getItemAt(index).uri ?: return@mapNotNull null
                                        val mime = try { context.contentResolver.getType(uri) } catch (_: SecurityException) { null }
                                        when {
                                            mime?.startsWith("image/") == true -> DocumentImport(uri, mime)
                                            mime == "application/pdf" -> DocumentImport(uri, mime)
                                            clip.description.hasMimeType("image/*") -> DocumentImport(uri, "image/*")
                                            else -> null
                                        }
                                    }
                                    if (imports.isNotEmpty()) importContent(imports)
                                    else {
                                        val text = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }.joinToString("\n")
                                        if (text.isNotEmpty()) insert(listOf(CubeContent.Text(text, "text/markdown")))
                                    }
                                }
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.add_image_block)) }, onClick = {
                                menu = false
                                imagePicker.launch(arrayOf("image/*"))
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.add_pdf_attachment)) }, onClick = {
                                menu = false
                                pdfPicker.launch(arrayOf("application/pdf"))
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.add_document_link)) }, onClick = {
                                menu = false
                                linkDraft = ""
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.record_voice_note)) }, onClick = {
                                menu = false
                                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                                    android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) startRecording() else microphone.launch(Manifest.permission.RECORD_AUDIO)
                            })
                        }
                    }
                    if (currentRecording != null) {
                        TextButton(onClick = {
                            recording = null
                            try {
                                currentRecording.recorder.stop()
                                val uri = Uri.fromFile(currentRecording.file).toString()
                                draftFiles[uri] = currentRecording.file
                                insert(listOf(CubeContent.Attachment(
                                    uri,
                                    context.getString(R.string.voice_note),
                                    "audio/mp4",
                                )))
                            } catch (_: RuntimeException) {
                                currentRecording.file.delete()
                                error = R.string.voice_recording_failed
                            } finally {
                                currentRecording.recorder.release()
                            }
                        }) { Text(stringResource(R.string.finish_voice_note)) }
                    }
                    TextButton(enabled = enabled, onClick = { preview = !preview }) {
                        Text(stringResource(if (preview) R.string.edit_markdown else R.string.preview_cube_content))
                    }
                }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(draft, key = DraftBlock::id) { item ->
                        val block = item.content
                        Column {
                            if (!preview && block !is CubeContent.Text) {
                                IconButton(
                                    enabled = enabled,
                                    modifier = Modifier.align(Alignment.End),
                                    onClick = { draft = draft.filterNot { it.id == item.id } },
                                ) {
                                    Icon(Icons.Default.Delete, stringResource(R.string.remove_content_block))
                                }
                            }
                            when (block) {
                                is CubeContent.Text -> if (preview) {
                                    CubeTextBlock(block)
                                } else {
                                    var value by remember(item.id) {
                                        val selection = cursor?.takeIf { it.id == item.id }?.selection ?: TextRange(block.text.length)
                                        mutableStateOf(TextFieldValue(block.text, selection))
                                    }
                                    val colors = MaterialTheme.colorScheme
                                    BasicTextField(
                                        value,
                                        onValueChange = {
                                            value = it
                                            cursor = DocumentCursor(item.id, it.selection)
                                            replace(item.id, block.copy(text = it.text))
                                        },
                                        modifier = Modifier.fillMaxWidth().onFocusChanged {
                                            if (it.isFocused) cursor = DocumentCursor(item.id, value.selection)
                                        }.padding(vertical = 6.dp),
                                        enabled = enabled,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                                        cursorBrush = SolidColor(colors.primary),
                                        decorationBox = { field ->
                                            Box {
                                                if (value.text.isEmpty()) {
                                                    Text(stringResource(R.string.document_text_placeholder), color = colors.onSurfaceVariant)
                                                }
                                                field()
                                            }
                                        },
                                    )
                                }
                                is CubeContent.Image -> CubeImage(
                                    block,
                                    onStrokeChange = if (preview || !enabled) null else { strokes ->
                                        replace(item.id, block.copy(strokes = strokes))
                                    },
                                )
                                is CubeContent.Attachment -> CubeAttachment(block)
                                is CubeContent.Link -> CubeLink(block)
                                is CubeContent.Table -> CubeTable(block)
                                is CubeContent.Custom -> Text(block.payload)
                            }
                        }
                    }
                }
            }
        }
    }
    linkDraft?.let { url ->
        AlertDialog(
            onDismissRequest = { linkDraft = null },
            title = { Text(stringResource(R.string.add_document_link)) },
            text = {
                OutlinedTextField(url, onValueChange = { linkDraft = it }, singleLine = true, label = { Text("URL") })
            },
            confirmButton = {
                TextButton(enabled = isWebLink(url.trim()), onClick = {
                    insert(listOf(CubeContent.Link(url.trim())))
                    linkDraft = null
                }) { Text(stringResource(R.string.add)) }
            },
            dismissButton = {
                TextButton(onClick = { linkDraft = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

}
