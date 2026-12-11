package com.lifetrack.app.ui.account

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import com.lifetrack.app.account.userMessage
import com.lifetrack.app.R
import com.lifetrack.app.BuildConfig
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import androidx.credentials.exceptions.NoCredentialException
import android.content.Context
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import org.json.JSONArray
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

private val Purple = Color(0xFF9B50F5)
private val Orange = Color(0xFFFF8A35)
private val Panel = Color(0xFF191520)

/**
 * Requests a Google ID token. The regular Credential Manager sheet is tried first;
 * if no matching credential exists, use the explicit Sign in with Google button flow.
 */
private suspend fun CredentialManager.requestGoogleIdToken(context: Context, serverClientId: String): String {
    val credential = try {
        val googleOption = GetGoogleIdOption.Builder()
            .setServerClientId(serverClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleOption).build()
        getCredential(context, request).credential
    } catch (_: NoCredentialException) {
        val buttonOption = GetSignInWithGoogleOption.Builder(serverClientId).build()
        val buttonRequest = GetCredentialRequest.Builder().addCredentialOption(buttonOption).build()
        getCredential(context, buttonRequest).credential
    }
    check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        "Google no devolvió una credencial compatible."
    }
    return GoogleIdTokenCredential.createFrom(credential.data).idToken
}


