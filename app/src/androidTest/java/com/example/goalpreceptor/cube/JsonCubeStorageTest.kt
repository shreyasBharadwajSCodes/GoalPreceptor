package com.example.goalpreceptor.cube

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JsonCubeStorageTest {
    @Test
    fun migratesLegacyTasksAndReopensMixedCubeContent() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val file = File(context.cacheDir, "cubes-${UUID.randomUUID()}.json")
            val legacy = """
                [
                  {"id":"parent","title":"Parent","done":true},
                  {"id":"child","title":"Child","parentId":"parent","archived":true}
                ]
            """.trimIndent()
            try {
                val storage = JsonCubeStorage(file) { legacy }
                val engine = PersistentCubeEngine(storage)
                val parent = requireNotNull(engine.findCube("parent"))
                assertEquals(listOf("child"), parent.childIds)
                assertEquals("#1", parent.details.label)
                assertEquals(CubeType.Task, parent.details.type)
                assertTrue(parent.details.done)
                assertTrue(engine.findCube("child")?.details?.archived == true)
                val blocks = listOf(
                    CubeContent.Text("Some notes", "text/markdown"),
                    CubeContent.Image("content://test/image", "Image description"),
                    CubeContent.Table(listOf(listOf("Name", "Status"), listOf("A", "Done"))),
                    CubeContent.Custom("application/json", """{"count":5}"""),
                )
                val deadlines = listOf(
                    CubeDeadline.Date(LocalDate.parse("2027-01-08")),
                    CubeDeadline.Time(LocalTime.parse("18:00")),
                    CubeDeadline.DateTime(ZonedDateTime.parse("2027-01-08T18:00+05:30[Asia/Kolkata]")),
                )
                deadlines.forEachIndexed { index, deadline ->
                    val cube = engine.createCube(
                        CubeDetails(
                            label = "#${134 + index}",
                            title = "Goal $index",
                            type = CubeType.Goal,
                            deadline = deadline,
                            scheduledDate = LocalDate.parse("2027-01-08"),
                            reminder = Instant.parse("2027-01-08T10:00:00Z"),
                        ),
                        parent.id,
                    )
                    engine.saveContent(cube.id, blocks)
                }
                engine.deleteBranch("child")

                val reopened = PersistentCubeEngine(JsonCubeStorage(file) { error("Migration repeated") })
                assertEquals(engine.cubes.value, reopened.cubes.value)
                assertNull(reopened.findCube("child"))
            } finally {
                file.delete()
            }
        }
    }
}
