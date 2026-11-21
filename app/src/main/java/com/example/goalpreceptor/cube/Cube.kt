package com.example.goalpreceptor.cube

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

enum class ReminderType { Notification, Alarm, ContactCall }

enum class CubeType { Goal, Subgoal, Evaluation, Execution, Task }

sealed interface CubeContent {
    data class Text(val text: String, val format: String = "text/plain") : CubeContent

    data class Image(
        val uri: String,
        val description: String? = null,
        val strokes: List<ImageStroke> = emptyList(),
    ) : CubeContent
    data class Attachment(val uri: String, val name: String, val mimeType: String) : CubeContent
    data class Link(val url: String) : CubeContent
    data class Table(val rows: List<List<String>>) : CubeContent

    /** An application-defined type and its serialized payload. */
    data class Custom(val type: String, val payload: String) : CubeContent
}

data class ImagePoint(val x: Float, val y: Float)
data class ImageStroke(val points: List<ImagePoint>, val argb: Int? = null)

data class CubeContentRef(val key: String)

sealed interface CubeDeadline {
    data class Date(val value: LocalDate) : CubeDeadline
    data class Time(val value: LocalTime) : CubeDeadline
    data class DateTime(val value: ZonedDateTime) : CubeDeadline
}

/** Date-only deadlines run through the end of that day. Time-only deadlines compare clock times. */
internal fun CubeDeadline.isAfter(other: CubeDeadline): Boolean = when (this) {
    is CubeDeadline.Date -> when (other) {
        is CubeDeadline.Date -> value.isAfter(other.value)
        is CubeDeadline.DateTime -> value.atTime(LocalTime.MAX).atZone(other.value.zone).isAfter(other.value)
        is CubeDeadline.Time -> LocalTime.MAX.isAfter(other.value)
    }
    is CubeDeadline.Time -> when (other) {
        is CubeDeadline.Date -> false
        is CubeDeadline.DateTime -> value.isAfter(other.value.toLocalTime())
        is CubeDeadline.Time -> value.isAfter(other.value)
    }
    is CubeDeadline.DateTime -> when (other) {
        is CubeDeadline.Date -> value.toLocalDate().isAfter(other.value)
        is CubeDeadline.DateTime -> value.isAfter(other.value)
        is CubeDeadline.Time -> value.toLocalTime().isAfter(other.value)
    }
}

data class CubeDetails(
    val label: String = "",
    val title: String,
    val type: CubeType,
    val contentRef: CubeContentRef? = null,
    val deadline: CubeDeadline? = null,
    val reminder: Instant? = null,
    val done: Boolean = false,
    val archived: Boolean = false,
    val scheduledDate: LocalDate? = null,
    val hiddenFromTasks: Boolean = false,
    val reminderType: ReminderType = ReminderType.Notification,
    val reminderContact: String? = null,
    val timeOnlyDeadlineDay: LocalDate? = null,
) {
    init {
        require(title.isNotBlank()) { "A cube title is required" }
    }
}

@ConsistentCopyVisibility
data class Cube internal constructor(
    val id: String,
    val details: CubeDetails,
    val parentId: String? = null,
    val childIds: List<String>? = null,
)
