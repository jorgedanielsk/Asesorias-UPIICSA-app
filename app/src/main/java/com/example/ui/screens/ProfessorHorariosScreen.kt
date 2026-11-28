package com.example.ui.screens

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotStatus
import com.example.data.repository.AsesoriasRepository
import com.example.ui.theme.SlotDisabledGray
import com.example.ui.theme.SlotOccupiedRed
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VinoIpn
import com.example.ui.viewmodel.UiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfessorHorariosScreen(
    professor: Professor?,
    slotsState: UiState<List<ScheduleSlot>>,
    isSavingMetadata: Boolean = false,
    isSavingSchedule: Boolean = false,
    scheduleActionError: String? = null,
    onClearScheduleActionError: () -> Unit = {},
    onUpdateMetadata: (
        professorId: String,
        name: String,
        materias: List<String>,
        department: String,
        cubiculo: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onUpsertSlots: (
        professor: Professor,
        dayCodes: List<String>,
        startTime: String,
        endTime: String,
        status: SlotStatus,
        blockReason: String?,
        onSuccess: () -> Unit
    ) -> Unit,
    onLoadDefaultTemplate: (Professor) -> Unit,
    onUpdateSlot: (
        slot: ScheduleSlot,
        dayCode: String,
        startTime: String,
        endTime: String,
        newStatus: SlotStatus,
        blockReason: String?,
        onSuccess: () -> Unit
    ) -> Unit,
    onDeleteSlot: (ScheduleSlot, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingInfo by rememberSaveable { mutableStateOf(false) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var departmentInput by rememberSaveable { mutableStateOf("") }
    var cubiculoInput by rememberSaveable { mutableStateOf("") }
    var newMateriaDraft by rememberSaveable { mutableStateOf("") }
    val materiasList = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf<String>() }
    var lastSyncedSignature by rememberSaveable { mutableStateOf<String?>(null) }

    val professorSignature = remember(professor) {
        professor?.let {
            listOf(
                it.id,
                it.name,
                it.department,
                it.cubiculo,
                it.subjects.joinToString("|")
            ).joinToString("::")
        }
    }

    LaunchedEffect(professorSignature, editingInfo) {
        if (professor != null && (!editingInfo || lastSyncedSignature == null) && professorSignature != lastSyncedSignature) {
            nameInput = professor.name
            departmentInput = professor.department
            cubiculoInput = professor.cubiculo
            val cleanSubjects = professor.subjects
                .ifEmpty {
                    professor.subject
                        .takeIf { it.isNotBlank() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                        ?.let { listOf(it) }
                        .orEmpty()
                }
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                .distinct()
            materiasList.clear()
            materiasList.addAll(cleanSubjects)
            lastSyncedSignature = professorSignature
        }
    }

    fun addDraftMateria() {
        val clean = newMateriaDraft.trim()
        if (clean.isNotEmpty() && materiasList.none { it.equals(clean, ignoreCase = true) }) {
            materiasList.add(clean)
            newMateriaDraft = ""
        }
    }

    var selectedDays by rememberSaveable(
        stateSaver = listSaver(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) { mutableStateOf(setOf("LUN")) }
    var startTimeInput by rememberSaveable { mutableStateOf("09:00") }
    var endTimeInput by rememberSaveable { mutableStateOf("10:00") }
    var selectedInitialStatusWire by rememberSaveable { mutableStateOf(SlotStatus.DISPONIBLE.wireValue) }
    val selectedInitialStatus = SlotStatus.fromWire(selectedInitialStatusWire)
    var blockReasonInput by rememberSaveable { mutableStateOf("") }
    var createFormWarning by remember { mutableStateOf<String?>(null) }

    var slotToEditId by rememberSaveable { mutableStateOf<String?>(null) }

    val dayOptions = remember {
        listOf(
            "LUN" to "Lun",
            "MAR" to "Mar",
            "MIE" to "Mié",
            "JUE" to "Jue",
            "VIE" to "Vie"
        )
    }

    val loadedSlots = (slotsState as? UiState.Success)?.data.orEmpty()
    val slotToEdit = remember(slotToEditId, loadedSlots) {
        slotToEditId?.let { id -> loadedSlots.firstOrNull { it.id == id } }
    }
    val parsedStartMin = ScheduleTimeUtils.parseTimeToMinutes(startTimeInput)
    val parsedEndMin = ScheduleTimeUtils.parseTimeToMinutes(endTimeInput)
    val rangeError: String? = when {
        parsedStartMin == null -> "Formato inválido en hora de inicio (usa HH:MM, ej. 14:00)."
        parsedEndMin == null -> "Formato inválido en hora de fin (usa HH:MM, ej. 16:00)."
        parsedEndMin <= parsedStartMin -> "La hora de fin debe ser mayor que la hora de inicio."
        else -> null
    }
    val frontendOverlapWarning: String? = remember(selectedDays, parsedStartMin, parsedEndMin, loadedSlots) {
        if (parsedStartMin == null || parsedEndMin == null || parsedEndMin <= parsedStartMin) {
            null
        } else {
            selectedDays.firstNotNullOfOrNull { dayCode ->
                val conflict = ScheduleTimeUtils.findOverlappingSlot(
                    dayOfWeek = dayCode,
                    startMinutes = parsedStartMin,
                    endMinutes = parsedEndMin,
                    existingSlots = loadedSlots
                )
                conflict?.let {
                    val rangeLabel = "${ScheduleTimeUtils.formatMinutesToShort(parsedStartMin)} - ${ScheduleTimeUtils.formatMinutesToShort(parsedEndMin)}"
                    "El horario $rangeLabel del ${AsesoriasRepository.dayLabelForCode(dayCode)} se traslapa con otro existente (${it.timeSlot})."
                }
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.prof_horarios_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.prof_horarios_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(VerdeUpiicsa)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Modo Profesor",
                                style = MaterialTheme.typography.labelSmall,
                                color = VerdeUpiicsa,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Professor Subject & Cubiculo Card
            if (professor != null) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = professor.subjects.joinToString(" · ").ifBlank { professor.subject },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${professor.name} · ${professor.department}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = VerdeUpiicsa,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = listOf(professor.cubiculo, professor.email)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { editingInfo = !editingInfo },
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (editingInfo) "Cerrar" else "Editar")
                                }
                            }

                            AnimatedVisibility(visible = editingInfo) {
                                Column(
                                    modifier = Modifier.padding(top = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                    OutlinedTextField(
                                        value = nameInput,
                                        onValueChange = { nameInput = it },
                                        label = { Text("Nombre del profesor") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = departmentInput,
                                        onValueChange = { departmentInput = it },
                                        label = { Text("Academia / Departamento") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = cubiculoInput,
                                        onValueChange = { cubiculoInput = it },
                                        label = { Text("Cubículo o Aula") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Materias que imparte",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (materiasList.isEmpty()) {
                                        Text(
                                            text = "Aún no has agregado materias.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.testTag("horarios_materias_list")
                                        ) {
                                            materiasList.forEach { subject ->
                                                InputChip(
                                                    selected = true,
                                                    onClick = { materiasList.remove(subject) },
                                                    label = { Text(subject) },
                                                    trailingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Filled.Close,
                                                            contentDescription = "Quitar $subject",
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    },
                                                    colors = InputChipDefaults.inputChipColors(
                                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = newMateriaDraft,
                                            onValueChange = { newMateriaDraft = it },
                                            label = { Text("Agregar materia") },
                                            placeholder = { Text("Ej. Bases de Datos") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(onDone = { addDraftMateria() }),
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("horarios_add_materia_input")
                                        )
                                        IconButton(
                                            onClick = { addDraftMateria() },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(VerdeUpiicsa)
                                                .testTag("horarios_add_materia_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Agregar materia",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            addDraftMateria()
                                            onUpdateMetadata(
                                                professor.id,
                                                nameInput,
                                                materiasList.toList(),
                                                departmentInput,
                                                cubiculoInput
                                            ) {
                                                editingInfo = false
                                            }
                                        },
                                        enabled = !isSavingMetadata,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VinoIpn,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("save_professor_metadata_button")
                                    ) {
                                        if (isSavingMetadata) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Guardando...")
                                        } else {
                                            Text("Guardar datos de asesoría")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Easy Schedule Builder Card
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Subir horario de disponibilidad",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(
                                    onClick = {
                                        createFormWarning = null
                                        onClearScheduleActionError()
                                        selectedDays = if (selectedDays.size == 5) {
                                            setOf("LUN")
                                        } else {
                                            setOf("LUN", "MAR", "MIE", "JUE", "VIE")
                                        }
                                    }
                                ) {
                                    Text(
                                        if (selectedDays.size == 5) "Solo Lun" else "Todos (Lun-Vie)",
                                        color = VerdeUpiicsa
                                    )
                                }
                            }

                            Text(
                                text = "1. Selecciona el día o los días",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                dayOptions.forEach { (code, short) ->
                                    val chosen = code in selectedDays
                                    FilterChip(
                                        selected = chosen,
                                        onClick = {
                                            createFormWarning = null
                                            onClearScheduleActionError()
                                            selectedDays = if (chosen && selectedDays.size > 1) {
                                                selectedDays - code
                                            } else {
                                                selectedDays + code
                                            }
                                        },
                                        label = { Text(short) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = VinoIpn,
                                            selectedLabelColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("prof_day_chip_$code")
                                    )
                                }
                            }

                            Text(
                                text = "2. Elige la hora",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TimeInputField(
                                    value = startTimeInput,
                                    onValueChange = {
                                        startTimeInput = it
                                        createFormWarning = null
                                        onClearScheduleActionError()
                                    },
                                    label = "Hora de inicio",
                                    placeholder = "14:00",
                                    isError = rangeError != null && parsedStartMin == null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("prof_start_time_input"),
                                    pickerButtonTestTag = "prof_start_time_picker_btn"
                                )
                                TimeInputField(
                                    value = endTimeInput,
                                    onValueChange = {
                                        endTimeInput = it
                                        createFormWarning = null
                                        onClearScheduleActionError()
                                    },
                                    label = "Hora de fin",
                                    placeholder = "16:00",
                                    isError = rangeError != null && (parsedEndMin == null || (parsedStartMin != null && parsedEndMin <= parsedStartMin)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("prof_end_time_input"),
                                    pickerButtonTestTag = "prof_end_time_picker_btn"
                                )
                            }

                            if (rangeError != null) {
                                Text(
                                    text = rangeError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else if (parsedStartMin != null && parsedEndMin != null) {
                                val durationText = ScheduleTimeUtils.formatDurationLabel(parsedStartMin, parsedEndMin)
                                val startFmt = ScheduleTimeUtils.formatMinutesToShort(parsedStartMin)
                                val endFmt = ScheduleTimeUtils.formatMinutesToShort(parsedEndMin)
                                Text(
                                    text = "Bloque de $durationText ($startFmt a $endFmt)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (frontendOverlapWarning != null) MaterialTheme.colorScheme.error else VerdeUpiicsa,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Text(
                                text = "3. Estado del bloque",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    SlotStatus.DISPONIBLE to "Disponible",
                                    SlotStatus.OCUPADO to "Ocupado",
                                    SlotStatus.INHABILITADO to "Inhabilitado"
                                ).forEach { (st, label) ->
                                    val chosen = selectedInitialStatus == st
                                    val selectedColor = when (st) {
                                        SlotStatus.DISPONIBLE -> VerdeUpiicsa
                                        SlotStatus.OCUPADO -> SlotOccupiedRed
                                        SlotStatus.INHABILITADO -> SlotDisabledGray
                                    }
                                    FilterChip(
                                        selected = chosen,
                                        onClick = {
                                            selectedInitialStatusWire = st.wireValue
                                            createFormWarning = null
                                            onClearScheduleActionError()
                                        },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = selectedColor,
                                            selectedLabelColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("prof_status_chip_${st.wireValue}")
                                    )
                                }
                            }

                            AnimatedVisibility(visible = selectedInitialStatus == SlotStatus.INHABILITADO) {
                                OutlinedTextField(
                                    value = blockReasonInput,
                                    onValueChange = {
                                        blockReasonInput = it
                                        createFormWarning = null
                                        onClearScheduleActionError()
                                    },
                                    label = { Text("Motivo de bloqueo (obligatorio)") },
                                    placeholder = { Text("Ej. Junta de academia o comisión") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("prof_block_reason_input")
                                )
                            }

                            val activeWarning = frontendOverlapWarning
                                ?: createFormWarning
                                ?: if (slotToEdit == null) scheduleActionError else null

                            if (activeWarning != null) {
                                ScheduleWarningBanner(
                                    message = activeWarning,
                                    onDismiss = {
                                        createFormWarning = null
                                        onClearScheduleActionError()
                                    }
                                )
                            }

                            Button(
                                onClick = {
                                    when {
                                        rangeError != null -> {
                                            createFormWarning = rangeError
                                        }
                                        frontendOverlapWarning != null -> {
                                            createFormWarning = frontendOverlapWarning
                                        }
                                        selectedInitialStatus == SlotStatus.INHABILITADO && blockReasonInput.trim().isEmpty() -> {
                                            createFormWarning = "Ingresa el motivo de bloqueo para marcar el horario como Inhabilitado."
                                        }
                                        else -> {
                                            createFormWarning = null
                                            onUpsertSlots(
                                                professor,
                                                selectedDays.toList(),
                                                startTimeInput,
                                                endTimeInput,
                                                selectedInitialStatus,
                                                if (selectedInitialStatus == SlotStatus.INHABILITADO) {
                                                    blockReasonInput.trim()
                                                } else {
                                                    null
                                                }
                                            ) {
                                                if (selectedInitialStatus == SlotStatus.INHABILITADO) {
                                                    blockReasonInput = ""
                                                }
                                            }
                                        }
                                    }
                                },
                                enabled = !isSavingSchedule,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VinoIpn,
                                    contentColor = Color.White
                                ),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("prof_upload_slots_btn")
                            ) {
                                if (isSavingSchedule && slotToEdit == null) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Guardando horario...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Subir bloque(s) al horario")
                                }
                            }
                        }
                    }
                }
            }

            // Interactive Matrix Card (Tap any cell to edit)
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Mi cuadrícula semanal (toca un bloque para editar)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LegendItem(
                                color = VerdeUpiicsa,
                                label = stringResource(R.string.horarios_legend_available)
                            )
                            LegendItem(
                                color = SlotOccupiedRed,
                                label = stringResource(R.string.horarios_legend_occupied)
                            )
                            LegendItem(
                                color = SlotDisabledGray,
                                label = stringResource(R.string.horarios_legend_disabled)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        when (slotsState) {
                            is UiState.Loading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            is UiState.Error -> {
                                Text(
                                    text = slotsState.message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            is UiState.Success -> {
                                if (slotsState.data.isEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Sin bloques horarios configurados aún.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (professor != null) {
                                            OutlinedButton(
                                                onClick = { onLoadDefaultTemplate(professor) },
                                                enabled = !isSavingSchedule,
                                                border = BorderStroke(1.dp, VerdeUpiicsa),
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Schedule,
                                                    contentDescription = null,
                                                    tint = VerdeUpiicsa
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    "Cargar plantilla Lun-Vie (09:00 a 12:00)",
                                                    color = VerdeUpiicsa
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    WeeklyScheduleMatrix(
                                        slots = slotsState.data,
                                        currentUserId = "",
                                        selectedSlotId = slotToEdit?.id,
                                        onSlotClick = {
                                            onClearScheduleActionError()
                                            slotToEditId = it.id
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val editingSlot = slotToEdit
    if (editingSlot != null) {
        EditHorarioDialog(
            slot = editingSlot,
            existingSlots = loadedSlots,
            dayOptions = dayOptions,
            isSaving = isSavingSchedule,
            backendError = scheduleActionError,
            onClearBackendError = onClearScheduleActionError,
            onDismiss = {
                onClearScheduleActionError()
                slotToEditId = null
            },
            onSave = { dayCode, startTime, endTime, newStatus, blockReason ->
                onUpdateSlot(
                    editingSlot,
                    dayCode,
                    startTime,
                    endTime,
                    newStatus,
                    blockReason
                ) {
                    slotToEditId = null
                }
            },
            onDelete = {
                onDeleteSlot(editingSlot) {
                    slotToEditId = null
                }
            }
        )
    }
}

@Composable
private fun TimeInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    pickerButtonTestTag: String? = null
) {
    val context = LocalContext.current
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() || it == ':' }.take(5)
            onValueChange(filtered)
        },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        trailingIcon = {
            IconButton(
                onClick = {
                    val currentMinutes = ScheduleTimeUtils.parseTimeToMinutes(value) ?: (9 * 60)
                    val initialHour = currentMinutes / 60
                    val initialMinute = currentMinutes % 60
                    TimePickerDialog(
                        context,
                        { _, hourOfDay, minute ->
                            onValueChange("%02d:%02d".format(Locale.US, hourOfDay, minute))
                        },
                        initialHour,
                        initialMinute,
                        true
                    ).show()
                },
                modifier = if (pickerButtonTestTag != null) Modifier.testTag(pickerButtonTestTag) else Modifier
            ) {
                Icon(
                    imageVector = Icons.Filled.AccessTime,
                    contentDescription = "Seleccionar $label",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    )
}

@Composable
private fun ScheduleWarningBanner(
    message: String,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, SlotOccupiedRed.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("prof_schedule_overlap_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Aviso de horario",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Cerrar aviso",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditHorarioDialog(
    slot: ScheduleSlot,
    existingSlots: List<ScheduleSlot>,
    dayOptions: List<Pair<String, String>>,
    isSaving: Boolean,
    backendError: String?,
    onClearBackendError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        dayCode: String,
        startTime: String,
        endTime: String,
        newStatus: SlotStatus,
        blockReason: String?
    ) -> Unit,
    onDelete: () -> Unit
) {
    val initialRange = remember(slot.id, slot.timeSlot) {
        ScheduleTimeUtils.extractSlotStartEndMinutes(slot)
    }
    var editDayCode by rememberSaveable(slot.id) { mutableStateOf(slot.dayOfWeek) }
    var editStartTime by rememberSaveable(slot.id) {
        mutableStateOf(
            initialRange?.first?.let { ScheduleTimeUtils.formatMinutesToShort(it) } ?: "09:00"
        )
    }
    var editEndTime by rememberSaveable(slot.id) {
        mutableStateOf(
            initialRange?.second?.let { ScheduleTimeUtils.formatMinutesToShort(it) } ?: "10:00"
        )
    }
    var editStatusWire by rememberSaveable(slot.id) { mutableStateOf(slot.slotStatus.wireValue) }
    val editStatus = SlotStatus.fromWire(editStatusWire)
    var editReason by rememberSaveable(slot.id) { mutableStateOf(slot.blockReason.orEmpty()) }
    var localError by remember(slot.id) { mutableStateOf<String?>(null) }

    val parsedStart = ScheduleTimeUtils.parseTimeToMinutes(editStartTime)
    val parsedEnd = ScheduleTimeUtils.parseTimeToMinutes(editEndTime)
    val rangeError = when {
        parsedStart == null -> "Hora de inicio inválida (usa HH:MM)."
        parsedEnd == null -> "Hora de fin inválida (usa HH:MM)."
        parsedEnd <= parsedStart -> "La hora de fin debe ser mayor que la de inicio."
        else -> null
    }
    val overlapError = remember(editDayCode, parsedStart, parsedEnd, existingSlots, slot.id, slot.blockId) {
        if (parsedStart == null || parsedEnd == null || parsedEnd <= parsedStart) {
            null
        } else {
            val conflict = ScheduleTimeUtils.findOverlappingSlot(
                dayOfWeek = editDayCode,
                startMinutes = parsedStart,
                endMinutes = parsedEnd,
                existingSlots = existingSlots,
                excludeSlotId = slot.id,
                excludeBlockId = slot.blockId
            )
            conflict?.let {
                val label = "${ScheduleTimeUtils.formatMinutesToShort(parsedStart)} - ${ScheduleTimeUtils.formatMinutesToShort(parsedEnd)}"
                "El horario $label del ${AsesoriasRepository.dayLabelForCode(editDayCode)} se traslapa con otro existente (${it.timeSlot})."
            }
        }
    }

    val hasStudentReservation = slot.advisoryId.isNotBlank() ||
        (slot.bookedByUid.isNotBlank() &&
            slot.bookedByUid != "system_seed" &&
            slot.bookedByUid != "system_occupied")

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text("Editar bloque · ${slot.dayLabel} (${slot.timeSlot})")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasStudentReservation) {
                    Text(
                        text = "Este bloque tiene una solicitud de alumno vinculada (${slot.advisoryId.take(8).uppercase()}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = "Día de la semana",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    dayOptions.forEach { (code, short) ->
                        val chosen = editDayCode == code
                        FilterChip(
                            selected = chosen,
                            onClick = {
                                editDayCode = code
                                localError = null
                                onClearBackendError()
                            },
                            label = { Text(short, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VinoIpn,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TimeInputField(
                        value = editStartTime,
                        onValueChange = {
                            editStartTime = it
                            localError = null
                            onClearBackendError()
                        },
                        label = "Inicio",
                        placeholder = "14:00",
                        isError = rangeError != null && parsedStart == null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_slot_start_input")
                    )
                    TimeInputField(
                        value = editEndTime,
                        onValueChange = {
                            editEndTime = it
                            localError = null
                            onClearBackendError()
                        },
                        label = "Fin",
                        placeholder = "16:00",
                        isError = rangeError != null && (parsedEnd == null || (parsedStart != null && parsedEnd <= parsedStart)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_slot_end_input")
                    )
                }

                Text(
                    text = "Estado del bloque",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        SlotStatus.DISPONIBLE to "Disponible",
                        SlotStatus.OCUPADO to "Ocupado",
                        SlotStatus.INHABILITADO to "Inhabilitado"
                    ).forEach { (st, label) ->
                        val chosen = editStatus == st
                        val selectedColor = when (st) {
                            SlotStatus.DISPONIBLE -> VerdeUpiicsa
                            SlotStatus.OCUPADO -> SlotOccupiedRed
                            SlotStatus.INHABILITADO -> SlotDisabledGray
                        }
                        FilterChip(
                            selected = chosen,
                            onClick = {
                                editStatusWire = st.wireValue
                                localError = null
                                onClearBackendError()
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = selectedColor,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_slot_status_${st.wireValue}")
                        )
                    }
                }

                AnimatedVisibility(visible = editStatus == SlotStatus.INHABILITADO) {
                    OutlinedTextField(
                        value = editReason,
                        onValueChange = {
                            editReason = it
                            localError = null
                            onClearBackendError()
                        },
                        label = { Text("Motivo de bloqueo (obligatorio)") },
                        placeholder = { Text("Ej. Reunión académica") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_slot_reason_input")
                    )
                }

                val shownError = overlapError ?: rangeError ?: localError ?: backendError
                if (shownError != null) {
                    ScheduleWarningBanner(message = shownError)
                }

                if (!hasStudentReservation) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_slot_button")
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = SlotOccupiedRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Eliminar bloque", color = SlotOccupiedRed)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        rangeError != null -> localError = rangeError
                        overlapError != null -> localError = overlapError
                        editStatus == SlotStatus.INHABILITADO && editReason.trim().isEmpty() -> {
                            localError = "Ingresa el motivo de bloqueo para marcar el bloque como Inhabilitado."
                        }
                        else -> {
                            localError = null
                            onSave(
                                editDayCode,
                                editStartTime,
                                editEndTime,
                                editStatus,
                                if (editStatus == SlotStatus.INHABILITADO) editReason.trim() else null
                            )
                        }
                    }
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = VinoIpn,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("save_edited_slot_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardando...")
                } else {
                    Text("Guardar cambios")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) {
                Text("Cerrar")
            }
        }
    )
}
