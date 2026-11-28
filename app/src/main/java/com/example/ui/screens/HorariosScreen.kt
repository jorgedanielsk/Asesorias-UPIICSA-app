package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotStatus
import com.example.data.model.SubjectItem
import com.example.data.model.SyncState
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberDarkBg
import com.example.ui.theme.PendingAmberSoft
import com.example.ui.theme.SlotDisabledGray
import com.example.ui.theme.SlotDisabledGrayDarkBg
import com.example.ui.theme.SlotDisabledGraySoft
import com.example.ui.theme.SlotOccupiedRed
import com.example.ui.theme.SlotOccupiedRedDarkBg
import com.example.ui.theme.SlotOccupiedRedSoft
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VerdeUpiicsaContainer
import com.example.ui.theme.VinoIpn
import com.example.ui.viewmodel.BookingUiState
import com.example.ui.viewmodel.UiState
import java.text.Normalizer

@Composable
fun HorariosScreen(
    currentUserId: String,
    professorsState: UiState<List<Professor>>,
    selectedProfessorId: String?,
    selectedSubject: SubjectItem? = null,
    slotsState: UiState<List<ScheduleSlot>>,
    studentAdvisories: List<AdvisoryRequest> = emptyList(),
    selectedSlot: ScheduleSlot?,
    selectedDateIso: String? = null,
    topicInput: String,
    topicError: String?,
    bookingState: BookingUiState,
    onSelectProfessor: (String) -> Unit,
    onSelectSubject: (SubjectItem) -> Unit = {},
    onSelectDateIso: (String) -> Unit = {},
    onSelectSlot: (ScheduleSlot) -> Unit,
    onClearSelectedSlot: () -> Unit,
    onTopicChange: (String) -> Unit,
    onSubmitRequest: () -> Unit,
    onDismissBookingError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val professors = (professorsState as? UiState.Success)?.data.orEmpty()
    val filteredProfessors = remember(professors, searchQuery) {
        val normalizedQuery = normalizeSearchText(searchQuery)
        if (normalizedQuery.isBlank()) {
            professors
        } else {
            professors.filter { prof ->
                normalizeSearchText(prof.subject).contains(normalizedQuery) ||
                    prof.subjects.any { normalizeSearchText(it).contains(normalizedQuery) } ||
                    normalizeSearchText(prof.name).contains(normalizedQuery) ||
                    normalizeSearchText(prof.employeeNumber).contains(normalizedQuery) ||
                    normalizeSearchText(prof.department).contains(normalizedQuery) ||
                    normalizeSearchText(prof.cubiculo).contains(normalizedQuery)
            }
        }
    }

    LaunchedEffect(filteredProfessors, selectedProfessorId) {
        if (filteredProfessors.isNotEmpty() && filteredProfessors.none { it.id == selectedProfessorId }) {
            onSelectProfessor(filteredProfessors.first().id)
        }
    }

    val activeProfessor = remember(filteredProfessors, professors, selectedProfessorId) {
        filteredProfessors.firstOrNull { it.id == selectedProfessorId }
            ?: filteredProfessors.firstOrNull()
            ?: professors.firstOrNull { it.id == selectedProfessorId }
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
            // Header + Live badge
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.horarios_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.horarios_select_professor),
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
                                text = "Tiempo real",
                                style = MaterialTheme.typography.labelSmall,
                                color = VerdeUpiicsa,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Search Bar for Materia or Professor
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.horarios_search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Buscar materia o profesor",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Limpiar búsqueda",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("horarios_search_input")
                )
            }

            // Professor Selector Strip
            item {
                when (professorsState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is UiState.Error -> {
                        Text(
                            text = professorsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    is UiState.Success -> {
                        if (filteredProfessors.isEmpty()) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sin resultados para \"$searchQuery\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(onClick = { searchQuery = "" }) {
                                        Text("Ver todos")
                                    }
                                }
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filteredProfessors, key = { it.id }) { prof ->
                                    val isSelected = prof.id == activeProfessor?.id
                                    ProfessorSelectorChip(
                                        professor = prof,
                                        selected = isSelected,
                                        onClick = { onSelectProfessor(prof.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Selected Professor Info Banner
            if (activeProfessor != null) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(
                                photoUrl = activeProfessor.photoUrl,
                                initials = activeProfessor.avatarInitials,
                                size = 46.dp,
                                containerColor = VinoIpn,
                                contentColor = Color.White,
                                textStyle = MaterialTheme.typography.titleMedium,
                                contentDescription = "Foto de ${activeProfessor.name}"
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeProfessor.subjects.joinToString(" · ").ifBlank { activeProfessor.subject },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${activeProfessor.name} · ${activeProfessor.department}",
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
                                        text = listOf(activeProfessor.cubiculo, activeProfessor.email)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // RN-03 Real-time Error Alert Banner
            if (bookingState is BookingUiState.Error) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, SlotOccupiedRed.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("booking_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "Error de disponibilidad",
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = bookingState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissBookingError) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cerrar aviso",
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Legend + Monday to Friday Interactive Grid
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Disponibilidad Lunes a Viernes",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))

                        // Legend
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
                                        .height(220.dp),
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
                                WeeklyScheduleMatrix(
                                    slots = slotsState.data,
                                    currentUserId = currentUserId,
                                    studentAdvisories = studentAdvisories,
                                    selectedSlotId = selectedSlot?.id,
                                    onSlotClick = onSelectSlot
                                )
                            }
                        }
                    }
                }
            }

            // RN-04 Mandatory Topic Card (expands when an available slot is selected)
            item {
                AnimatedVisibility(
                    visible = selectedSlot != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    if (selectedSlot != null) {
                        BookingTopicFormCard(
                            slot = selectedSlot,
                            selectedDateIso = selectedDateIso,
                            onSelectDateIso = onSelectDateIso,
                            availableSubjects = activeProfessor?.subjectCatalog.orEmpty(),
                            selectedSubject = selectedSubject,
                            onSelectSubject = onSelectSubject,
                            topicInput = topicInput,
                            topicError = topicError,
                            isSubmitting = bookingState is BookingUiState.Submitting,
                            onTopicChange = onTopicChange,
                            onSubmit = onSubmitRequest,
                            onCancelSelection = onClearSelectedSlot
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfessorSelectorChip(
    professor: Professor,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) VinoIpn else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) VinoIpn else MaterialTheme.colorScheme.outline
        ),
        shadowElevation = if (selected) 4.dp else 1.dp,
        modifier = Modifier
            .width(196.dp)
            .testTag("professor_selector_${professor.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = professor.subjects.joinToString(" · ").ifBlank { professor.subject },
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = professor.name,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = professor.cubiculo,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun WeeklyScheduleMatrix(
    slots: List<ScheduleSlot>,
    currentUserId: String,
    selectedSlotId: String?,
    onSlotClick: (ScheduleSlot) -> Unit,
    studentAdvisories: List<AdvisoryRequest> = emptyList()
) {
    val days = remember {
        listOf(
            "LUN" to "Lun",
            "MAR" to "Mar",
            "MIE" to "Mié",
            "JUE" to "Jue",
            "VIE" to "Vie"
        )
    }
    val timeRows = remember(slots) {
        slots.distinctBy { it.timeSlot }
            .sortedBy { it.slotOrder }
            .map { it.timeSlot }
    }
    val slotByKey = remember(slots) {
        slots.associateBy { "${it.dayOfWeek}_${it.timeSlot}" }
    }

    if (timeRows.isEmpty()) {
        Text(
            text = "Sin bloques horarios configurados aún.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Day Headers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Hora",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(52.dp)
            )
            days.forEach { (_, shortLabel) ->
                Text(
                    text = shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Matrix Rows
        timeRows.forEach { timeRange ->
            val startHour = timeRange.substringBefore(" -").trim()
            val endHour = timeRange.substringAfter("- ", "").trim()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.width(52.dp)) {
                    Text(
                        text = startHour,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (endHour.isNotBlank()) {
                        Text(
                            text = endHour,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                }
                days.forEach { (dayCode, _) ->
                    val slot = slotByKey["${dayCode}_$timeRange"]
                    if (slot != null) {
                        val matchingOwnAdvisory = studentAdvisories.firstOrNull { adv ->
                            if (!adv.isActive) return@firstOrNull false
                            val matchesBlock = (slot.blockId > 0 && adv.slotId == slot.blockId.toString()) ||
                                (slot.id.isNotBlank() && adv.slotId == slot.id)
                            val matchesProfSlot = adv.professorId.equals(slot.professorId, ignoreCase = true) &&
                                ScheduleTimeUtils.normalizeDayCode(adv.dayOfWeek) == ScheduleTimeUtils.normalizeDayCode(slot.dayOfWeek) &&
                                adv.timeSlot == slot.timeSlot
                            matchesBlock || matchesProfSlot
                        }
                        val isOwn = (currentUserId.isNotBlank() && slot.bookedByUid == currentUserId) ||
                            matchingOwnAdvisory != null
                        ScheduleCell(
                            slot = slot,
                            isOwnBooking = isOwn,
                            ownBookingStatus = matchingOwnAdvisory?.advisoryStatus,
                            isSelected = slot.id == selectedSlotId,
                            onClick = { onSlotClick(slot) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleCell(
    slot: ScheduleSlot,
    isOwnBooking: Boolean,
    ownBookingStatus: AdvisoryStatus?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val status = slot.slotStatus
    val isOwnPending = isOwnBooking && ownBookingStatus == AdvisoryStatus.PENDIENTE
    val isPendingSync = SyncState.fromWire(slot.syncStatus) == SyncState.PENDING

    val bgColor = when {
        isSelected -> VerdeUpiicsa
        isOwnPending -> if (isDark) PendingAmberDarkBg else PendingAmberSoft
        isOwnBooking || status == SlotStatus.OCUPADO -> if (isDark) SlotOccupiedRedDarkBg else SlotOccupiedRedSoft
        status == SlotStatus.DISPONIBLE -> if (isDark) Color(0xFF0B3B22) else VerdeUpiicsaContainer
        else -> if (isDark) SlotDisabledGrayDarkBg else SlotDisabledGraySoft
    }
    val borderColor = when {
        isSelected -> VerdeUpiicsa
        isPendingSync -> PendingAmber
        isOwnPending -> PendingAmber.copy(alpha = 0.7f)
        isOwnBooking || status == SlotStatus.OCUPADO -> SlotOccupiedRed.copy(alpha = 0.55f)
        status == SlotStatus.DISPONIBLE -> VerdeUpiicsa.copy(alpha = 0.55f)
        else -> SlotDisabledGray.copy(alpha = 0.35f)
    }
    val contentColor = when {
        isSelected -> Color.White
        isOwnPending -> PendingAmber
        isOwnBooking || status == SlotStatus.OCUPADO -> if (isDark) Color(0xFFFFB4B4) else SlotOccupiedRed
        status == SlotStatus.DISPONIBLE -> if (isDark) Color(0xFFA7F3C9) else VerdeUpiicsa
        else -> SlotDisabledGray
    }

    val stateLabel = when {
        isSelected -> "Elegido"
        isOwnBooking -> "Tuyo"
        status == SlotStatus.DISPONIBLE -> "Libre"
        status == SlotStatus.OCUPADO -> "Ocupado"
        else -> "N/D"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected || isPendingSync) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("slot_cell_${slot.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = when {
                    isSelected -> Icons.Filled.Check
                    status == SlotStatus.DISPONIBLE -> Icons.Filled.Schedule
                    status == SlotStatus.OCUPADO -> Icons.Filled.Lock
                    else -> Icons.Filled.Block
                },
                contentDescription = "${slot.dayLabel} ${slot.timeSlot} $stateLabel" +
                    if (isPendingSync) " pendiente de sincronizar" else "",
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isPendingSync && !isSelected) "$stateLabel ·" else stateLabel,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = if (isSelected || status == SlotStatus.DISPONIBLE) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BookingTopicFormCard(
    slot: ScheduleSlot,
    selectedDateIso: String?,
    onSelectDateIso: (String) -> Unit,
    availableSubjects: List<SubjectItem>,
    selectedSubject: SubjectItem?,
    onSelectSubject: (SubjectItem) -> Unit,
    topicInput: String,
    topicError: String?,
    isSubmitting: Boolean,
    onTopicChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancelSelection: () -> Unit
) {
    val activeSubject = selectedSubject
        ?: availableSubjects.firstOrNull()
    val subjectLabel = activeSubject?.name?.takeIf { it.isNotBlank() }
        ?: slot.subject.takeIf { it.isNotBlank() }
        ?: "Asesoría"
    val upcomingDates = remember(slot.dayOfWeek, slot.timeSlot) {
        ScheduleTimeUtils.computeUpcomingDateOptions(slot.dayOfWeek, slot.timeSlot, count = 2)
    }
    val resolvedDateIso = selectedDateIso?.takeIf {
        ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(it, slot.dayOfWeek)
    } ?: upcomingDates.firstOrNull()?.first
        ?: ScheduleTimeUtils.computeNextSlotDateIso(slot.dayOfWeek, slot.timeSlot)
    val friendlyDate = remember(resolvedDateIso) {
        ScheduleTimeUtils.formatIsoDateFriendly(resolvedDateIso)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rn04_topic_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, VerdeUpiicsa),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "${slot.dayLabel} · ${slot.timeSlot}",
                        style = MaterialTheme.typography.labelMedium,
                        color = VerdeUpiicsa,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Text(
                    text = slot.cubiculo,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "$subjectLabel — ${slot.professorName}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Fecha asignada: $friendlyDate ($resolvedDateIso). Al elegir un bloque de ${slot.dayLabel}, se calcula automáticamente la próxima fecha válida de ese día.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (upcomingDates.size > 1) {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(upcomingDates, key = { it.first }) { (iso, label) ->
                        val isChosen = iso == resolvedDateIso
                        FilterChip(
                            selected = isChosen,
                            onClick = { onSelectDateIso(iso) },
                            label = { Text("$label ($iso)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VerdeUpiicsa,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("booking_date_chip_$iso")
                        )
                    }
                }
            }

            if (availableSubjects.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Materia de la asesoría",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableSubjects, key = { "${it.id}_${it.name}" }) { item ->
                        val isSelected = activeSubject?.let {
                            (item.id > 0 && it.id == item.id) || item.name.equals(it.name, ignoreCase = true)
                        } ?: false
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectSubject(item) },
                            label = { Text(item.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VinoIpn,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("booking_subject_chip_${item.id}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = topicInput,
                onValueChange = onTopicChange,
                label = { Text(stringResource(R.string.horarios_topic_label)) },
                placeholder = { Text(stringResource(R.string.horarios_topic_placeholder)) },
                isError = topicError != null,
                supportingText = {
                    Text(
                        text = topicError ?: "Campo obligatorio (RN-04) · Mínimo 5 caracteres (${topicInput.trim().length}/500)",
                        color = if (topicError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                },
                minLines = 2,
                maxLines = 4,
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VerdeUpiicsa,
                    focusedLabelColor = VerdeUpiicsa
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("topic_input")
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancelSelection,
                    enabled = !isSubmitting,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(0.42f)
                        .height(48.dp)
                ) {
                    Text("Cambiar")
                }
                Button(
                    onClick = onSubmit,
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VinoIpn,
                        contentColor = Color.White
                    ),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(0.58f)
                        .height(48.dp)
                        .testTag("submit_advisory_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Validando...")
                    } else {
                        Text(stringResource(R.string.horarios_confirm_button))
                    }
                }
            }
        }
    }
}

private fun normalizeSearchText(input: String): String {
    val decomposed = Normalizer.normalize(input.trim().lowercase(), Normalizer.Form.NFD)
    return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
}

