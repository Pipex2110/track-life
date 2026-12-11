package com.lifetrack.app.account

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Thin API client. Set the server URL from app configuration; never ship production secrets in the APK. */
class LifeTrackApi(baseUrl: String, private val tokenProvider: () -> String? = { null }) {
    private val root = baseUrl.trimEnd('/')
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun register(email: String, displayName: String, password: String): JSONObject = post("/auth/register", JSONObject().put("email",email).put("display_name",displayName).put("password",password), false)
    fun login(email: String, password: String): JSONObject = post("/auth/login", JSONObject().put("email",email).put("password",password), false)
    fun googleSignIn(idToken: String): JSONObject = post("/auth/google", JSONObject().put("id_token", idToken), false)
    fun linkGoogleIdentity(idToken: String): JSONObject = post("/auth/google/link", JSONObject().put("id_token", idToken))
    fun requestEmailVerification(email: String): JSONObject = post("/auth/email/verification/request", JSONObject().put("email", email), false)
    fun confirmEmailVerification(email: String, code: String): JSONObject = post("/auth/email/verification/confirm", JSONObject().put("email", email).put("code", code), false)
    fun requestPasswordReset(email: String): JSONObject = post("/auth/password/reset/request", JSONObject().put("email", email), false)
    fun confirmPasswordReset(email: String, code: String, newPassword: String): JSONObject = post("/auth/password/reset/confirm", JSONObject().put("email", email).put("code", code).put("new_password", newPassword), false)
    fun refresh(refreshToken: String): JSONObject = post("/auth/refresh", JSONObject().put("refresh_token", refreshToken), false)
    fun logout(refreshToken: String): JSONObject = post("/auth/logout", JSONObject().put("refresh_token", refreshToken), false)
    fun currentUser(): JSONObject = get("/users/me")
    fun updateProfile(displayName: String): JSONObject = patch("/users/me", JSONObject().put("display_name", displayName))
    fun changePassword(currentPassword: String, newPassword: String): JSONObject =
        post("/users/me/password", JSONObject().put("current_password", currentPassword).put("new_password", newPassword))
    /** Exportación de los datos propios (RGPD / derecho de acceso). */
    fun exportMyData(): JSONObject = get("/users/me/export")
    /** Borra la cuenta y todos sus datos. El servidor exige la contraseña y responde 409 si el usuario es propietario de círculos. */
    fun deleteAccount(password: String): JSONObject = post("/users/me/delete", JSONObject().put("password", password))
    fun deleteCircle(circleId: Long): JSONObject = delete("/circles/$circleId")
    fun listCircles(): org.json.JSONArray = getArray("/circles")
    fun joinCircle(code: String): JSONObject = post("/circles/join/$code", JSONObject())
    fun listMembers(circleId: Long): org.json.JSONArray = getArray("/circles/$circleId/members")
    fun removeMember(circleId: Long, memberUserId: Long): JSONObject = delete("/circles/$circleId/members/$memberUserId")
    fun leaveCircle(circleId: Long): JSONObject = delete("/circles/$circleId/leave")
    fun memberLocations(circleId: Long): org.json.JSONArray = getArray("/circles/$circleId/members/locations")
    fun createSocketTicket(circleId: Long): JSONObject =
        post("/ws/tickets?circle_id=$circleId", JSONObject())
    fun circleWebSocketUrl(circleId: Long, ticket: String): String {
        // Solo wss://: el tráfico en claro está prohibido en el manifiesto, así que se falla aquí y no al conectar.
        val socketRoot = when {
            root.startsWith("https://") -> "wss://" + root.removePrefix("https://")
            else -> throw IllegalStateException("La URL de Life Track debe usar HTTPS")
        }
        return "$socketRoot/ws/circles/$circleId?ticket=$ticket"
    }
    fun listSos(circleId: Long): org.json.JSONArray = getArray("/sos?circle_id=$circleId")
    fun listTrips(): org.json.JSONArray = getArray("/trips/me")
    /** Ruta GPS completa de un viaje propio (puntos ordenados por `sequence`). */
    fun tripRoute(clientTripId: String): org.json.JSONArray =
        getArray("/trips/" + java.net.URLEncoder.encode(clientTripId, "UTF-8").replace("+", "%20") + "/route")
    fun resolveSos(eventId: Long, status: String): JSONObject = patch("/sos/$eventId", JSONObject().put("status", status))
    fun acknowledgeSos(eventId: Long): JSONObject = post("/sos/$eventId/ack", JSONObject())
    fun registerFcmToken(token: String): JSONObject = post("/devices/fcm-token", JSONObject().put("token", token).put("platform", "android"))
    fun unregisterFcmToken(token: String): JSONObject = deleteWithBody("/devices/fcm-token", JSONObject().put("token", token).put("platform", "android"))
    fun sync(operations: org.json.JSONArray): JSONObject = post("/sync", JSONObject().put("operations", operations))
    fun createCircle(name: String): JSONObject = post("/circles", JSONObject().put("name",name))
    fun createInvite(circleId: Long): JSONObject = post("/circles/$circleId/invites", JSONObject())
    fun setSharing(circleId: Long, enabled: Boolean): JSONObject = post("/circles/$circleId/sharing?enabled=$enabled", JSONObject())
    fun sendSos(circleId: Long?, latitude: Double?, longitude: Double?, message: String = "Necesito ayuda"): JSONObject {
        val body=JSONObject().put("message",message)
        if(circleId!=null) body.put("circle_id",circleId)
        if(latitude!=null && longitude!=null) { body.put("latitude",latitude); body.put("longitude",longitude) }
        return post("/sos",body)
    }
    fun publishLocation(latitude:Double,longitude:Double,accuracy:Float?,speedKmh:Double?,activity:String,battery:Int?):JSONObject {
        val body=JSONObject().put("latitude",latitude).put("longitude",longitude).put("activity",activity)
        if(accuracy!=null) body.put("accuracy_m",accuracy)
        if(speedKmh!=null) body.put("speed_kmh",speedKmh)
        if(battery!=null) body.put("battery_pct",battery)
        return post("/locations",body)
    }
    private fun getArray(path: String): org.json.JSONArray {
        val value = request(path, "GET", null, true)
        return value.optJSONArray("_array") ?: org.json.JSONArray()
    }
    private fun get(path: String): JSONObject = request(path, "GET", null, true)
    private fun patch(path: String, payload: JSONObject): JSONObject = request(path, "PATCH", payload, true)
    private fun delete(path: String): JSONObject = request(path, "DELETE", null, true)
    private fun deleteWithBody(path: String, payload: JSONObject): JSONObject = request(path, "DELETE", payload, true)
    private fun post(path:String, payload:JSONObject, authenticated:Boolean=true):JSONObject =
        request(path, "POST", payload, authenticated)

    private fun request(path: String, method: String, payload: JSONObject?, authenticated: Boolean): JSONObject {
        val requestBuilder=Request.Builder().url(root+path).header("Accept","application/json")
        when (method) {
            "GET" -> requestBuilder.get()
            "PATCH" -> requestBuilder.patch((payload ?: JSONObject()).toString().toRequestBody(jsonType))
            "DELETE" -> if (payload == null) requestBuilder.delete() else requestBuilder.method("DELETE", payload.toString().toRequestBody(jsonType))
            else -> requestBuilder.post((payload ?: JSONObject()).toString().toRequestBody(jsonType))
        }
        val builder = requestBuilder
        if(authenticated) tokenProvider()?.let { builder.header("Authorization","Bearer $it") }
        client.newCall(builder.build()).execute().use { response ->
            val body=response.body?.string().orEmpty()
            if(!response.isSuccessful) throw ApiException(response.code, body)
            return if (body.isBlank()) JSONObject() else if (body.trimStart().startsWith("[")) JSONObject().put("_array", org.json.JSONArray(body)) else JSONObject(body)
        }
    }
}
