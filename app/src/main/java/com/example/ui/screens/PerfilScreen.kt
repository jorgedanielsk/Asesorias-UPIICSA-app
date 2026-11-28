package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.preferences.AppThemeMode
import com.example.data.repository.AsesoriasRepository
import com.example.media.ProfilePhotoHelper
import com.example.ui.components.UserAvatar
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.SlotOccupiedRed
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VinoIpn
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerfilScreen(
    userProfileState: UiState<UserProfile?>,
    userRole: UserRole,
    currentProfessor: Professor?,
    themeMode: AppThemeMode,
    notificationsGranted: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSaveStudentProfile: (
        displayName: String,
        boleta: String,
        carrera: String,
        semestre: String
    ) -> Unit,
    onSaveProfessorProfile: (
        displayName: String,
        academia: String,
        cubiculo: String,
        materias: List<String>
    ) -> Unit,
    onUpdateProfilePhoto: (String?) -> Unit = {},
    onPhotoFeedback: (String) -> Unit = {},
    onSignOut: () -> Unit,
    isSaving: Boolean = false,
    isUpdatingPhoto: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = (userProfileState as? UiState.Success)?.data
    val currentPhotoUrl = profile?.photoUrl.orEmpty()

    var showPhotoOptionsDialog by rememberSaveable { mutableStateOf(false) }
    var showCameraDeniedDialog by rememberSaveable { mutableStateOf(false) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var isProcessingPhoto by remember { mutableStateOf(false) }

    fun processSelectedUri(uri: Uri) {
        scope.launch {
            isProcessingPhoto = true
            val compressed = ProfilePhotoHelper.compressUriToDataUri(context, uri)
            isProcessingPhoto = false
            compressed.fold(
                onSuccess = { dataUri ->
                    onUpdateProfilePhoto(dataUri)
                },
                onFailure = { err ->
                    onPhotoFeedback(err.message ?: "No se pudo procesar la imagen.")
                }
            )
        }
    }

    val pickGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processSelectedUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uriStr = pendingCameraUriString
        pendingCameraUriString = null
        if (success && !uriStr.isNullOrBlank()) {
            processSelectedUri(Uri.parse(uriStr))
        }
    }

    fun launchCameraCapture() {
        try {
            val uri = ProfilePhotoHelper.createTempCameraImageUri(context)
            pendingCameraUriString = uri.toString()
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            pendingCameraUriString = null
            onPhotoFeedback("No se pudo abrir la cámara en este dispositivo.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            showCameraDeniedDialog = true
        }
    }

    fun requestCameraPhoto() {
        if (ProfilePhotoHelper.hasCameraPermission(context)) {
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchGalleryPicker() {
        try {
            pickGalleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            onPhotoFeedback("No se pudo abrir el selector de imágenes.")
        }
    }

    // Shared / Student state (preserved across screen rotation)
    var displayName by rememberSaveable { mutableStateOf("") }
    var boleta by rememberSaveable { mutableStateOf("") }
    var carrera by rememberSaveable { mutableStateOf("") }
    var semestre by rememberSaveable { mutableStateOf("") }

    // Professor-specific state (preserved across screen rotation)
    var numeroEmpleado by rememberSaveable { mutableStateOf("") }
    var academia by rememberSaveable { mutableStateOf("") }
    var cubiculo by rememberSaveable { mutableStateOf("") }
    var newMateriaDraft by rememberSaveable { mutableStateOf("") }
    val materiasList = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf<String>() }

    var lastSyncedProfileKey by rememberSaveable { mutableStateOf<String?>(null) }

    val profileSyncKey = remember(profile) {
        profile?.let {
            listOf(
                it.userId,
                it.updatedAtMillis.toString(),
                it.displayName,
                it.boleta,
                it.carrera,
                it.semestre,
                it.numeroEmpleado,
                it.academia,
                it.cubiculo,
                it.materias.joinToString("|")
            ).joinToString("::")
        }
    }

    LaunchedEffect(profileSyncKey) {
        if (profile != null && profileSyncKey != lastSyncedProfileKey) {
            displayName = profile.displayName
            boleta = profile.boleta
            carrera = profile.carrera
            semestre = profile.semestre
            numeroEmpleado = profile.numeroEmpleado.ifBlank {
                currentProfessor?.employeeNumber.orEmpty()
            }
            academia = profile.academia.ifBlank {
                currentProfessor?.department ?: profile.carrera
            }
            cubiculo = profile.cubiculo.ifBlank {
                currentProfessor?.cubiculo.orEmpty()
            }
            val sourceSubjects = if (profile.materias.isNotEmpty() || profile.updatedAtMillis > 0L) {
                profile.materias
            } else {
                buildList {
                    currentProfessor?.subjects?.let { addAll(it) }
                    currentProfessor?.subject?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            val cleanSubjects = sourceSubjects
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                .distinct()
            materiasList.clear()
            materiasList.addAll(cleanSubjects)
            lastSyncedProfileKey = profileSyncKey
        }
    }

    fun addMateriaFromDraft() {
        val clean = newMateriaDraft.trim()
        if (clean.isNotEmpty() && materiasList.none { it.equals(clean, ignoreCase = true) }) {
            materiasList.add(clean)
            newMateriaDraft = ""
        }
    }

    val initials = remember(displayName) {
        displayName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "IPN" }
    }

    val verifiedEmail = remember(profile) {
        profile?.resolvedEmail.orEmpty()
    }
    val hasVerifiedIpn = AsesoriasRepository.isInstitutionalIpnEmail(verifiedEmail)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = stringResource(
                        if (userRole == UserRole.PROFESOR) R.string.perfil_prof_title else R.string.perfil_title
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Header Summary Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(
                            photoUrl = currentPhotoUrl,
                            initials = initials,
                            size = 60.dp,
                            containerColor = VinoIpn,
                            contentColor = Color.White,
                            textStyle = MaterialTheme.typography.titleLarge,
                            contentDescription = "Foto de perfil de ${displayName.ifBlank { "usuario" }}",
                            showEditBadge = true,
                            isLoading = isUpdatingPhoto || isProcessingPhoto,
                            onClick = {
                                if (!isUpdatingPhoto && !isProcessingPhoto) {
                                    showPhotoOptionsDialog = true
                                }
                            },
                            modifier = Modifier.testTag("perfil_avatar_button")
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName.ifBlank {
                                    if (userRole == UserRole.PROFESOR) "Profesor UPIICSA" else "Alumno UPIICSA"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = verifiedEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = if (hasVerifiedIpn) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = if (hasVerifiedIpn) VerdeUpiicsa else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = when {
                                            userRole == UserRole.PROFESOR -> "Profesor · @ipn.mx"
                                            boleta.isNotBlank() -> "Alumno · Boleta $boleta"
                                            else -> "Alumno UPIICSA"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasVerifiedIpn) VerdeUpiicsa else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic Role-Specific Profile Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (userRole == UserRole.PROFESOR) {
                                "Datos del Profesor UPIICSA"
                            } else {
                                "Datos Académicos UPIICSA"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Nombre completo") },
                            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("perfil_fullname_input")
                        )

                        if (userRole == UserRole.ALUMNO) {
                            OutlinedTextField(
                                value = boleta,
                                onValueChange = { raw ->
                                    boleta = raw.filter { it.isDigit() }.take(10)
                                },
                                label = { Text("Boleta") },
                                placeholder = { Text("2023600000") },
                                leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_boleta_input")
                            )

                            OutlinedTextField(
                                value = verifiedEmail,
                                onValueChange = {},
                                readOnly = true,
                                enabled = false,
                                label = { Text("Correo institucional") },
                                leadingIcon = { Icon(Icons.Outlined.AlternateEmail, contentDescription = null) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Correo institucional bloqueado"
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_locked_email")
                            )

                            OutlinedTextField(
                                value = carrera,
                                onValueChange = { carrera = it },
                                label = { Text("Carrera") },
                                leadingIcon = { Icon(Icons.Filled.School, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_carrera_input")
                            )

                            OutlinedTextField(
                                value = semestre,
                                onValueChange = { semestre = it },
                                label = { Text("Semestre") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_semestre_input")
                            )
                        } else {
                            // PROFESSOR PROFILE VIEW
                            OutlinedTextField(
                                value = numeroEmpleado,
                                onValueChange = {},
                                readOnly = true,
                                enabled = false,
                                label = { Text("Número de empleado") },
                                leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Número de empleado"
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_employee_number")
                            )

                            OutlinedTextField(
                                value = verifiedEmail,
                                onValueChange = {},
                                readOnly = true,
                                enabled = false,
                                label = { Text("Correo institucional (@ipn.mx)") },
                                leadingIcon = { Icon(Icons.Outlined.AlternateEmail, contentDescription = null) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Correo institucional bloqueado"
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_locked_email")
                            )

                            OutlinedTextField(
                                value = academia,
                                onValueChange = { academia = it },
                                label = { Text("Academia") },
                                leadingIcon = { Icon(Icons.Filled.School, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_academia_input")
                            )

                            OutlinedTextField(
                                value = cubiculo,
                                onValueChange = { cubiculo = it },
                                label = { Text("Cubículo asignado (editable)") },
                                placeholder = { Text("Edif. Gobierno · Cubículo 204") },
                                supportingText = {
                                    Text("Puedes actualizar tu cubículo si cambias de ubicación.")
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = null,
                                        tint = VerdeUpiicsa
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_cubiculo_input")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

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
                                    modifier = Modifier.testTag("perfil_materias_list")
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
                                    keyboardActions = KeyboardActions(onDone = { addMateriaFromDraft() }),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("perfil_add_materia_input")
                                )
                                IconButton(
                                    onClick = { addMateriaFromDraft() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VerdeUpiicsa)
                                        .testTag("perfil_add_materia_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Agregar materia",
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                if (userRole == UserRole.ALUMNO) {
                                    onSaveStudentProfile(
                                        displayName,
                                        boleta,
                                        carrera,
                                        semestre
                                    )
                                } else {
                                    addMateriaFromDraft()
                                    onSaveProfessorProfile(
                                        displayName,
                                        academia,
                                        cubiculo,
                                        materiasList.toList()
                                    )
                                }
                            },
                            enabled = !isSaving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VinoIpn,
                                contentColor = Color.White
                            ),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_profile_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Guardando...")
                            } else {
                                Text(stringResource(R.string.perfil_save_button))
                            }
                        }
                    }
                }
            }

            // Appearance Card (Claro / Oscuro / Sistema)
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.DarkMode,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Apariencia de la aplicación",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Selecciona tema claro, oscuro o automático del sistema",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                AppThemeMode.LIGHT to "Claro",
                                AppThemeMode.DARK to "Oscuro",
                                AppThemeMode.SYSTEM to "Sistema"
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = VinoIpn,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("theme_option_${mode.wireValue}")
                                )
                            }
                        }
                    }
                }
            }

            // Push Notifications Status Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (notificationsGranted) {
                                    Icons.Filled.NotificationsActive
                                } else {
                                    Icons.Filled.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (notificationsGranted) VerdeUpiicsa else PendingAmber
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Notificaciones de aprobación",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (notificationsGranted) {
                                        "Alertas activas al aprobar o rechazar solicitudes"
                                    } else {
                                        "Permiso pendiente para avisos en barra de estado"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!notificationsGranted) {
                            TextButton(onClick = onRequestNotificationPermission) {
                                Text("Activar", color = VinoIpn)
                            }
                        }
                    }
                }
            }

            // Sign out button
            item {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = SlotOccupiedRed
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.perfil_sign_out),
                        color = SlotOccupiedRed,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    if (showPhotoOptionsDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoOptionsDialog = false },
            title = {
                Text(
                    text = "Foto de perfil",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (userRole == UserRole.PROFESOR) {
                            "Tu foto será visible para los alumnos al consultar asesores y horarios."
                        } else {
                            "Tu foto de perfil es privada y solo es visible en tu perfil."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    PhotoOptionRow(
                        icon = Icons.Filled.PhotoCamera,
                        iconTint = VerdeUpiicsa,
                        title = "Tomar foto con cámara",
                        subtitle = "Captura una foto nueva con la cámara",
                        onClick = {
                            showPhotoOptionsDialog = false
                            requestCameraPhoto()
                        },
                        modifier = Modifier.testTag("photo_option_camera")
                    )

                    PhotoOptionRow(
                        icon = Icons.Filled.PhotoLibrary,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "Elegir de galería / multimedia",
                        subtitle = "Selecciona una imagen de tu dispositivo",
                        onClick = {
                            showPhotoOptionsDialog = false
                            launchGalleryPicker()
                        },
                        modifier = Modifier.testTag("photo_option_gallery")
                    )

                    PhotoOptionRow(
                        icon = Icons.Filled.DeleteOutline,
                        iconTint = SlotOccupiedRed,
                        title = "Quitar foto (usar iniciales)",
                        subtitle = if (currentPhotoUrl.isNotBlank()) {
                            "Vuelve a mostrar tus iniciales ($initials)"
                        } else {
                            "Actualmente estás usando tus iniciales ($initials)"
                        },
                        enabled = currentPhotoUrl.isNotBlank(),
                        onClick = {
                            showPhotoOptionsDialog = false
                            onUpdateProfilePhoto(null)
                        },
                        modifier = Modifier.testTag("photo_option_remove")
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPhotoOptionsDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showCameraDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showCameraDeniedDialog = false },
            title = {
                Text("Permiso de cámara requerido")
            },
            text = {
                Text(
                    "Se necesita permiso de cámara para tomar tu foto de perfil. Puedes habilitarlo en los ajustes de la aplicación o elegir una imagen desde tu galería sin permisos adicionales."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCameraDeniedDialog = false
                        ProfilePhotoHelper.openAppSettings(context)
                    }
                ) {
                    Text("Abrir ajustes", color = VinoIpn)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showCameraDeniedDialog = false
                            launchGalleryPicker()
                        }
                    ) {
                        Text("Usar galería", color = VerdeUpiicsa)
                    }
                    TextButton(onClick = { showCameraDeniedDialog = false }) {
                        Text("Cerrar")
                    }
                }
            }
        )
    }
}

@Composable
private fun PhotoOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.55f else 0.25f),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.9f else 0.55f)
                )
            }
        }
    }
}
