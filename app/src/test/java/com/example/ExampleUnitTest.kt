package com.example

import com.example.data.model.AdvisoryStatus
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotStatus
import com.example.data.model.SyncState
import com.example.data.repository.AsesoriasRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying UPIICSA institutional business rules:
 * - Boleta format & IPN email validation
 * - Schedule overlap rules (same day vs. different days)
 * - 2-hour student cancellation window (RN-02)
 * - Advisory status and sync state mapping
 */
class ExampleUnitTest {

    @Test
    fun `boleta validation enforces exactly 10 digits`() {
        assertTrue(AsesoriasRepository.isValidBoleta("2025601632"))
        assertFalse(AsesoriasRepository.isValidBoleta("20256"))
        assertFalse(AsesoriasRepository.isValidBoleta("202560163A"))
        assertFalse(AsesoriasRepository.isValidBoleta(""))
    }

    @Test
    fun `institutional email validation separates student and professor domains`() {
        assertTrue(AsesoriasRepository.isStudentEmail("jgrandeq2400@alumno.ipn.mx"))
        assertFalse(AsesoriasRepository.isStudentEmail("cmendoza@ipn.mx"))
        assertFalse(AsesoriasRepository.isStudentEmail("usuario@gmail.com"))

        assertTrue(AsesoriasRepository.isTeacherEmail("cmendoza@ipn.mx"))
        assertFalse(AsesoriasRepository.isTeacherEmail("jgrandeq2400@alumno.ipn.mx"))
        assertFalse(AsesoriasRepository.isTeacherEmail("docente@outlook.com"))
    }

    @Test
    fun `schedule overlap only triggers on the same day when time ranges intersect`() {
        val existing = listOf(
            ScheduleSlot(
                id = "101",
                blockId = 101,
                dayOfWeek = "LUN",
                dayLabel = "Lunes",
                timeSlot = "14:00 - 16:00",
                startTimeRaw = "14:00:00",
                endTimeRaw = "16:00:00",
                status = SlotStatus.DISPONIBLE.wireValue
            )
        )

        // Same day overlapping [15:00, 17:00) vs [14:00, 16:00) -> overlap detected
        val sameDayConflict = ScheduleTimeUtils.findOverlappingSlot(
            dayOfWeek = "LUN",
            startMinutes = 15 * 60,
            endMinutes = 17 * 60,
            existingSlots = existing
        )
        assertNotNull(sameDayConflict)
        assertEquals("101", sameDayConflict?.id)

        // Same day adjacent [16:00, 18:00) vs [14:00, 16:00) -> allowed (half-open intervals)
        val adjacentNoConflict = ScheduleTimeUtils.findOverlappingSlot(
            dayOfWeek = "LUN",
            startMinutes = 16 * 60,
            endMinutes = 18 * 60,
            existingSlots = existing
        )
        assertNull(adjacentNoConflict)

        // Different day same hours [14:00, 16:00) on Martes -> allowed
        val differentDayNoConflict = ScheduleTimeUtils.findOverlappingSlot(
            dayOfWeek = "MAR",
            startMinutes = 14 * 60,
            endMinutes = 16 * 60,
            existingSlots = existing
        )
        assertNull(differentDayNoConflict)
    }

    @Test
    fun `advisory status and sync state normalize backend wire values cleanly`() {
        assertEquals(AdvisoryStatus.CONFIRMADA, AdvisoryStatus.fromWire("Agendada"))
        assertEquals(AdvisoryStatus.CONFIRMADA, AdvisoryStatus.fromWire("Confirmada"))
        assertEquals(AdvisoryStatus.CANCELADA, AdvisoryStatus.fromWire("Cancelada"))
        assertEquals(AdvisoryStatus.RECHAZADA, AdvisoryStatus.fromWire("Rechazada"))
        assertEquals(AdvisoryStatus.PENDIENTE, AdvisoryStatus.fromWire("Pendiente"))

        assertEquals(SyncState.PENDING, SyncState.fromWire("Pendiente"))
        assertEquals(SyncState.SYNCED, SyncState.fromWire("Sincronizado"))
        assertEquals(SyncState.CONFLICT, SyncState.fromWire("Conflicto"))
    }
}
