package com.lifetrack.app.ui.account

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lifetrack.app.R
import com.lifetrack.app.account.AccountRepository
import com.lifetrack.app.account.userMessage
import com.lifetrack.app.data.SyncOperationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PrivacyPurple = Color(0xFF9B50F5)
private val PrivacyPanel = Color(0xFF191520)
private val PrivacyDanger = Color(0xFFB83242)
private val PrivacyDangerText = Color(0xFFFF8A80)

/**
 * Cuenta, privacidad y estado de sincronización:
 * sesión, exportar datos, cerrar sesión, eliminar cuenta, política de privacidad
 * y revisión/reintento de las operaciones de sincronización que el servidor rechazó.
 *
 * @param onSignedOut se invoca tras cerrar sesión o eliminar la cuenta, con el mensaje a mostrar en la pantalla de acceso.
 */
@Composable
fun PrivacyAndDataPanel(repository: AccountRepository, onSignedOut: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(false) }
    var signedIn by remember { mutableStateOf(false) }
    var userLabel by remember { mutableStateOf<String?>(null) }
    var pendingCount by remember { mutableStateOf(0) }
    var failedOps by remember { mutableStateOf<List<SyncOperationEntity>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showPolicy by remember { mutableStateOf(false) }
    var showLogout by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showPasswordChange by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var emailVerified by remember { mutableStateOf(false) }
    var exportData by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        signedIn = repository.hasSession()
        userLabel = if (signedIn) {
            try {
                val user = repository.currentUser()
                displayName = user.optString("display_name")
                emailVerified = user.optBoolean("email_verified", false)
                "${user.optString("display_name")} · ${user.optString("email")}"
            } catch (_: Exception) {
                null
            }
        } else null
        try {
            val (pending, failed) = repository.syncQueueSummary()
            pendingCount = pending
            failedOps = if (failed > 0) repository.failedOperations() else emptyList()
        } catch (_: Exception) {
            // La cola local es informativa: si falla la lectura no se bloquea la pantalla.
        }
        loaded = true
    }
    LaunchedEffect(Unit) { load() }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val data = exportData
        exportData = null
        if (uri == null || data == null) {
            message = "Exportación cancelada."
        } else {
            scope.launch {
                message = try {
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(uri) ?: error("No se pudo abrir el archivo")
                        out.use { it.write(data.toByteArray(Charsets.UTF_8)) }
                    }
                    "Datos guardados. El archivo contiene tu historial de ubicaciones: guárdalo en un lugar seguro."
                } catch (e: Exception) {
                    "Error: ${e.userMessage("No se pudo guardar el archivo")}"
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF0D0B12)).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Privacidad y datos", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(colors = CardDefaults.cardColors(containerColor = PrivacyPanel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sesión", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !loaded -> "Comprobando sesión…"
                        !signedIn -> "No has iniciado sesión."
                        else -> userLabel ?: "Sesión iniciada."
                    },
                    color = Color.LightGray
                )
                if (signedIn) {
                    OutlinedButton(onClick = { showLogout = true }, enabled = !busy) { Text("Cerrar sesión") }
                }
            }
        }

        if (signedIn) {
            Card(colors = CardDefaults.cardColors(containerColor = PrivacyPanel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mi cuenta", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(displayName, { displayName = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(if (emailVerified) "Correo verificado ✓" else "Correo pendiente de verificación", color = if (emailVerified) Color(0xFF9BE7B0) else Color(0xFFFFC36B), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    repository.updateProfile(displayName.trim())
                                    message = "Perfil actualizado."
                                    load()
                                } catch (e: Exception) { message = "Error: ${e.userMessage("No se pudo actualizar el perfil")}" }
                                finally { busy = false }
                            }
                        }, enabled = displayName.trim().length >= 2 && !busy, colors = ButtonDefaults.buttonColors(containerColor = PrivacyPurple)) { Text("Guardar") }
                        OutlinedButton(onClick = { currentPassword = ""; newPassword = ""; showPasswordChange = true }, enabled = !busy) { Text("Cambiar contraseña") }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = PrivacyPanel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tus datos", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Puedes descargar una copia de lo que el servidor guarda sobre ti: perfil, círculos, viajes, ubicaciones y alertas SOS.",
                    color = Color.LightGray, style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = "Preparando la exportación…"
                            try {
                                exportData = repository.exportMyData().toString(2)
                                val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                message = null
                                saveLauncher.launch("lifetrack-datos-$day.json")
                            } catch (e: Exception) {
                                message = "Error: ${e.userMessage("No se pudo exportar")}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = signedIn && !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = PrivacyPurple)
                ) { Text("Exportar mis datos") }
                TextButton(onClick = { showPolicy = true }) { Text("Leer la política de privacidad") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = PrivacyPanel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sincronización", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pendientes de enviar: $pendingCount · Rechazadas por el servidor: ${failedOps.size}",
                    color = Color.LightGray, style = MaterialTheme.typography.bodySmall
                )
                if (failedOps.isEmpty()) {
                    Text("No hay operaciones con errores.", color = Color(0xFF9BE7B0), style = MaterialTheme.typography.bodySmall)
                } else {
                    failedOps.take(5).forEach { op ->
                        Text(
                            "• ${operationLabel(op.type)}: ${op.lastError ?: "sin detalle"}",
                            color = Color.LightGray, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (failedOps.size > 5) {
                        Text("…y ${failedOps.size - 5} más.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        repository.retryFailedOperations()
                                        message = "Se reintentará el envío en cuanto haya conexión."
                                        load()
                                    } catch (e: Exception) {
                                        message = "Error: ${e.userMessage("No se pudo reintentar")}"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrivacyPurple)
                        ) { Text("Reintentar") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                try {
                                    repository.discardFailedOperations()
                                    message = "Operaciones rechazadas descartadas."
                                    load()
                                } catch (e: Exception) {
                                    message = "Error: ${e.userMessage("No se pudo descartar")}"
                                }
                            }
                        }) { Text("Descartar") }
                    }
                }
                TextButton(onClick = { scope.launch { load() } }) { Text("Actualizar estado") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = PrivacyPanel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Eliminar cuenta", color = PrivacyDangerText, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Borra tu perfil y todos tus datos del servidor de forma permanente. Si eres propietario de un círculo, elimínalo antes desde Círculos / SOS.",
                    color = Color.LightGray, style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { deletePassword = ""; showDelete = true },
                    enabled = signedIn && !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = PrivacyDanger)
                ) { Text("Eliminar mi cuenta") }
            }
        }

        if (!message.isNullOrBlank()) {
            Text(
                message!!,
                color = if (message!!.startsWith("Error")) PrivacyDangerText else Color(0xFF9BE7B0),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showPolicy) AlertDialog(
        onDismissRequest = { showPolicy = false },
        title = { Text("Política de privacidad") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.privacy_policy_text), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { showPolicy = false }) { Text("Cerrar") } }
    )

    if (showLogout) AlertDialog(
        onDismissRequest = { showLogout = false },
        title = { Text("¿Cerrar sesión?") },
        text = {
            Text(
                "Se dejará de compartir tu ubicación desde este teléfono. " +
                    (if (pendingCount > 0) "Hay $pendingCount operaciones sin enviar que se descartarán para que no se suban a otra cuenta. " else "") +
                    "Tus viajes guardados en el teléfono se conservan separados y no se mezclarán con otra cuenta."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                showLogout = false
                scope.launch {
                    busy = true
                    try {
                        repository.logout()
                        onSignedOut("Sesión cerrada.")
                    } catch (e: Exception) {
                        if (!repository.hasSession()) {
                            onSignedOut("Sesión cerrada. La limpieza de la cola local requiere revisión; los datos permanecen aislados.")
                        } else {
                            message = "Error: ${e.userMessage("No se pudo cerrar la sesión")}"
                        }
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Cerrar sesión") }
        },
        dismissButton = { TextButton(onClick = { showLogout = false }) { Text("Cancelar") } }
    )

    if (showPasswordChange) AlertDialog(
        onDismissRequest = { if (!busy) showPasswordChange = false },
        title = { Text("Cambiar contraseña") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Por seguridad, se cerrarán las sesiones activas y tendrás que iniciar sesión de nuevo en los dispositivos.")
                OutlinedTextField(currentPassword, { currentPassword = it }, label = { Text("Contraseña actual") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(newPassword, { newPassword = it }, label = { Text("Nueva contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Text("Mínimo 10 caracteres.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = currentPassword.isNotEmpty() && newPassword.length >= 10 && !busy, onClick = {
                scope.launch {
                    busy = true
                    try {
                        repository.changePassword(currentPassword, newPassword)
                        showPasswordChange = false
                        message = "Contraseña cambiada. Inicia sesión nuevamente."
                        onSignedOut("Contraseña cambiada. Inicia sesión nuevamente.")
                    } catch (e: Exception) { message = "Error: ${e.userMessage("No se pudo cambiar la contraseña")}" }
                    finally { busy = false }
                }
            }) { Text("Cambiar") }
        },
        dismissButton = { TextButton(onClick = { showPasswordChange = false }) { Text("Cancelar") } }
    )

    if (showDelete) AlertDialog(
        onDismissRequest = { showDelete = false },
        title = { Text("¿Eliminar tu cuenta?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Se borrarán de forma permanente tu perfil, círculos en los que participas, viajes, rutas, ubicaciones y alertas del servidor. " +
                        "Los viajes guardados solo en este teléfono no se borran. Esta acción no se puede deshacer."
                )
                OutlinedTextField(
                    deletePassword, { deletePassword = it },
                    label = { Text("Confirma con tu contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = deletePassword.isNotEmpty() && !busy,
                onClick = {
                    val password = deletePassword
                    showDelete = false
                    deletePassword = ""
                    scope.launch {
                        busy = true
                        try {
                            repository.deleteAccount(password)
                            onSignedOut("Cuenta eliminada. Los datos del servidor se borraron.")
                        } catch (e: Exception) {
                            if (!repository.hasSession()) {
                                onSignedOut("Cuenta eliminada del servidor. La limpieza de la cola local requiere revisión; los datos permanecen aislados.")
                            } else {
                                message = "Error: ${e.userMessage("No se pudo eliminar la cuenta")}"
                            }
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text("Eliminar", color = PrivacyDangerText) }
        },
        dismissButton = { TextButton(onClick = { showDelete = false; deletePassword = "" }) { Text("Cancelar") } }
    )
}

private fun operationLabel(type: String): String = when (type) {
    "location" -> "Ubicación"
    "trip_summary" -> "Resumen de viaje"
    "route_points" -> "Ruta GPS"
    else -> type
}
