package com.lifetrack.app.account

/**
 * Error HTTP del servidor de Life Track. Sustituye la comprobación frágil
 * `message.contains("401")`: el código de estado se consulta de forma tipada.
 * El mensaje conserva el formato anterior para no cambiar lo que ve el usuario.
 */
class ApiException(val statusCode: Int, val responseBody: String) :
    IllegalStateException("Life Track API $statusCode: $responseBody") {
    val isUnauthorized: Boolean get() = statusCode == 401
}

/** `true` si el fallo es un 401 del servidor (token de acceso vencido o revocado). */
fun Throwable.isUnauthorized(): Boolean = (this as? ApiException)?.isUnauthorized == true

/** Texto apto para mostrar al usuario a partir de un fallo de red o del servidor. */
fun Throwable.userMessage(default: String): String = when (this) {
    is ApiException -> {
        when (statusCode) {
            429 -> "Demasiados intentos. Vuelve a intentarlo más tarde."
            409 -> "Esta cuenta ya está creada. ¿Deseas recuperarla?"
            else -> {
                val detail = runCatching { org.json.JSONObject(responseBody).opt("detail") }.getOrNull()
                if (detail is String && detail.isNotBlank()) detail else "$default (código $statusCode)"
            }
        }
    }
    is java.io.IOException -> "Sin conexión con el servidor. Revisa tu red e inténtalo de nuevo."
    else -> message?.takeIf { it.isNotBlank() } ?: default
}
