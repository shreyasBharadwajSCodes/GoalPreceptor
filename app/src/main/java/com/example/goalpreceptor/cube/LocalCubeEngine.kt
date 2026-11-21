package com.example.goalpreceptor.cube

import android.content.Context
import com.example.goalpreceptor.CubeReminderManager
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.io.IOException
import java.util.UUID
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Opens the process-wide engine for the app's private local data. */
object LocalCubeEngine {
    private val mutex = Mutex()
    private var instance: CubeEngine? = null

    suspend fun open(context: Context): CubeEngine = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            instance ?: PersistentCubeEngine(
                JsonCubeStorage(File(app.filesDir, "cubes.json")) {
                    app.getSharedPreferences("tasks", Context.MODE_PRIVATE).getString("items", null)
                },
            ).also { engine ->
                instance = engine
                CubeReminderManager.observe(app, engine)
                com.example.goalpreceptor.FocusClockWidget.observe(app, engine)
            }
        }
    }
}

internal class JsonCubeStorage(
    private val file: File,
    private val readLegacyTasks: () -> String?,
) : CubeStorage {
    private val db by lazy {
        SQLiteDatabase.openOrCreateDatabase(File(file.absoluteFile.parentFile, "cube-content.db"), null).apply {
            execSQL("CREATE TABLE IF NOT EXISTS cube_content (id TEXT PRIMARY KEY, blocks TEXT NOT NULL)")
        }
    }

    override fun readContent(ref: CubeContentRef): List<CubeContent> = try {
        // Keep individual values below the Android cursor window limit for long documents.
        val encoded = buildString {
            var start = 1
            val chunkSize = 64 * 1024
            while (true) {
                val (chunk, totalLength) = db.rawQuery(
                    "SELECT substr(blocks, ?, ?), length(blocks) FROM cube_content WHERE id = ?",
                    arrayOf(start.toString(), chunkSize.toString(), ref.key),
                ).use { cursor ->
                    if (!cursor.moveToFirst()) throw IOException("Cube content is missing")
                    cursor.getString(0) to cursor.getInt(1)
                }
                append(chunk)
                if (totalLength - start < chunkSize) break
                start += chunkSize
            }
        }
        val blocks = JSONArray(encoded)
        List(blocks.length()) { decodeContent(blocks.getJSONObject(it)) }
    } catch (failure: android.database.sqlite.SQLiteException) {
        throw IOException("Could not read cube content", failure)
    } catch (failure: org.json.JSONException) {
        throw IOException("Invalid cube content", failure)
    }

    override fun writeContent(content: List<CubeContent>): CubeContentRef =
        insertContent(JSONArray(content.map(::encodeContent)))

    private fun insertContent(blocks: JSONArray): CubeContentRef = try {
        val ref = CubeContentRef(UUID.randomUUID().toString())
        db.insertOrThrow("cube_content", null, ContentValues().apply {
            put("id", ref.key)
            put("blocks", blocks.toString())
        })
        ref
    } catch (failure: android.database.sqlite.SQLiteException) {
        throw IOException("Could not write cube content", failure)
    }

    override fun load(): List<Cube> {
        if (file.exists()) {
            val document = JSONObject(file.readText())
            val version = document.getInt("version")
            require(version in 1..2) { "Unsupported cube storage version" }
            val items = document.getJSONArray("cubes")
            val cubes = List(items.length()) { index ->
                val item = items.getJSONObject(index)
                val ref = if (version == 1) {
                    item.optJSONArray("content")?.takeIf { it.length() > 0 }?.let(::insertContent)
                } else item.optionalString("contentRef")?.let(::CubeContentRef)
                decodeCube(item, ref)
            }
            if (version == 1) save(cubes)
            return cubes
        }

        val legacy = readLegacyTasks()?.let(::JSONArray) ?: return emptyList()
        val migrated = List(legacy.length()) { index ->
            val item = legacy.getJSONObject(index)
            val title = item.getString("title")
            Cube(
                id = item.getString("id"),
                parentId = item.optionalString("parentId"),
                details = CubeDetails(
                    label = "#${index + 1}",
                    title = title,
                    type = CubeType.Task,
                    done = item.optBoolean("done"),
                    archived = item.optBoolean("archived"),
                ),
            )
        }
        val ids = migrated.mapTo(mutableSetOf(), Cube::id)
        val cubes = migrated.map { cube ->
            if (cube.parentId != null && cube.parentId !in ids) cube.copy(parentId = null) else cube
        }
        save(cubes)
        return cubes
    }

    override fun save(cubes: List<Cube>) {
        val items = JSONArray()
        cubes.forEach { items.put(encodeCube(it)) }
        val document = JSONObject().put("version", 2).put("cubes", items).toString()
        val pending = File.createTempFile("cubes-", ".tmp", file.absoluteFile.parentFile)
        try {
            pending.outputStream().use {
                it.write(document.toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }
}

private fun encodeCube(cube: Cube): JSONObject {
    val details = cube.details
    return JSONObject()
        .put("id", cube.id)
        .put("parentId", cube.parentId)
        .put("label", details.label)
        .put("title", details.title)
        .put("type", details.type.name)
        .put("contentRef", details.contentRef?.key)
        .put("deadline", details.deadline?.let(::encodeDeadline))
        .put("timeOnlyDeadlineDay", details.timeOnlyDeadlineDay?.toString())
        .put("reminder", details.reminder?.toString())
        .put("reminderType", details.reminderType.name)
        .put("reminderContact", details.reminderContact)
        .put("done", details.done)
        .put("archived", details.archived)
        .put("scheduledDate", details.scheduledDate?.toString())
        .put("hiddenFromTasks", details.hiddenFromTasks)
}

private fun decodeCube(item: JSONObject, ref: CubeContentRef?): Cube {
    return Cube(
        id = item.getString("id"),
        parentId = item.optionalString("parentId"),
        details = CubeDetails(
            label = item.getString("label"),
            title = item.getString("title"),
            type = CubeType.valueOf(item.getString("type")),
            contentRef = ref,
            deadline = item.optJSONObject("deadline")?.let(::decodeDeadline),
            timeOnlyDeadlineDay = item.optionalString("timeOnlyDeadlineDay")?.let(LocalDate::parse),
            reminder = item.optionalString("reminder")?.let(Instant::parse),
            reminderType = item.optionalString("reminderType")?.let(ReminderType::valueOf) ?: ReminderType.Notification,
            reminderContact = item.optionalString("reminderContact"),
            done = item.optBoolean("done"),
            archived = item.optBoolean("archived"),
            scheduledDate = item.optionalString("scheduledDate")?.let(LocalDate::parse),
            hiddenFromTasks = item.optBoolean("hiddenFromTasks"),
        ),
    )
}

private fun encodeContent(content: CubeContent): JSONObject = JSONObject().apply {
    when (content) {
        is CubeContent.Text -> put("kind", "text").put("text", content.text).put("format", content.format)
        is CubeContent.Image -> put("kind", "image").put("uri", content.uri)
            .put("description", content.description)
            .put("strokes", JSONArray(content.strokes.map { stroke ->
                JSONObject().put("argb", stroke.argb).put(
                    "points", JSONArray(stroke.points.map { point -> JSONArray(listOf(point.x, point.y)) }),
                )
            }))
        is CubeContent.Attachment -> put("kind", "attachment").put("uri", content.uri)
            .put("name", content.name).put("mimeType", content.mimeType)
        is CubeContent.Link -> put("kind", "link").put("url", content.url)
        is CubeContent.Table -> put("kind", "table").put("rows", JSONArray(content.rows.map { JSONArray(it) }))
        is CubeContent.Custom -> put("kind", "custom").put("type", content.type).put("payload", content.payload)
    }
}

private fun decodeContent(item: JSONObject): CubeContent = when (val kind = item.getString("kind")) {
    "attachment" -> CubeContent.Attachment(item.getString("uri"), item.getString("name"), item.getString("mimeType"))
    "link" -> CubeContent.Link(item.getString("url"))
    "text" -> CubeContent.Text(item.getString("text"), item.getString("format"))
    "image" -> {
        val strokes = item.optJSONArray("strokes")
        CubeContent.Image(item.getString("uri"), item.optionalString("description"), List(strokes?.length() ?: 0) { i ->
            val stored = requireNotNull(strokes)
            val colored = stored.optJSONObject(i)
            val points = colored?.getJSONArray("points") ?: stored.getJSONArray(i)
            ImageStroke(List(points.length()) { j ->
                val point = points.getJSONArray(j)
                ImagePoint(point.getDouble(0).toFloat(), point.getDouble(1).toFloat())
            }, colored?.takeUnless { it.isNull("argb") }?.getInt("argb"))
        })
    }
    "table" -> {
        val rows = item.getJSONArray("rows")
        CubeContent.Table(List(rows.length()) { index ->
            val row = rows.getJSONArray(index)
            List(row.length()) { column -> row.getString(column) }
        })
    }
    "custom" -> CubeContent.Custom(item.getString("type"), item.getString("payload"))
    else -> error("Unknown content kind: $kind")
}

private fun encodeDeadline(deadline: CubeDeadline): JSONObject = JSONObject().apply {
    when (deadline) {
        is CubeDeadline.Date -> put("kind", "date").put("value", deadline.value.toString())
        is CubeDeadline.Time -> put("kind", "time").put("value", deadline.value.toString())
        is CubeDeadline.DateTime -> put("kind", "dateTime").put("value", deadline.value.toString())
    }
}

private fun decodeDeadline(item: JSONObject): CubeDeadline {
    val value = item.getString("value")
    return when (val kind = item.getString("kind")) {
        "date" -> CubeDeadline.Date(LocalDate.parse(value))
        "time" -> CubeDeadline.Time(LocalTime.parse(value))
        "dateTime" -> CubeDeadline.DateTime(ZonedDateTime.parse(value))
        else -> error("Unknown deadline kind: $kind")
    }
}

private fun JSONObject.optionalString(key: String): String? = if (isNull(key)) null else getString(key)
