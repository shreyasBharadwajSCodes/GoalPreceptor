package com.example.goalpreceptor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeDeadline
import com.example.goalpreceptor.cube.CubeDetails
import com.example.goalpreceptor.cube.CubeType
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.delay

internal fun CubeDetails.deadlineInstant(zone: ZoneId): Instant? = when (val due = deadline) {
    is CubeDeadline.Date -> due.value.plusDays(1).atStartOfDay(zone).toInstant()
    is CubeDeadline.Time -> (timeOnlyDeadlineDay ?: scheduledDate)?.atTime(due.value)?.atZone(zone)?.toInstant()
    is CubeDeadline.DateTime -> due.value.toInstant()
    null -> null
}

internal fun CubeDetails.deadlineMorning(zone: ZoneId): Instant? {
    if (type != CubeType.Task || done || archived) return null
    val day = when (val due = deadline) {
        is CubeDeadline.Date -> due.value
        is CubeDeadline.Time -> (timeOnlyDeadlineDay ?: scheduledDate)
        is CubeDeadline.DateTime -> due.value.withZoneSameInstant(zone).toLocalDate()
        null -> null
    }
    return day?.atTime(LocalTime.of(6, 0))?.atZone(zone)?.toInstant()
}

@Composable
internal fun overdueTaskIds(cubes: List<Cube>, zone: ZoneId) = produceState(emptySet<String>(), cubes, zone) {
    val deadlines = cubes.mapNotNull { cube ->
        val details = cube.details
        if (details.type == CubeType.Task && !details.done && !details.archived) {
            details.deadlineInstant(zone)?.let { cube.id to it }
        } else null
    }
    while (true) {
        val now = Instant.now()
        value = deadlines.filter { (_, deadline) -> !now.isBefore(deadline) }.mapTo(mutableSetOf()) { it.first }
        val next = deadlines.asSequence().map { it.second }.filter { it.isAfter(now) }.minOrNull()
        val millis = next?.let { java.time.Duration.between(now, it).toMillis().coerceIn(1L, 60_000L) } ?: 60_000L
        delay(millis)
    }
}
