package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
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
import androidx.compose.runtime.remember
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
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.SlotStatus
import com.example.data.model.UserProfile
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
fun ProfessorDashboardScreen(
    userProfileState: UiState<UserProfile?>,
    professor: Professor?,
    advisoriesState: UiState<List<AdvisoryRequest>>,
    ownSlotsState: UiState<List<ScheduleSlot>>,
    onToggleQuickTheme: () -> Unit,
    onRespondAdvisory: (AdvisoryRequest, Boolean) -> Unit,
    onNavigateToHorarios: () -> Unit,
    onNavigateToHistorial: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val profile = (userProfileState as? UiState.Success)?.data
    val displayName = professor?.name?.ifBlank { null }
        ?: profile?.displayName?.ifBlank { null }
        ?: "Profesor"

    val advisories = (advisoriesState as? UiState.Success)?.data.orEmpty()
    val pendingList = remember(advisories) {
        advisories.filter { it.advisoryStatus == AdvisoryStatus.PENDIENTE }
    }
    val confirmedList = remember(advisories) {
        advisories.filter { it.advisoryStatus == AdvisoryStatus.CONFIRMADA }
    }
    val featuredAdvisory = remember(pendingList, confirmedList) {
        pendingList.firstOrNull() ?: confirmedList.firstOrNull()
    }
    val slots = (ownSlotsState as? UiState.Success)?.data.orEmpty()
    val availableSlotCount = remember(slots) {
        slots.count { it.slotStatus == SlotStatus.DISPONIBLE }
    }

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
            // Institutional Vino IPN Header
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
                                text = stringResource(R.string.dashboard_greeting, displayName),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "UPIICSA · Panel del Profesor",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = VerdeUpiicsa,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "Maestro @ipn.mx",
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
                                    .testTag("prof_quick_theme_toggle")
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

            // Prominent "Asesorías" Card
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("prof_featured_card"),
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
                                            text = "Asesorías",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                if (featuredAdvisory != null) {
                                    val isConfirmed = featuredAdvisory.advisoryStatus == AdvisoryStatus.CONFIRMADA
                                    val badgeBg = when {
                                        isConfirmed -> MaterialTheme.colorScheme.secondaryContainer
                                        isDark -> PendingAmberDarkBg
                                        else -> PendingAmberSoft
                                    }
                                    Surface(color = badgeBg, shape = RoundedCornerShape(50)) {
                                        Text(
                                            text = featuredAdvisory.displayStatus,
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
                                            .height(100.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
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
                                    if (featuredAdvisory != null) {
                                        Text(
                                            text = if (featuredAdvisory.advisoryStatus == AdvisoryStatus.PENDIENTE) {
                                                "Solicitud pendiente de respuesta"
                                            } else {
                                                "Próxima asesoría confirmada"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = featuredAdvisory.subject,
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                                        Spacer(modifier = Modifier.height(10.dp))

                                        val studentInfo = listOf(featuredAdvisory.studentName, featuredAdvisory.studentCarrera)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                        ProfDetailRow(Icons.Filled.Person, "Alumno", studentInfo)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        ProfDetailRow(
                                            Icons.Filled.Schedule,
                                            "Horario",
                                            "${featuredAdvisory.dayLabel} · ${featuredAdvisory.timeSlot}"
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        ProfDetailRow(
                                            Icons.AutoMirrored.Filled.MenuBook,
                                            "Motivo / duda",
                                            featuredAdvisory.topic
                                        )

                                        Spacer(modifier = Modifier.height(16.dp))
                                        if (featuredAdvisory.advisoryStatus == AdvisoryStatus.PENDIENTE) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = { onRespondAdvisory(featuredAdvisory, false) },
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Cancel,
                                                        contentDescription = null,
                                                        tint = SlotOccupiedRed,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Rechazar", color = SlotOccupiedRed)
                                                }
                                                Button(
                                                    onClick = { onRespondAdvisory(featuredAdvisory, true) },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = VerdeUpiicsa,
                                                        contentColor = Color.White
                                                    ),
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Aceptar")
                                                }
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Button(
                                                    onClick = onNavigateToHorarios,
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = VinoIpn,
                                                        contentColor = Color.White
                                                    ),
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                ) {
                                                    Text("Mi horario")
                                                }
                                                OutlinedButton(
                                                    onClick = onNavigateToHistorial,
                                                    shape = MaterialTheme.shapes.small,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                ) {
                                                    Text("Solicitudes")
                                                }
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.img_empty_advisories_1794676181863),
                                                contentDescription = "Sin solicitudes pendientes",
                                                modifier = Modifier
                                                    .size(92.dp)
                                                    .clip(MaterialTheme.shapes.medium),
                                                contentScale = ContentScale.Crop
                                            )
                                            Spacer(modifier = Modifier.width(14.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Sin solicitudes activas",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = "Configura o actualiza tus bloques disponibles de lunes a viernes para recibir alumnos.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Button(
                                            onClick = onNavigateToHorarios,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = VinoIpn,
                                                contentColor = Color.White
                                            ),
                                            shape = MaterialTheme.shapes.small,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CalendarMonth,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Subir / Editar mi horario")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Metrics Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfMetricTile(
                        label = "Pendientes",
                        count = pendingList.size,
                        accent = PendingAmber,
                        modifier = Modifier.weight(1f)
                    )
                    ProfMetricTile(
                        label = "Agendadas",
                        count = confirmedList.size,
                        accent = VerdeUpiicsa,
                        modifier = Modifier.weight(1f)
                    )
                    ProfMetricTile(
                        label = "Libres",
                        count = availableSlotCount,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            // Pending Requests Quick List
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Solicitudes por aprobar",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = onNavigateToHistorial) {
                        Text("Ver historial", color = VerdeUpiicsa)
                    }
                }
            }

            if (pendingList.isEmpty()) {
                item {
                    Text(
                        text = "No tienes solicitudes pendientes en este momento.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            } else {
                items(pendingList.take(5), key = { it.id }) { adv ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = adv.studentName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${adv.dayLabel} · ${adv.timeSlot}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { onRespondAdvisory(adv, false) },
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Text("Rechazar", color = SlotOccupiedRed, style = MaterialTheme.typography.labelMedium)
                                    }
                                    Button(
                                        onClick = { onRespondAdvisory(adv, true) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VerdeUpiicsa,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Text("Aceptar", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Duda: ${adv.topic}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfDetailRow(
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
private fun ProfMetricTile(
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
