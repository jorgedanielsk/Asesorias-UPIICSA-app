package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.CancellationEligibility
import com.example.data.model.Professor
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.UserProfile
import com.example.data.repository.AsesoriasRepository
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberDarkBg
import com.example.ui.theme.PendingAmberSoft
import com.example.ui.theme.SlotOccupiedRed
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VinoIpn
import com.example.ui.theme.VinoIpnDark
import com.example.ui.viewmodel.UiState

@Composable
fun DashboardScreen(
    userProfileState: UiState<UserProfile?>,
    advisoriesState: UiState<List<AdvisoryRequest>>,
    professorsState: UiState<List<Professor>>,
    onToggleQuickTheme: () -> Unit,
    onCancelAdvisory: (AdvisoryRequest) -> Unit,
    onNavigateToHorarios: (professorId: String?) -> Unit,
    onNavigateToHistorial: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val profile = (userProfileState as? UiState.Success)?.data
    val firstName = remember(profile) {
        profile?.displayName
            ?.trim()
            ?.split(" ")
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Alumno"
    }
    val hasInstitutionalEmail = remember(profile) {
        val institutional = profile?.institutionalEmail.orEmpty()
        val mainEmail = profile?.email.orEmpty()
        AsesoriasRepository.isInstitutionalIpnEmail(institutional) ||
            AsesoriasRepository.isInstitutionalIpnEmail(mainEmail)
    }

    val advisories = (advisoriesState as? UiState.Success)?.data.orEmpty()
    val nextActiveAdvisory = remember(advisories) {
        val active = advisories.filter { it.isActive }
        active.firstOrNull { it.advisoryStatus == AdvisoryStatus.CONFIRMADA }
            ?: active.firstOrNull()
    }
    val activeCount = remember(advisories) { advisories.count { it.isActive } }
    val pendingCount = remember(advisories) {
        advisories.count { it.advisoryStatus == AdvisoryStatus.PENDIENTE }
    }
    val completedCount = remember(advisories) {
        advisories.count { it.advisoryStatus == AdvisoryStatus.COMPLETADA }
    }

    var pendingCancelTarget by remember { mutableStateOf<AdvisoryRequest?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Top Institutional Header Strip with Quick Theme Switch
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(VinoIpn, VinoIpnDark)
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashboard_greeting, firstName),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "UPIICSA · Panel del Alumno",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = if (hasInstitutionalEmail) {
                                    VerdeUpiicsa
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (hasInstitutionalEmail) "@ipn.mx" else "IPN",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            IconButton(
                                onClick = onToggleQuickTheme,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .testTag("quick_theme_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = if (isDark) "Cambiar a tema claro" else "Cambiar a tema oscuro",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Prominent "Asesorías" Featured Card (Replaces previous 3 central icons)
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    FeaturedAsesoriasCard(
                        advisoriesState = advisoriesState,
                        nextActiveAdvisory = nextActiveAdvisory,
                        isDark = isDark,
                        onScheduleClick = { onNavigateToHorarios(null) },
                        onCancelClick = { adv -> pendingCancelTarget = adv },
                        onViewAllClick = onNavigateToHistorial
                    )
                }
            }

            // Compact Summary Counters
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryMetricTile(
                        label = "Activas",
                        count = activeCount,
                        accent = VerdeUpiicsa,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricTile(
                        label = "Pendientes",
                        count = pendingCount,
                        accent = PendingAmber,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricTile(
                        label = "Completadas",
                        count = completedCount,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))
            }

            // Professors Section Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_professors_section),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Lun - Vie",
                        style = MaterialTheme.typography.labelMedium,
                        color = VerdeUpiicsa,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            when (professorsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = professorsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                is UiState.Success -> {
                    items(professorsState.data, key = { it.id }) { professor ->
                        ProfessorQuickCard(
                            professor = professor,
                            onClick = { onNavigateToHorarios(professor.id) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    val cancelTarget = pendingCancelTarget
    if (cancelTarget != null) {
        val eligibility = remember(cancelTarget) {
            ScheduleTimeUtils.evaluateCancellationEligibility(cancelTarget)
        }
        AlertDialog(
            onDismissRequest = { pendingCancelTarget = null },
            title = {
                Text(
                    if (eligibility is CancellationEligibility.Allowed) {
                        "¿Cancelar asesoría?"
                    } else {
                        "Cancelación no permitida"
                    }
                )
            },
            text = {
                Text(
                    when (eligibility) {
                        is CancellationEligibility.Allowed ->
                            "Se cancelará tu asesoría de ${cancelTarget.subject} (${cancelTarget.dayLabel} ${cancelTarget.timeSlot}) y el horario quedará disponible nuevamente."
                        is CancellationEligibility.TooClose -> eligibility.reason
                    }
                )
            },
            confirmButton = {
                if (eligibility is CancellationEligibility.Allowed) {
                    TextButton(
                        onClick = {
                            onCancelAdvisory(cancelTarget)
                            pendingCancelTarget = null
                        }
                    ) {
                        Text("Sí, cancelar", color = SlotOccupiedRed)
                    }
                } else {
                    TextButton(onClick = { pendingCancelTarget = null }) {
                        Text("Entendido")
                    }
                }
            },
            dismissButton = {
                if (eligibility is CancellationEligibility.Allowed) {
                    TextButton(onClick = { pendingCancelTarget = null }) {
                        Text("Mantener")
                    }
                }
            }
        )
    }
}

@Composable
private fun FeaturedAsesoriasCard(
    advisoriesState: UiState<List<AdvisoryRequest>>,
    nextActiveAdvisory: AdvisoryRequest?,
    isDark: Boolean,
    onScheduleClick: () -> Unit,
    onCancelClick: (AdvisoryRequest) -> Unit,
    onViewAllClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("featured_asesorias_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.dashboard_advisories_badge),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (nextActiveAdvisory != null) {
                    val isConfirmed = nextActiveAdvisory.advisoryStatus == AdvisoryStatus.CONFIRMADA
                    val badgeBg = when {
                        isConfirmed -> MaterialTheme.colorScheme.secondaryContainer
                        isDark -> PendingAmberDarkBg
                        else -> PendingAmberSoft
                    }
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = nextActiveAdvisory.displayStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isConfirmed) VerdeUpiicsa else PendingAmber,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (advisoriesState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                is UiState.Error -> {
                    Text(
                        text = advisoriesState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                is UiState.Success -> {
                    if (nextActiveAdvisory != null) {
                        val dateLabel = remember(nextActiveAdvisory.scheduledStartMillis) {
                            ScheduleTimeUtils.formatScheduledDateLabel(nextActiveAdvisory.scheduledStartMillis)
                        }
                        Text(
                            text = stringResource(R.string.dashboard_next_advisory_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = nextActiveAdvisory.subject,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(12.dp))

                        AdvisoryDetailLine(
                            icon = Icons.Filled.Person,
                            label = "Profesor",
                            value = nextActiveAdvisory.professorName
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        AdvisoryDetailLine(
                            icon = Icons.Filled.Schedule,
                            label = "Hora",
                            value = buildString {
                                append(nextActiveAdvisory.dayLabel)
                                if (dateLabel.isNotBlank()) append(" ($dateLabel)")
                                append(" · ${nextActiveAdvisory.timeSlot}")
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        AdvisoryDetailLine(
                            icon = Icons.Filled.LocationOn,
                            label = "Cubículo",
                            value = nextActiveAdvisory.cubiculo
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        AdvisoryDetailLine(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            label = "Tema",
                            value = nextActiveAdvisory.topic
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onScheduleClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VinoIpn,
                                    contentColor = Color.White
                                ),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_new_advisory_btn")
                            ) {
                                Text("Nueva", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onCancelClick(nextActiveAdvisory) },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_cancel_advisory_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Cancel,
                                    contentDescription = null,
                                    tint = SlotOccupiedRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cancelar", color = SlotOccupiedRed, maxLines = 1)
                            }
                            Button(
                                onClick = onViewAllClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Historial", maxLines = 1)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_advisories_1794676181863),
                                contentDescription = "Sin asesorías programadas",
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.dashboard_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.dashboard_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onScheduleClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VinoIpn,
                                contentColor = Color.White
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dashboard_schedule_cta")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.dashboard_schedule_cta))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdvisoryDetailLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SummaryMetricTile(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProfessorQuickCard(
    professor: Professor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("professor_quick_card_${professor.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(
                photoUrl = professor.photoUrl,
                initials = professor.avatarInitials,
                size = 48.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                textStyle = MaterialTheme.typography.titleMedium,
                contentDescription = "Foto de ${professor.name}"
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = professor.subjects.joinToString(" · ").ifBlank { professor.subject },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = professor.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = professor.cubiculo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Ver horarios de ${professor.name}",
                tint = VerdeUpiicsa,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
