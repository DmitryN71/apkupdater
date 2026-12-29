package com.apkupdater.repository

import com.apkupdater.util.play.buildPlayOkHttpClient
import com.apkupdater.viewmodel.verifyPlayFileSha256
import com.aurora.gplayapi.PlayException
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.AppFile
import com.aurora.gplayapi.model.ItemFields
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class PlayDeliveryValidationTest {

    private fun appFile(url: String = "https://play.googleapis.com/base.apk") = AppFile(
        name = "base.apk",
        url = url,
        size = 123L,
        type = AppFile.Type.BASE,
        sha1 = "",
        sha256 = ""
    )

    @Test
    fun playFieldMasksAvoidBrokenFullPreset() {
        assertNotEquals(ItemFields.FULL, PLAY_APP_FIELDS)
        assertNotEquals(ItemFields.FULL, PLAY_PROBE_FIELDS)
    }

    @Test
    fun emptyDetailsGuardRetriesOnceAndThrowsIfStillEmpty() = runBlocking {
        var calls = 0
        var invalidations = 0
        var threw = false
        try {
            fetchPlayDetailsWithEmptyGuard(
                requestedCount = 10,
                onInvalidateSession = { invalidations++ },
                fetch = {
                    calls++
                    emptyList()
                }
            )
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(2, calls)
        assertEquals(1, invalidations)
    }

    @Test
    fun emptyDetailsGuardRecoversOnRetryAndAllowsTinyBatches() = runBlocking {
        var calls = 0
        var invalidations = 0
        val recovered = fetchPlayDetailsWithEmptyGuard(
            requestedCount = 10,
            onInvalidateSession = { invalidations++ },
            fetch = {
                calls++
                if (calls == 1) emptyList() else listOf(App(packageName = "com.example.app"))
            }
        )
        assertEquals(2, calls)
        assertEquals(1, invalidations)
        assertEquals(1, recovered.size)

        val tiny = fetchPlayDetailsWithEmptyGuard(
            requestedCount = 2,
            onInvalidateSession = { invalidations++ },
            fetch = { emptyList() }
        )
        assertTrue(tiny.isEmpty())
        assertEquals(1, invalidations)
    }

    @Test
    fun playHttpClientHasNoDiskCacheOrUserAgentOverride() {
        val client = buildPlayOkHttpClient()
        assertNull(client.cache)
        assertTrue(client.networkInterceptors.isEmpty())
        assertTrue(client.interceptors.isEmpty())
        assertEquals(45_000, client.callTimeoutMillis)
    }

    @Test
    fun validatesHttpsPlayUrlsOnly() {
        assertTrue(hasValidPlayDownloadUrls(listOf(appFile())))
        assertFalse(hasValidPlayDownloadUrls(emptyList()))
        assertFalse(hasValidPlayDownloadUrls(listOf(appFile(url = ""))))
        assertFalse(hasValidPlayDownloadUrls(listOf(appFile(url = "http://insecure.example/a.apk"))))
    }

    @Test
    fun retriesUnauthorizedByInvalidatingSession() = runBlocking {
        var attempts = 0
        var invalidations = 0
        val retryReasons = mutableListOf<String>()
        val files = resolvePlayFilesWithRetry(
            maxAttempts = 3,
            baseDelayMs = 0L,
            delayFn = {},
            onInvalidateSession = { invalidations++ },
            onRetry = { _, reason, _ -> retryReasons += reason },
            fetch = {
                attempts++
                if (attempts == 1) throw PlayException.Unauthorized(401)
                listOf(appFile())
            }
        )
        assertEquals(2, attempts)
        assertEquals(1, invalidations)
        assertEquals(1, retryReasons.size)
        assertEquals(1, files.size)
    }

    @Test
    fun verifiesSha256ChecksumWhenProvided() {
        val temp = File.createTempFile("play-sha-", ".apk")
        try {
            temp.writeBytes("hello world".toByteArray())
            // SHA-256 of "hello world"
            val expected = "b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9"
            verifyPlayFileSha256(temp, expected)
            verifyPlayFileSha256(temp, "")

            var failed = false
            try {
                verifyPlayFileSha256(temp, "0000000000000000000000000000000000000000000000000000000000000000")
            } catch (_: IOException) {
                failed = true
            }
            assertTrue(failed)
        } finally {
            temp.delete()
        }
    }
}
