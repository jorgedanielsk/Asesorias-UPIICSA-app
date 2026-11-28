package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SyncState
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
import com.example.ui.theme.VinoIpn
import com.example.ui.viewmodel.UiState

private enum class ProfessorCancelAction {
    REJECT_PENDING,
    CANCEL_CONFIRMED
}

private data class ProfessorCancelConfirm(
    val advisory: AdvisoryRequest,
    val action: ProfessorCancelAction
)

@Composable
fun ProfessorHistorialScreen(
    advisoriesState: UiState<List<AdvisoryRequest>>,
    onRespondAdvisory: (advisory: AdvisoryRequest, approve: Boolean, rejectionReason: String?) -> Unit,
    onCancelConfirmedAdvisory: (AdvisoryRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf("Todas") }
    var pendingDialog by remember { mutableStateOf<ProfessorCancelConfirm?>(null) }

    val filters = remember {
        listOf("Todas", "Pendiente", "Confirmada / Agendada", "Rechazada", "Cancelada")
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.prof_historial_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters) { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VinoIpn,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            when (advisoriesState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = advisoriesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    val filtered = advisoriesState.data.filter { advisory ->
                        when (selectedFilter) {
                            "Todas" -> true
                            "Pendiente" -> advisory.advisoryStatus == AdvisoryStatus.PENDIENTE
                            "Confirmada / Agendada" -> advisory.advisoryStatus == AdvisoryStatus.CONFIRMADA
                            "Rechazada" -> advisory.advisoryStatus == AdvisoryStatus.RECHAZADA
                            "Cancelada" -> advisory.advisoryStatus == AdvisoryStatus.CANCELADA
                            else -> advisory.displayStatus == selectedFilter
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_advisories_1794676181863),
                                        contentDescription = "Sin solicitudes recibidas",
                                        modifier = Modifier
                                            .size(120.dp)
                                            .clip(MaterialTheme.shapes.medium),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = stringResource(R.string.prof_historial_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }) { advisory ->
                            ProfessorAdvisoryCard(
                                advisory = advisory,
                                onAccept = { onRespondAdvisory(advisory, true, null) },
                                onRequestReject = {
                                    pendingDialog = ProfessorCancelConfirm(
                                        advisory = advisory,
                                        action = ProfessorCancelAction.REJECT_PENDING
                                    )
                                },
                                onRequestCancelConfirmed = {
                                    pendingDialog = ProfessorCancelConfirm(
                                        advisory = advisory,
                                        action = ProfessorCancelAction.CANCEL_CONFIRMED
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val dialogData = pendingDialog
    if (dialogData != null) {
        val isReject = dialogData.action == ProfessorCancelAction.REJECT_PENDING
        var rejectionReasonInput by remember(dialogData) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingDialog = null },
            title = {
                Text(if (isReject) "¿Rechazar solicitud?" else "¿Cancelar asesoría confirmada?")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isReject) {
                            "Se notificará a ${dialogData.advisory.studentName} que su solicitud de ${dialogData.advisory.subject} (${dialogData.advisory.dayLabel} ${dialogData.advisory.timeSlot}) fue rechazada y el bloque volverá a quedar disponible."
                        } else {
                            "Se cancelará la asesoría confirmada con ${dialogData.advisory.studentName} (${dialogData.advisory.dayLabel} ${dialogData.advisory.timeSlot}) y el bloque volverá a quedar disponible."
                        }
                    )
                    if (isReject) {
                        OutlinedTextField(
                            value = rejectionReasonInput,
                            onValueChange = { rejectionReasonInput = it },
                            label = { Text("Motivo de rechazo (opcional)") },
                            placeholder = { Text("Ej. Junta académica en ese horario") },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prof_reject_reason_input")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isReject) {
                            val cleanReason = rejectionReasonInput.trim().takeIf { it.isNotEmpty() }
                            onRespondAdvisory(dialogData.advisory, false, cleanReason)
                        } else {
                            onCancelConfirmedAdvisory(dialogData.advisory)
                        }
                        pendingDialog = null
                    }
                ) {
                    Text(
                        if (isReject) "Sí, rechazar" else "Sí, cancelar",
                        color = SlotOccupiedRed
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDialog = null }) {
                    Text("Volver")
                }
            }
        )
    }
}

@Composable
private fun ProfessorAdvisoryCard(
    advisory: AdvisoryRequest,
    onAccept: () -> Unit,
    onRequestReject: () -> Unit,
    onRequestCancelConfirmed: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val (badgeBg, badgeText) = when (advisory.advisoryStatus) {
        AdvisoryStatus.CONFIRMADA -> MaterialTheme.colorScheme.secondaryContainer to VerdeUpiicsa
        AdvisoryStatus.PENDIENTE -> (if (isDark) PendingAmberDarkBg else PendingAmberSoft) to PendingAmber
        AdvisoryStatus.RECHAZADA -> (if (isDark) SlotOccupiedRedDarkBg else SlotOccupiedRedSoft) to SlotOccupiedRed
        AdvisoryStatus.CANCELADA -> (if (isDark) SlotOccupiedRedDarkBg else SlotOccupiedRedSoft) to SlotOccupiedRed
        AdvisoryStatus.COMPLETADA -> (if (isDark) SlotDisabledGrayDarkBg else SlotDisabledGraySoft) to SlotDisabledGray
    }

    val dateLabel = remember(advisory.scheduledStartMillis) {
        ScheduleTimeUtils.formatScheduledDateLabel(advisory.scheduledStartMillis)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("prof_history_card_${advisory.id}"),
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
                Text(
                    text = advisory.subject,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = advisory.displayStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeText,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (SyncState.fromWire(advisory.syncStatus) == SyncState.PENDING) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = if (isDark) PendingAmberDarkBg else PendingAmberSoft,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("prof_pending_sync_badge_${advisory.id}")
                ) {
                    Text(
                        text = "Pendiente de sincronizar (Offline)",
                        style = MaterialTheme.typography.labelSmall,
                        color = PendingAmber,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Alumno: ${advisory.studentName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium
                )
            }
            val academicMeta = listOfNotNull(
                advisory.studentBoleta.takeIf { it.isNotBlank() }?.let { "Boleta $it" },
                advisory.studentCarrera.takeIf { it.isNotBlank() },
                advisory.studentSemestre.takeIf { it.isNotBlank() }?.let { "Sem. $it" }
            ).joinToString(" · ")
            if (academicMeta.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = academicMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (advisory.studentEmail.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AlternateEmail,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = advisory.studentEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = buildString {
                        append(advisory.dayLabel)
                        if (dateLabel.isNotBlank()) append(" ($dateLabel)")
                        append(" · ${advisory.timeSlot}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = advisory.cubiculo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Motivo / duda del alumno: ${advisory.topic}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            when (advisory.advisoryStatus) {
                AdvisoryStatus.PENDIENTE -> {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRequestReject,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("prof_reject_btn_${advisory.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cancel,
                                contentDescription = null,
                                tint = SlotOccupiedRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.prof_reject_button), color = SlotOccupiedRed)
                        }
                        Button(
                            onClick = onAccept,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VerdeUpiicsa,
                                contentColor = Color.White
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("prof_accept_btn_${advisory.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.prof_accept_button))
                        }
                    }
                }
                AdvisoryStatus.CONFIRMADA -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onRequestCancelConfirmed,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("prof_cancel_confirmed_btn_${advisory.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cancel,
                            contentDescription = null,
                            tint = SlotOccupiedRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.historial_cancel_button),
                            color = SlotOccupiedRed
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}