@Composable
fun AccountAccessScreen(statusMessage: String? = null, repository: com.lifetrack.app.account.AccountRepository? = null, onGoogleSignIn: suspend (String) -> Unit = {}, onContinue: (String, String, String?, Boolean) -> Unit = { _, _, _, _ -> }) {
    var email by rememberSaveable { mutableStateOf("") }
    // Passwords and one-time codes stay out of Android saved-instance-state snapshots.
    var password by remember { mutableStateOf("") }
    var passwordFocused by rememberSaveable { mutableStateOf(false) }
    var reveal by rememberSaveable { mutableStateOf(false) }
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var authFlow by rememberSaveable { mutableStateOf("none") }
    var authCode by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var flowMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var flowBusy by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF0D0B12)).imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val compact = maxWidth < 400.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 24.dp)
                .widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            // Explicit outcomes take precedence over the password field: otherwise the
            // mascot could remain covering its eyes after a successful/failed login.
            val mascotMood = when {
                flowBusy || statusMessage?.contains("conectando", ignoreCase = true) == true -> MascotMood.LOADING
                statusMessage?.let { message ->
                    message.contains("error", ignoreCase = true) ||
                        message.contains("incorrect", ignoreCase = true) ||
                        message.contains("no se pudo", ignoreCase = true)
                } == true || flowMessage?.startsWith("Error", ignoreCase = true) == true -> MascotMood.ERROR
                statusMessage?.let { message ->
                    message.contains("correct", ignoreCase = true) ||
                        message.contains("bienven", ignoreCase = true) ||
                        message.contains("éxito", ignoreCase = true)
                } == true || flowMessage?.let { message ->
                    message.contains("correctamente", ignoreCase = true) ||
                        message.contains("actualizada", ignoreCase = true)
                } == true -> MascotMood.SUCCESS
                (passwordFocused || password.isNotEmpty()) && !reveal -> MascotMood.PASSWORD
                email.isNotBlank() -> MascotMood.CURIOUS
                else -> MascotMood.WELCOME
            }
            PasswordMascot(mood = mascotMood, emailProgress = email.length, modifier = Modifier.size(if (compact) 116.dp else 132.dp))
            Text("LIFE TRACK", color = Color(0xFFC49AFF), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
            Text(
                if (register) "Tu familia, más cerca." else "Bienvenido de nuevo",
                color = Color.White, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (register) "Crea tu cuenta para empezar a compartir con quienes más importan."
                else "Inicia sesión para continuar con tu círculo.",
                color = Color(0xFFB9B1C4), style = MaterialTheme.typography.bodyMedium
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF17131F),
                shape = RoundedCornerShape(26.dp),
                tonalElevation = 2.dp
            ) {
                Column(Modifier.padding(if (compact) 18.dp else 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (register) "Crear cuenta" else "Acceder a mi cuenta", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (register) OutlinedTextField(
                        value = name, onValueChange = { name = it }, label = { Text("Nombre") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = email, onValueChange = { email = it.trimStart() }, label = { Text("Correo electrónico") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, label = { Text("Contraseña") },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { passwordFocused = it.isFocused }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reveal = !reveal }) {
                                Icon(if (reveal) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Mostrar u ocultar contraseña")
                            }
                        }
                    )
                    Text("Mínimo 10 caracteres.", color = Color(0xFFAAA3B4), style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { onContinue(email.trim(), password, if (register) name.trim() else null, register) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Purple),
                        enabled = email.contains("@") && password.length >= 10 && (!register || name.isNotBlank())
                    ) { Text(if (register) "Crear mi cuenta" else "Iniciar sesión", fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = {
                            if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
                                flowMessage = "Falta configurar GOOGLE_WEB_CLIENT_ID en Gradle."
                            } else {
                                flowBusy = true
                                scope.launch {
                                    try {
                                        val idToken = credentialManager.requestGoogleIdToken(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)
                                        onGoogleSignIn(idToken)
                                    } catch (error: Exception) {
                                        flowMessage = error.userMessage("No se pudo iniciar sesión con Google")
                                    } finally { flowBusy = false }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        enabled = !flowBusy && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) { Text("Continuar con Google", fontWeight = FontWeight.SemiBold) }

                    if (!statusMessage.isNullOrBlank()) {
                        val isAccountConflict = statusMessage.contains("Esta cuenta ya está creada", ignoreCase = true)
                        val isRateLimit = statusMessage.contains("Demasiados intentos", ignoreCase = true)
                        Text(
                            statusMessage,
                            color = when {
                                isAccountConflict -> Color(0xFFFFD180)
                                isRateLimit || statusMessage.startsWith("Error") -> Color(0xFFFF8A80)
                                else -> Color(0xFF9BE7B0)
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (isAccountConflict) {
                            TextButton(
                                onClick = {
                                    if (email.contains("@") && repository != null) {
                                        authFlow = "reset"
                                        flowBusy = true
                                        scope.launch {
                                            try {
                                                repository.requestPasswordReset(email.trim())
                                                flowMessage = "Solicitud enviada. Si el correo del servidor está habilitado, recibirás un código para recuperar la cuenta."
                                            } catch (error: Exception) {
                                                flowMessage = error.userMessage("No se pudo solicitar la recuperación")
                                            } finally {
                                                flowBusy = false
                                            }
                                        }
                                    } else {
                                        flowMessage = "Revisa el correo electrónico para recuperar la cuenta."
                                    }
                                },
                                enabled = !flowBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Recuperar cuenta", color = Orange, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    TextButton(onClick = { register = !register; authFlow = "none"; flowMessage = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (register) "Ya tengo cuenta · Iniciar sesión" else "¿No tienes cuenta? Crear una", color = Orange)
                    }
                    if (!register) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                if (email.contains("@") && repository != null) {
                                    authFlow = "verify"; flowBusy = true
                                    scope.launch { try { repository.requestEmailVerification(email.trim()); flowMessage = "Si la cuenta requiere verificación, recibirás un correo." } catch (e: Exception) { flowMessage = e.userMessage("No se pudo solicitar el código") }; flowBusy = false }
                                } else flowMessage = "Introduce tu correo para solicitar la verificación."
                            }, enabled = !flowBusy) { Text("Verificar correo", color = Color(0xFFC49AFF), style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = {
                                if (email.contains("@") && repository != null) {
                                    authFlow = "reset"; flowBusy = true
                                    scope.launch { try { repository.requestPasswordReset(email.trim()); flowMessage = "Si la cuenta existe, recibirás instrucciones por correo." } catch (e: Exception) { flowMessage = e.userMessage("No se pudo solicitar el código") }; flowBusy = false }
                                } else flowMessage = "Introduce tu correo para recuperar la contraseña."
                            }, enabled = !flowBusy) { Text("¿Olvidaste tu contraseña?", color = Orange, style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (authFlow != "none") {
                        HorizontalDivider(color = Color(0xFF352B43))
                        Text(if (authFlow == "verify") "Verificación de correo" else "Recuperar contraseña", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(authCode, { authCode = it.filter(Char::isDigit).take(6) }, label = { Text("Código de 6 dígitos") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        if (authFlow == "reset") OutlinedTextField(newPassword, { newPassword = it }, label = { Text("Nueva contraseña") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Button(onClick = {
                            val repo = repository
                            if (repo == null) flowMessage = "No hay conexión configurada con el servidor."
                            else { flowBusy = true; scope.launch {
                                try {
                                    if (authFlow == "verify") { repo.confirmEmailVerification(email.trim(), authCode); flowMessage = "Correo verificado correctamente."; authFlow = "none" }
                                    else { repo.confirmPasswordReset(email.trim(), authCode, newPassword); flowMessage = "Contraseña actualizada. Ya puedes iniciar sesión."; authFlow = "none"; password = "" }
                                } catch (e: Exception) { flowMessage = e.userMessage("No se pudo validar el código") }
                                flowBusy = false
                            } }
                        }, enabled = !flowBusy && authCode.length == 6 && (authFlow != "reset" || newPassword.length >= 10), modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
                            Text(if (authFlow == "verify") "Confirmar correo" else "Cambiar contraseña")
                        }
                    }
                    flowMessage?.let { Text(it, color = if (it.startsWith("Error")) Color(0xFFFF8A80) else Color(0xFF9BE7B0), style = MaterialTheme.typography.bodySmall) }
                }
            }
            Text("Tu ubicación se comparte solo según tus permisos y configuración.", color = Color(0xFF81788D), style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun GoogleIdentityLinkButton(onLink: suspend (String) -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val idToken = manager.requestGoogleIdToken(context, BuildConfig.GOOGLE_WEB_CLIENT_ID)
                        onLink(idToken)
                        message = "Cuenta Google vinculada correctamente."
                    } catch (error: Exception) {
                        message = "No se pudo vincular Google: " + (error.message ?: "inténtalo de nuevo")
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Vinculando Google…" else "Vincular cuenta Google")
        }
        message?.let { Text(it, color = if (it.startsWith("No se pudo")) Color(0xFFFF8A80) else Color(0xFF9BE7B0), style = MaterialTheme.typography.bodySmall) }
    }
}

private enum class MascotMood(val drawable: Int, val description: String) {
    WELCOME(R.drawable.mascot_welcome, "Gato mirando al usuario"),
    CURIOUS(R.drawable.mascot_curious, "Gato mirando con curiosidad"),
    PASSWORD(R.drawable.mascot_password, "Gato tapándose los ojos"),
    ERROR(R.drawable.mascot_curious, "Gato reaccionando al mensaje"),
    SUCCESS(R.drawable.mascot_happy, "Gato saludando"),
    LOADING(R.drawable.mascot_sleep, "Gato descansando"),
    MAP(R.drawable.mascot_map, "Gato como marcador del mapa")
}

@Composable
private fun PasswordMascot(mood: MascotMood, emailProgress: Int, modifier: Modifier = Modifier) {
    // Motion is state-driven (no frame polling or always-running animation).
    // Email entry gently shifts the curious pose; password entry animates the
    // already-illustrated covered-eyes pose into place.
    val gazeShift by animateFloatAsState(
        targetValue = if (mood == MascotMood.CURIOUS) ((emailProgress.coerceAtMost(32) / 32f) - 0.5f) * 10f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "mascot_email_gaze"
    )
    val tilt by animateFloatAsState(
        targetValue = when (mood) {
            MascotMood.PASSWORD -> -5f
            MascotMood.SUCCESS -> 4f
            MascotMood.LOADING -> -2f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 260),
        label = "mascot_pose_tilt"
    )
    val scale by animateFloatAsState(
        targetValue = if (mood == MascotMood.PASSWORD) 1.06f else if (mood == MascotMood.SUCCESS) 1.04f else 1f,
        animationSpec = tween(durationMillis = 260),
        label = "mascot_pose_scale"
    )
    // Continuous idle motion animates the illustrated mascot instead of swapping static poses.
    val motion = rememberInfiniteTransition(label = "mascot_idle_motion")
    val bob by motion.animateFloat(0f, -4f, infiniteRepeatable(tween(1050, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mascot_bob")
    val sway by motion.animateFloat(-1.8f, 1.8f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mascot_sway")
    val breathing by motion.animateFloat(1f, 1.018f, infiniteRepeatable(tween(1450, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mascot_breathing")
    AnimatedContent(
        targetState = mood,
        transitionSpec = {
            (fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(240)))
                .togetherWith(fadeOut(animationSpec = tween(130)))
        },
        label = "life_track_mascot_state"
    ) { current ->
        Image(
            painter = painterResource(id = current.drawable),
            contentDescription = current.description,
            modifier = modifier.graphicsLayer {
                translationX = if (current == MascotMood.CURIOUS) gazeShift else 0f
                translationY = bob
                rotationZ = tilt + sway
                scaleX = scale * breathing
                scaleY = scale * breathing
            },
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
fun CircleAndSafetyPanel(repository: com.lifetrack.app.account.AccountRepository? = null, latestLatitude: Double? = null, latestLongitude: Double? = null) {
    var circleName by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable { mutableStateOf("") }
    var circles by remember { mutableStateOf(JSONArray()) }
    var selectedCircleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var members by remember { mutableStateOf(JSONArray()) }
    var currentRole by rememberSaveable { mutableStateOf<String?>(null) }
    var sosConfirm by remember { mutableStateOf(false) }
    var deleteCircleConfirm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var circleBusy by rememberSaveable { mutableStateOf(false) }
    var inviteBusy by rememberSaveable { mutableStateOf(false) }
    var sosEvents by remember { mutableStateOf(JSONArray()) }
    val scope = rememberCoroutineScope()

    fun refreshMembers(circleId: Long) {
        scope.launch {
            try { members = repository?.listMembers(circleId) ?: JSONArray() }
            catch (e: Exception) { message = "Error: ${e.message ?: "No se pudieron cargar los miembros"}" }
        }
    }

    fun refreshCircles() {
        scope.launch {
            try {
                val refreshed = repository?.circles() ?: JSONArray()
                circles = refreshed
                val selected = selectedCircleId?.let { id ->
                    (0 until refreshed.length()).mapNotNull { refreshed.optJSONObject(it) }
                        .firstOrNull { it.optLong("id") == id }
                } ?: refreshed.optJSONObject(0)
                selectedCircleId = selected?.optLong("id")?.takeIf { it > 0L }
                if (selected != null) {
                    val id = selected.optLong("id")
                    sharing = selected.optBoolean("sharing_enabled", false)
                    currentRole = selected.optString("role")
                    members = repository?.listMembers(id) ?: JSONArray()
                    sosEvents = runCatching { repository?.listSos(id) ?: JSONArray() }.getOrDefault(JSONArray())
                } else {
                    sharing = false
                    currentRole = null
                    members = JSONArray()
                    sosEvents = JSONArray()
                }
            } catch (e: Exception) {
                message = "Error al cargar círculos: " + (e.message ?: "comprueba la conexión con Life Track")
            }
        }
    }
    LaunchedEffect(repository) { if (repository != null) refreshCircles() }

    Column(Modifier.fillMaxSize().background(Color(0xFF0D0B12)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Círculos y seguridad", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Mis círculos", color=Color.White, style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(circleName, { circleName=it }, label={Text("Nombre del círculo")}, modifier=Modifier.fillMaxWidth(), singleLine=true)
                Button(
                    onClick = {
                        circleBusy = true
                        scope.launch {
                            try {
                                val created = repository?.createCircle(circleName.trim()) ?: error("Inicia sesión primero")
                                val id = created.getLong("id")
                                check(id > 0L) { "El servidor no devolvió un ID de círculo válido." }
                                selectedCircleId = id
                                circleName = ""
                                message = "Círculo creado y guardado. Ya puedes generar una invitación."
                                refreshCircles()
                            } catch (e: Exception) {
                                message = "No se pudo crear el círculo: " + (e.message ?: "comprueba la conexión")
                            } finally {
                                circleBusy = false
                            }
                        }
                    },
                    enabled = repository != null && !circleBusy && circleName.trim().length >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = Purple),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (circleBusy) "Creando círculo…" else "＋ Crear mi círculo")
                }
                OutlinedTextField(inviteCode, { inviteCode=it }, label={Text("Código de invitación")}, modifier=Modifier.fillMaxWidth(), singleLine=true)
                OutlinedButton(onClick={
                    scope.launch {
                        try {
                            val joined = repository?.joinCircle(inviteCode.trim()) ?: error("Inicia sesión primero")
                            selectedCircleId = joined.optLong("circle_id").takeIf { it > 0L }
                            inviteCode = ""
                            message = "Te uniste al círculo. Ya puedes ver a sus integrantes."
                            refreshCircles()
                        } catch (e: Exception) { message = "Error: ${e.message ?: "No se pudo unir"}" }
                    }
                }, enabled=repository != null && inviteCode.trim().length >= 8) { Text("Unirme con invitación") }
                if (circles.length() > 0) {
                    Text("Círculos disponibles", color=Color.White)
                    for (i in 0 until circles.length()) {
                        val item = circles.optJSONObject(i) ?: continue
                        val id = item.optLong("id")
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            RadioButton(selected=selectedCircleId==id, onClick={
                                selectedCircleId=id
                                sharing=item.optBoolean("sharing_enabled", false)
                                currentRole=item.optString("role")
                                refreshMembers(id)
                                scope.launch { runCatching { sosEvents = repository?.listSos(id) ?: JSONArray() } }
                            })
                            Text(item.optString("name"), color=Color.White)
                            Spacer(Modifier.weight(1f))
                            Text(item.optString("role"), color=Color.LightGray, style=MaterialTheme.typography.labelSmall)
                        }
                    }
                                        OutlinedButton(
                        onClick = {
                            inviteBusy = true
                            scope.launch {
                                try {
                                    val invite = repository?.createInvite(selectedCircleId ?: error("Selecciona un círculo"))
                                        ?: error("Inicia sesión")
                                    message = "Código de invitación: " + invite.optString("code")
                                } catch (e: Exception) {
                                    message = "No se pudo crear la invitación: " + (e.message ?: "inténtalo de nuevo")
                                } finally {
                                    inviteBusy = false
                                }
                            }
                        },
                        enabled = repository != null && selectedCircleId != null && !inviteBusy
                    ) {
                        Text(if (inviteBusy) "Generando código…" else "Crear código de invitación")
                    }
                    if (selectedCircleId != null) {
                        Spacer(Modifier.height(4.dp))
                        Text("Miembros", color=Color.White, style=MaterialTheme.typography.titleSmall)
                        for (i in 0 until members.length()) {
                            val member = members.optJSONObject(i) ?: continue
                            val memberId = member.optLong("user_id")
                            val memberRole = member.optString("role", "member")
                            Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF211B29)), shape=RoundedCornerShape(14.dp)) {
                                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(member.optString("display_name", "Integrante"), color=Color.White, fontWeight=FontWeight.SemiBold)
                                        Text("$memberRole · ${if (member.optBoolean("sharing_enabled", false)) "ubicación compartida" else "ubicación pausada"}", color=Color.LightGray, style=MaterialTheme.typography.bodySmall)
                                    }
                                    if (currentRole in listOf("owner", "admin") && memberRole != "owner") {
                                        TextButton(onClick={
                                            scope.launch {
                                                try {
                                                    repository?.removeMember(selectedCircleId ?: error("Selecciona un círculo"), memberId)
                                                    message = "Miembro retirado del círculo."
                                                    refreshMembers(selectedCircleId!!)
                                                } catch (e: Exception) { message = "Error: ${e.message ?: "No se pudo retirar al miembro"}" }
                                            }
                                        }) { Text("Retirar", color=Color(0xFFFF8A80)) }
                                    }
                                }
                            }
                        }
                        if (currentRole != "owner") {
                            OutlinedButton(onClick={
                                scope.launch {
                                    try {
                                        repository?.leaveCircle(selectedCircleId ?: error("Selecciona un círculo"))
                                        message = "Saliste del círculo."
                                        selectedCircleId = null
                                        members = JSONArray()
                                        refreshCircles()
                                    } catch (e: Exception) { message = "Error: ${e.message ?: "No se pudo salir del círculo"}" }
                                }
                            }) { Text("Salir del círculo") }
                        } else {
                            OutlinedButton(onClick={ deleteCircleConfirm=true }) { Text("Eliminar círculo", color=Color(0xFFFF8A80)) }
                        }
                    }
                }
            }
        }
        Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Compartir mi ubicación", color=Color.White)
                    Text("Se aplica al círculo seleccionado y puedes pausarlo cuando quieras", color=Color.LightGray, style=MaterialTheme.typography.bodySmall)
                }
                Switch(checked=sharing,onCheckedChange={enabled ->
                    val circleId=selectedCircleId
                    if (circleId == null || repository == null) message="Inicia sesión y selecciona un círculo."
                    else scope.launch {
                        try { repository.setSharing(circleId, enabled); sharing=enabled; message=if(enabled) "Ubicación compartida activada." else "Ubicación compartida pausada." }
                        catch(e:Exception) { message="Error: ${e.message ?: "No se pudo cambiar la privacidad"}" }
                    }
                }, enabled=selectedCircleId!=null && repository!=null)
            }
        }
        Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Emergencia SOS", color=Color.White, style=MaterialTheme.typography.titleMedium)
                Text("La alerta se guarda en el servidor y se envía a los integrantes del círculo. Las notificaciones push dependen de que Firebase y los permisos del dispositivo estén configurados; confirma siempre la recepción por otro medio si es una emergencia.", color=Color.LightGray)
                Button(onClick={sosConfirm=true}, enabled=selectedCircleId!=null && repository!=null, colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF35151D)), modifier=Modifier.fillMaxWidth()) { Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) { Icon(Icons.Default.Warning, "SOS", tint=Color(0xFFFF3B45)); Text("Enviar alerta SOS", color=Color.White) } }
            }
        }
        if (deleteCircleConfirm) AlertDialog(
            onDismissRequest={deleteCircleConfirm=false},
            title={Text("¿Eliminar este círculo?")},
            text={Text("Se borrarán el círculo, sus miembros, invitaciones y alertas SOS para todos los integrantes. Esta acción no se puede deshacer.")},
            confirmButton={TextButton(onClick={
                deleteCircleConfirm=false
                val circleId = selectedCircleId
                scope.launch {
                    try {
                        repository?.deleteCircle(circleId ?: error("Selecciona un círculo"))
                        message="Círculo eliminado."
                        selectedCircleId=null; members=JSONArray(); sosEvents=JSONArray()
                        refreshCircles()
                    } catch(e:Exception) { message="Error: ${e.userMessage("No se pudo eliminar el círculo")}" }
                }
            }) { Text("Eliminar", color=Color(0xFFFF8A80)) }},
            dismissButton={TextButton(onClick={deleteCircleConfirm=false}) { Text("Cancelar") }}
        )
        if (sosConfirm) AlertDialog(
            onDismissRequest={sosConfirm=false},
            title={Text("¿Enviar alerta SOS?")},
            text={Text("Se registrará una emergencia con la última ubicación disponible para el círculo seleccionado. Los miembros conectados pueden verla en tiempo real. La notificación push requiere Firebase y permisos activos; el servidor reintentará si no recibe confirmación de la aplicación, pero no sustituye llamar a emergencias.")},
            confirmButton={TextButton(onClick={
                sosConfirm=false
                scope.launch {
                    try {
                        val result = repository?.sendSos(selectedCircleId, latestLatitude, latestLongitude, "Necesito ayuda")
                        message = when {
                            result == null -> "No se pudo confirmar el envío de la alerta SOS."
                            result.optBoolean("pending_delivery", false) ->
                                "SOS guardada en este teléfono. Se enviará al recuperar conexión; si estás en peligro inmediato, contacta a emergencias."
                            else -> "Alerta SOS registrada en el servidor."
                        }
                    } catch(e:Exception) { message="Error: ${e.message ?: "No se pudo enviar la alerta"}" }
                }
            }) { Text("Enviar SOS") }},
            dismissButton={TextButton(onClick={sosConfirm=false}) { Text("Cancelar") }}
        )
        if (selectedCircleId != null && sosEvents.length() > 0) {
            Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Alertas SOS recientes", color=Color.White, style=MaterialTheme.typography.titleMedium)
                    for (i in 0 until minOf(sosEvents.length(), 5)) {
                        val event = sosEvents.optJSONObject(i) ?: continue
                        val status = event.optString("status", "active")
                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("🚨 ${event.optString("display_name", "Integrante")}", color=Color.White, fontWeight=FontWeight.SemiBold)
                                Text("${event.optString("message", "Necesito ayuda")} · $status", color=Color.LightGray, style=MaterialTheme.typography.bodySmall)
                            }
                            if (status == "active" && (event.optLong("user_id") == 0L || currentRole in listOf("owner", "admin"))) {
                                TextButton(onClick={
                                    scope.launch {
                                        try { repository?.resolveSos(event.optLong("id"), "resolved"); sosEvents = repository?.listSos(selectedCircleId!!) ?: JSONArray(); message = "Alerta SOS resuelta." }
                                        catch(e:Exception) { message = "Error: ${e.message ?: "No se pudo resolver la alerta"}" }
                                    }
                                }) { Text("Resolver") }
                            }
                        }
                    }
                }
            }
        }
        if (!message.isNullOrBlank()) Text(message!!, color=if(message!!.startsWith("Error")) Color(0xFFFF8A80) else Color(0xFF9BE7B0), style=MaterialTheme.typography.bodySmall)
    }
}
