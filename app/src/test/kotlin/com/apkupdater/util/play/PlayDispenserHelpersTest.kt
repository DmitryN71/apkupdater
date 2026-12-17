package com.apkupdater.util.play

import com.aurora.gplayapi.device.DeviceRegistry
import com.aurora.gplayapi.session.AuthenticatedSession
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlayDispenserHelpersTest {

    @Test
    fun parsesBothAuthAndAuthTokenFieldsFromDispenser() {
        val modern = parseDispenserResponse("""{"email":"a@example.com","auth":"tok-123"}""")
        assertEquals(DispenserCredentials("a@example.com", "tok-123"), modern)

        val legacy = parseDispenserResponse("""{"email":"b@example.com","authToken":"tok-456"}""")
        assertEquals(DispenserCredentials("b@example.com", "tok-456"), legacy)
    }

    @Test
    fun rejectsMissingOrMalformedDispenserResponses() {
        assertNull(parseDispenserResponse(""))
        assertNull(parseDispenserResponse("not-json"))
        assertNull(parseDispenserResponse("""{"email":"a@example.com"}"""))
        assertNull(parseDispenserResponse("""{"email":"","auth":"tok"}"""))
        assertNull(parseDispenserResponse("""{"email":"a@example.com","auth":"   "}"""))
    }

    @Test
    fun encodesDevicePropertiesAsFlatJsonObject() {
        val encoded = encodeDispenserRequest(
            mapOf(
                "Build.MODEL" to "Pixel 9a",
                "Build.VERSION.SDK_INT" to "35"
            )
        )
        assertTrue(encoded.contains("\"Build.MODEL\":\"Pixel 9a\""))
        assertTrue(encoded.contains("\"Build.VERSION.SDK_INT\":\"35\""))
    }

    @Test
    fun matchesSessionByFingerprintAndLocaleAndRoundTripsJson() {
        val device = DeviceRegistry.default
        val session = AuthenticatedSession(
            email = "pool@example.com",
            authToken = "oauth-token",
            device = device,
            locale = Locale.US,
            gsfId = "1234567890abcdef",
            deviceConfigToken = "cfg",
            checkinConsistencyToken = "chk",
            isDispensed = true
        )
        assertTrue(isSessionMatching(session, device.fingerprint, Locale.US))
        assertFalse(isSessionMatching(session, "different-fingerprint", Locale.US))
        assertFalse(isSessionMatching(session, device.fingerprint, Locale("ru", "RU")))

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val encoded = json.encodeToString(AuthenticatedSession.serializer(), session)
        val decoded = json.decodeFromString(AuthenticatedSession.serializer(), encoded)
        assertNotNull(decoded)
        assertEquals(session.email, decoded.email)
        assertEquals(session.authToken, decoded.authToken)
        assertTrue(isSessionMatching(decoded, device.fingerprint, Locale.US))
    }
}
