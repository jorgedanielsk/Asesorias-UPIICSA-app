package com.example.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.UserRole
import com.example.data.repository.AsesoriasRepository
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberDarkBg
import com.example.ui.theme.PendingAmberSoft
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VinoIpn
import com.example.ui.theme.VinoIpnDark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    isLoading: Boolean,
    authError: String?,
    isOffline: Boolean = false,
    onClearAuthError: () -> Unit,
    onToggleTheme: () -> Unit,
    onLoginStudent: (boleta: String, password: String) -> Unit,
    onLoginProfessor: (email: String, password: String) -> Unit,
    onRegisterStudent: (
        fullName: String,
        boleta: String,
        email: String,
        carrera: String,
        semestre: String,
        password: String
    ) -> Unit,
    onRegisterProfessor: (
        fullName: String,
        numeroEmpleado: String,
        email: String,
        academia: String,
        cubiculo: String,
        materias: List<String>,
        password: String
    ) -> Unit
) {
    val isDark = LocalIsDarkTheme.current

    var authMode by rememberSaveable { mutableStateOf(AuthMode.LOGIN) }
    var selectedRole by rememberSaveable { mutableStateOf(UserRole.ALUMNO) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var localValidationError by rememberSaveable { mutableStateOf<String?>(null) }

    // Shared & Role-specific form fields
    var boletaInput by rememberSaveable { mutableStateOf("") }
    var emailInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by rememberSaveable { mutableStateOf("") }

    // Registration extra fields
    var fullNameInput by rememberSaveable { mutableStateOf("") }
    var carreraInput by rememberSaveable { mutableStateOf("") }
    var semestreInput by rememberSaveable { mutableStateOf("") }
    var numeroEmpleadoInput by rememberSaveable { mutableStateOf("") }
    var academiaInput by rememberSaveable { mutableStateOf("") }
    var cubiculoInput by rememberSaveable { mutableStateOf("") }
    var materiaDraft by rememberSaveable { mutableStateOf("") }
    val materiasList = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf<String>() }

    val activeError = localValidationError ?: authError

    fun clearErrors() {
        localValidationError = null
        onClearAuthError()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Institutional Hero Banner (UPIICSA building with subtle dark-guinda overlay)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_upiicsa_edificio_fondo),
                        contentDescription = "Edificio UPIICSA",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        VinoIpnDark.copy(alpha = 0.66f),
                                        VinoIpn.copy(alpha = 0.84f)
                                    )
                                )
                            )
                    )

                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(12.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.28f))
                        .testTag("login_theme_toggle")
                ) {
                    Icon(
                        imageVector = if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = if (isDark) "Cambiar a tema claro" else "Cambiar a tema oscuro",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.login_subtitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.login_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "UPIICSA · Acceso Institucional",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            // Overlapping Auth Card
            Card(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .offset(y = (-24).dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedVisibility(visible = isOffline) {
                        Surface(
                            color = if (isDark) PendingAmberDarkBg else PendingAmberSoft,
                            border = BorderStroke(1.dp, PendingAmber.copy(alpha = 0.45f)),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_offline_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudOff,
                                    contentDescription = "Sin conexión",
                                    tint = PendingAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Modo Offline · Sin conexión a internet. Si ya iniciaste sesión antes, puedes acceder con tus datos guardados.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PendingAmber
                                )
                            }
                        }
                    }

                    // Login / Register Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = authMode == AuthMode.LOGIN,
                            onClick = {
                                authMode = AuthMode.LOGIN
                                clearErrors()
                            },
                            label = { Text("Iniciar sesión") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VinoIpn,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("auth_mode_login")
                        )
                        FilterChip(
                            selected = authMode == AuthMode.REGISTER,
                            onClick = {
                                authMode = AuthMode.REGISTER
                                clearErrors()
                            },
                            label = { Text("Registrarse") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VinoIpn,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("auth_mode_register")
                        )
                    }

                    // Role Selector: Alumno vs Profesor
                    Text(
                        text = "Selecciona tu perfil",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedRole == UserRole.ALUMNO,
                            onClick = {
                                selectedRole = UserRole.ALUMNO
                                clearErrors()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Alumno") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VerdeUpiicsa,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("role_chip_alumno")
                        )
                        FilterChip(
                            selected = selectedRole == UserRole.PROFESOR,
                            onClick = {
                                selectedRole = UserRole.PROFESOR
                                clearErrors()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Badge,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Profesor") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VerdeUpiicsa,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("role_chip_profesor")
                        )
                    }

                    if (authMode == AuthMode.LOGIN) {
                        if (selectedRole == UserRole.ALUMNO) {
                            // Alumno Login: Boleta (10 digits) + Password
                            val boletaValid = AsesoriasRepository.isValidBoleta(boletaInput)
                            OutlinedTextField(
                                value = boletaInput,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }.take(10)
                                    boletaInput = digits
                                    clearErrors()
                                },
                                label = { Text("Número de Boleta (10 dígitos)") },
                                placeholder = { Text("2023600123") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Badge,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingIcon = {
                                    if (boletaValid) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Boleta válida",
                                            tint = VerdeUpiicsa
                                        )
                                    }
                                },
                                supportingText = {
                                    Text("${boletaInput.length}/10 dígitos requeridos")
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    focusedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_boleta_input")
                            )
                        } else {
                            // Profesor Login: Institutional email @ipn.mx + Password
                            val teacherEmailValid = AsesoriasRepository.isTeacherEmail(emailInput)
                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = {
                                    emailInput = it
                                    clearErrors()
                                },
                                label = { Text("Correo Institucional (@ipn.mx)") },
                                placeholder = { Text("docente@ipn.mx") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.AlternateEmail,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingIcon = {
                                    if (teacherEmailValid) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Correo @ipn.mx válido",
                                            tint = VerdeUpiicsa
                                        )
                                    }
                                },
                                supportingText = {
                                    Text(
                                        text = if (emailInput.isNotBlank() && !teacherEmailValid) {
                                            "Debe terminar exactamente en @ipn.mx"
                                        } else {
                                            "Exclusivo para docentes con cuenta @ipn.mx"
                                        },
                                        color = if (emailInput.isNotBlank() && !teacherEmailValid) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                },
                                isError = emailInput.isNotBlank() && !teacherEmailValid,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                shape = MaterialTheme.shapes.small,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    focusedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_professor_email_input")
                            )
                        }

                        PasswordField(
                            value = passwordInput,
                            onValueChange = {
                                passwordInput = it
                                clearErrors()
                            },
                            passwordVisible = passwordVisible,
                            onToggleVisibility = { passwordVisible = !passwordVisible },
                            testTag = "login_password_input"
                        )
                    } else {
                        // REGISTER MODE
                        OutlinedTextField(
                            value = fullNameInput,
                            onValueChange = {
                                fullNameInput = it
                                clearErrors()
                            },
                            label = { Text("Nombre completo") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_fullname_input")
                        )

                        if (selectedRole == UserRole.ALUMNO) {
                            OutlinedTextField(
                                value = boletaInput,
                                onValueChange = { raw ->
                                    boletaInput = raw.filter { it.isDigit() }.take(10)
                                    clearErrors()
                                },
                                label = { Text("Número de Boleta (10 dígitos)") },
                                placeholder = { Text("2023600123") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Badge,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                supportingText = { Text("${boletaInput.length}/10 dígitos") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_boleta_input")
                            )

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = {
                                    emailInput = it
                                    clearErrors()
                                },
                                label = { Text("Correo institucional") },
                                placeholder = { Text("usuario@alumno.ipn.mx") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.AlternateEmail,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_student_email_input")
                            )

                            OutlinedTextField(
                                value = carreraInput,
                                onValueChange = {
                                    carreraInput = it
                                    clearErrors()
                                },
                                label = { Text("Carrera") },
                                placeholder = { Text("Ingeniería en Informática") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.School,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_carrera_input")
                            )

                            OutlinedTextField(
                                value = semestreInput,
                                onValueChange = { raw ->
                                    semestreInput = raw.filter { it.isDigit() }.take(2)
                                    clearErrors()
                                },
                                label = { Text("Semestre") },
                                placeholder = { Text("4") },
                                supportingText = { Text("Número de semestre (1 a 12)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_semestre_input")
                            )
                        } else {
                            OutlinedTextField(
                                value = numeroEmpleadoInput,
                                onValueChange = {
                                    numeroEmpleadoInput = it
                                    clearErrors()
                                },
                                label = { Text("Número de empleado") },
                                placeholder = { Text("EMP-45012") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Badge,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_employee_input")
                            )

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = {
                                    emailInput = it
                                    clearErrors()
                                },
                                label = { Text("Correo institucional (@ipn.mx)") },
                                placeholder = { Text("docente@ipn.mx") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.AlternateEmail,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_professor_email_input")
                            )

                            OutlinedTextField(
                                value = academiaInput,
                                onValueChange = {
                                    academiaInput = it
                                    clearErrors()
                                },
                                label = { Text("Academia") },
                                placeholder = { Text("Academia de Computación") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.School,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_academia_input")
                            )

                            OutlinedTextField(
                                value = cubiculoInput,
                                onValueChange = {
                                    cubiculoInput = it
                                    clearErrors()
                                },
                                label = { Text("Cubículo asignado") },
                                placeholder = { Text("Edif. Gobierno · Cubículo 204") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_cubiculo_input")
                            )

                            // Optional subjects list for professor registration
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = materiaDraft,
                                    onValueChange = { materiaDraft = it },
                                    label = { Text("Materia que imparte") },
                                    placeholder = { Text("Ej. Estructuras de Datos") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        val clean = materiaDraft.trim()
                                        if (clean.isNotEmpty() && clean !in materiasList) {
                                            materiasList.add(clean)
                                            materiaDraft = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VerdeUpiicsa)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Agregar materia",
                                        tint = Color.White
                                    )
                                }
                            }
                            if (materiasList.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        PasswordField(
                            value = passwordInput,
                            onValueChange = {
                                passwordInput = it
                                clearErrors()
                            },
                            passwordVisible = passwordVisible,
                            onToggleVisibility = { passwordVisible = !passwordVisible },
                            helperText = "Mínimo 6 caracteres",
                            testTag = "register_password_input"
                        )
                    }

                    AnimatedVisibility(visible = activeError != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = activeError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            clearErrors()
                            if (authMode == AuthMode.LOGIN) {
                                if (selectedRole == UserRole.ALUMNO) {
                                    if (!AsesoriasRepository.isValidBoleta(boletaInput)) {
                                        localValidationError = "Ingresa un número de boleta válido de 10 dígitos."
                                        return@Button
                                    }
                                    if (passwordInput.isBlank()) {
                                        localValidationError = "Ingresa tu contraseña."
                                        return@Button
                                    }
                                    onLoginStudent(boletaInput.trim(), passwordInput)
                                } else {
                                    if (!AsesoriasRepository.isTeacherEmail(emailInput)) {
                                        localValidationError = "Ingresa un correo institucional terminado en @ipn.mx."
                                        return@Button
                                    }
                                    if (passwordInput.isBlank()) {
                                        localValidationError = "Ingresa tu contraseña."
                                        return@Button
                                    }
                                    onLoginProfessor(emailInput.trim().lowercase(), passwordInput)
                                }
                            } else {
                                if (selectedRole == UserRole.ALUMNO) {
                                    when {
                                        fullNameInput.trim().length < 3 ->
                                            localValidationError = "Ingresa tu nombre completo."
                                        !AsesoriasRepository.isValidBoleta(boletaInput) ->
                                            localValidationError = "La boleta debe tener exactamente 10 dígitos."
                                        !AsesoriasRepository.isInstitutionalIpnEmail(emailInput) ->
                                            localValidationError = "Ingresa un correo institucional (@alumno.ipn.mx o @ipn.mx)."
                                        carreraInput.trim().length < 3 ->
                                            localValidationError = "Ingresa tu carrera."
                                        semestreInput.toIntOrNull()?.let { it !in 1..12 } ?: true ->
                                            localValidationError = "Ingresa un semestre numérico válido (1 a 12)."
                                        passwordInput.length < 6 ->
                                            localValidationError = "La contraseña debe tener al menos 6 caracteres."
                                        else -> onRegisterStudent(
                                            fullNameInput.trim(),
                                            boletaInput.trim(),
                                            emailInput.trim().lowercase(),
                                            carreraInput.trim(),
                                            semestreInput.trim(),
                                            passwordInput
                                        )
                                    }
                                } else {
                                    val pendingSubject = materiaDraft.trim()
                                    val finalSubjects = (materiasList.toList() + listOfNotNull(
                                        pendingSubject.takeIf { it.isNotBlank() }
                                    )).distinct()
                                    when {
                                        fullNameInput.trim().length < 3 ->
                                            localValidationError = "Ingresa tu nombre completo."
                                        numeroEmpleadoInput.trim().length < 3 ->
                                            localValidationError = "Ingresa tu número de empleado."
                                        !AsesoriasRepository.isTeacherEmail(emailInput) ->
                                            localValidationError = "El correo del profesor debe terminar en @ipn.mx."
                                        academiaInput.trim().length < 3 ->
                                            localValidationError = "Ingresa tu academia."
                                        cubiculoInput.trim().length < 2 ->
                                            localValidationError = "Ingresa tu cubículo asignado."
                                        passwordInput.length < 6 ->
                                            localValidationError = "La contraseña debe tener al menos 6 caracteres."
                                        else -> onRegisterProfessor(
                                            fullNameInput.trim(),
                                            numeroEmpleadoInput.trim(),
                                            emailInput.trim().lowercase(),
                                            academiaInput.trim(),
                                            cubiculoInput.trim(),
                                            finalSubjects,
                                            passwordInput
                                        )
                                    }
                                }
                            }
                        },
                        enabled = !isLoading,
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VinoIpn,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("auth_submit_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Validando con servidor...")
                        } else {
                            Text(
                                text = when {
                                    authMode == AuthMode.LOGIN && selectedRole == UserRole.ALUMNO ->
                                        "Iniciar sesión (Alumno)"
                                    authMode == AuthMode.LOGIN && selectedRole == UserRole.PROFESOR ->
                                        "Iniciar sesión (Profesor)"
                                    selectedRole == UserRole.ALUMNO ->
                                        "Registrar Alumno"
                                    else ->
                                        "Registrar Profesor"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            }

            // Bottom centered compact circular UPIICSA logo
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 18.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("login_upiicsa_logo"),
                    shape = CircleShape,
                    color = Color.White,
                    shadowElevation = 3.dp
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_upiicsa_logo),
                        contentDescription = "Logo UPIICSA",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    passwordVisible: Boolean,
    onToggleVisibility: () -> Unit,
    helperText: String? = null,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Contraseña") },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailingIcon = {
            IconButton(onClick = onToggleVisibility) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (passwordVisible) "Ocultar contraseña" else "Mostrar contraseña"
                )
            }
        },
        supportingText = helperText?.let { text -> { Text(text) } },
        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            focusedLabelColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}
