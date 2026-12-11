package com.lifetrack.app.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// org.json es real solo bajo Robolectric (el android.jar de pruebas contiene stubs).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApiExceptionTest {
    @Test fun `401 se detecta por codigo y no por texto`() {
        assertTrue(ApiException(401, "{}").isUnauthorized())
        assertFalse(ApiException(500, "error 401 en el cuerpo").isUnauthorized())
        assertFalse(IllegalStateException("Life Track API 401: x").isUnauthorized())
    }

    @Test fun `el mensaje conserva el formato anterior`() {
        assertEquals("Life Track API 409: {\"detail\":\"x\"}", ApiException(409, "{\"detail\":\"x\"}").message)
    }

    @Test fun `userMessage usa el detalle del servidor cuando existe`() {
        assertEquals("La contraseña no es correcta", ApiException(400, "{\"detail\":\"La contraseña no es correcta\"}").userMessage("Fallo"))
        assertEquals("Fallo (código 502)", ApiException(502, "<html>").userMessage("Fallo"))
    }

    @Test fun `userMessage explica los fallos de red`() {
        assertTrue(java.io.IOException("timeout").userMessage("Fallo").startsWith("Sin conexión"))
    }
}
