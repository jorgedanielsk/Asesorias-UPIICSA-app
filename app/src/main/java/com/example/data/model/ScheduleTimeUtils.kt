package com.example.data.model

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val MIN_CANCEL_LEAD_TIME_MILLIS = 2L * 60L * 60L * 1000L // 2 horas de anticipación prudencial

sealed interface CancellationEligibility {
    data class Allowed(val remainingMinutes: Long) : CancellationEligibility
    data class TooClose(val remainingMinutes: Long, val reason: String) : CancellationEligibility
}

object ScheduleTimeUtils {

    fun parseStartHourMinute(timeSlot: String): Pair<Int, Int> {
        val startPart = timeSlot.substringBefore("-").trim()
        val parts = startPart.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: 9
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return hour to minute
    }

    fun dayOfWeekToCalendar(dayOfWeek: String): Int = when (dayOfWeek) {
        "LUN" -> Calendar.MONDAY
        "MAR" -> Calendar.TUESDAY
        "MIE" -> Calendar.WEDNESDAY
        "JUE" -> Calendar.THURSDAY
        "VIE" -> Calendar.FRIDAY
        else -> Calendar.MONDAY
    }

    fun computeNextSlotStartMillis(
        dayOfWeek: String,
        timeSlot: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val (hour, minute) = parseStartHourMinute(timeSlot)
        val targetDay = dayOfWeekToCalendar(normalizeDayCode(dayOfWeek))
        val currentCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentDay = currentCal.get(Calendar.DAY_OF_WEEK)
        val daysAhead = (targetDay - currentDay + 7) % 7
        val candidate = (currentCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, daysAhead)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= nowMillis) {
            candidate.add(Calendar.DAY_OF_YEAR, 7)
        }
        return candidate.timeInMillis
    }

    fun computeNextSlotDateIso(
        dayOfWeek: String,
        timeSlot: String,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val millis = computeNextSlotStartMillis(dayOfWeek, timeSlot, nowMillis)
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return formatter.format(Date(millis))
    }

    fun computeUpcomingDateOptions(
        dayOfWeek: String,
        timeSlot: String,
        count: Int = 2,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<String, String>> {
        val firstMillis = computeNextSlotStartMillis(dayOfWeek, timeSlot, nowMillis)
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val labelFormatter = SimpleDateFormat("EEE d MMM", Locale.forLanguageTag("es-MX"))
        val cal = Calendar.getInstance().apply { timeInMillis = firstMillis }
        return (0 until count.coerceAtLeast(1)).map { idx ->
            if (idx > 0) cal.add(Calendar.DAY_OF_YEAR, 7)
            val date = cal.time
            isoFormatter.format(date) to labelFormatter.format(date)
        }
    }

    fun isIsoDateMatchingDayOfWeek(dateIso: String, dayOfWeek: String): Boolean {
        val clean = dateIso.trim()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean)) return false
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            val parsed = sdf.parse(clean) ?: return false
            val cal = Calendar.getInstance().apply { time = parsed }
            cal.get(Calendar.DAY_OF_WEEK) == dayOfWeekToCalendar(normalizeDayCode(dayOfWeek))
        } catch (_: Exception) {
            false
        }
    }

    fun computeSlotStartMillisForDate(dateIso: String, timeSlot: String): Long? {
        val clean = dateIso.trim()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean)) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            val parsed = sdf.parse(clean) ?: return null
            val (hour, minute) = parseStartHourMinute(timeSlot)
            Calendar.getInstance().apply {
                time = parsed
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    fun formatIsoDateFriendly(dateIso: String): String {
        val clean = dateIso.trim()
        return try {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clean) ?: return clean
            SimpleDateFormat("EEEE d 'de' MMMM yyyy", Locale.forLanguageTag("es-MX"))
                .format(parsed)
                .replaceFirstChar { it.uppercase() }
        } catch (_: Exception) {
            clean
        }
    }

    fun evaluateCancellationEligibility(
        advisory: AdvisoryRequest,
        nowMillis: Long = System.currentTimeMillis()
    ): CancellationEligibility {
        val targetMillis = if (advisory.scheduledStartMillis > 0L) {
            advisory.scheduledStartMillis
        } else {
            computeNextSlotStartMillis(advisory.dayOfWeek, advisory.timeSlot, nowMillis)
        }
        val remainingMillis = targetMillis - nowMillis
        val remainingMinutes = remainingMillis / 60_000L

        return if (remainingMillis >= MIN_CANCEL_LEAD_TIME_MILLIS) {
            CancellationEligibility.Allowed(remainingMinutes = remainingMinutes)
        } else {
            val detail = if (remainingMinutes <= 0L) {
                "La asesoría ya inició o está por comenzar."
            } else {
                "Faltan menos de 2 horas (${remainingMinutes} min) para el inicio."
            }
            CancellationEligibility.TooClose(
                remainingMinutes = remainingMinutes.coerceAtLeast(0L),
                reason = "No es posible cancelar: se requiere al menos 2 horas de anticipación antes de la asesoría (${advisory.dayLabel} ${advisory.timeSlot}). $detail"
            )
        }
    }

    fun formatScheduledDateLabel(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val formatter = SimpleDateFormat("EEE d MMM", Locale.forLanguageTag("es-MX"))
        return formatter.format(Date(epochMillis))
    }

    fun parseTimeToMinutes(raw: String): Int? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        val parts = clean.split(":")
        if (parts.size !in 2..3) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        val second = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        return hour * 60 + minute
    }

    fun formatMinutesToShort(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 23 * 60 + 59)
        return "%02d:%02d".format(Locale.US, clamped / 60, clamped % 60)
    }

    fun formatMinutesToSql(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 23 * 60 + 59)
        return "%02d:%02d:00".format(Locale.US, clamped / 60, clamped % 60)
    }

    fun formatDurationLabel(startMinutes: Int, endMinutes: Int): String {
        val diff = endMinutes - startMinutes
        if (diff <= 0) return ""
        val hours = diff / 60
        val mins = diff % 60
        return when {
            hours > 0 && mins > 0 -> "$hours h $mins min"
            hours == 1 -> "1 hora"
            hours > 1 -> "$hours horas"
            else -> "$mins min"
        }
    }

    fun extractSlotStartEndMinutes(slot: ScheduleSlot): Pair<Int, Int>? {
        val startFromRaw = parseTimeToMinutes(slot.startTimeRaw)
        val endFromRaw = parseTimeToMinutes(slot.endTimeRaw)
        if (startFromRaw != null && endFromRaw != null && endFromRaw > startFromRaw) {
            return startFromRaw to endFromRaw
        }
        val parts = slot.timeSlot.split("-")
        if (parts.size >= 2) {
            val start = parseTimeToMinutes(parts[0])
            val end = parseTimeToMinutes(parts[1])
            if (start != null && end != null && end > start) {
                return start to end
            }
        }
        return null
    }

    fun normalizeDayCode(raw: String): String {
        val clean = Normalizer.normalize(raw.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return when {
            clean == "lun" || clean.startsWith("lunes") -> "LUN"
            clean == "mar" || clean.startsWith("martes") -> "MAR"
            clean == "mie" || clean.startsWith("miercoles") -> "MIE"
            clean == "jue" || clean.startsWith("jueves") -> "JUE"
            clean == "vie" || clean.startsWith("viernes") -> "VIE"
            clean == "sab" || clean.startsWith("sabado") -> "SAB"
            clean == "dom" || clean.startsWith("domingo") -> "DOM"
            else -> clean.uppercase()
        }
    }

    fun findOverlappingSlot(
        dayOfWeek: String,
        startMinutes: Int,
        endMinutes: Int,
        existingSlots: List<ScheduleSlot>,
        excludeSlotId: String? = null,
        excludeBlockId: Int? = null
    ): ScheduleSlot? {
        val targetDay = normalizeDayCode(dayOfWeek)
        val sameDaySlots = existingSlots.filter { candidate ->
            val isSameSlot = (!excludeSlotId.isNullOrBlank() && candidate.id == excludeSlotId) ||
                (excludeBlockId != null && excludeBlockId > 0 && candidate.blockId == excludeBlockId)
            if (isSameSlot) return@filter false
            val candidateDay = normalizeDayCode(candidate.dayOfWeek.ifBlank { candidate.dayLabel })
            candidateDay == targetDay
        }

        return sameDaySlots.firstOrNull { candidate ->
            val range = extractSlotStartEndMinutes(candidate) ?: return@firstOrNull false
            val (candStart, candEnd) = range
            // Intervals [startMinutes, endMinutes) and [candStart, candEnd) overlap iff start < candEnd && candStart < end
            startMinutes < candEnd && candStart < endMinutes
        }
    }
}
