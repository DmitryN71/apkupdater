package com.apkupdater.util.play

import android.content.Context
import android.os.Build
import android.os.Looper
import android.util.Log
import com.apkupdater.prefs.Prefs
import com.apkupdater.util.AppJournal
import com.aurora.gplayapi.PlayClient
import com.aurora.gplayapi.android.AndroidLogger
import com.aurora.gplayapi.android.NativeDeviceProperties
import com.aurora.gplayapi.device.DeviceProfile
import com.aurora.gplayapi.device.DeviceRegistry
import com.aurora.gplayapi.engine.OkHttpEngine
import com.aurora.gplayapi.session.AuthSessionSource
import com.aurora.gplayapi.session.AuthenticatedSession
import com.aurora.gplayapi.session.DefaultPlaySessions
import com.aurora.gplayapi.session.SessionFactory
import com.aurora.gplayapi.session.TokenType
import com.aurora.gplayapi.web.WebPlayClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class PlaySessionMode(val label: String) {
    DISPENSER("dispenser"),
    DIRECT_FALLBACK("direct fallback"),
    DIRECT("direct")
}

internal data class DispenserCredentials(
    val email: String,
    val authToken: String
)

class PlayClientProvider(
    private val context: Context,
    private val prefs: Prefs
) {
    companion object {
        private const val TAG = "PlayClientProvider"
        const val DISPENSER_URL = "https://auroraoss.com/api/auth"
        const val DISPENSER_USER_AGENT = "com.aurora.store-4.8.6-78"
        // Bumped from v3.14.x's 2 so legacy gplayapi v3 AuthData JSON in playAuthJson is
        // cleanly discarded in favor of gplayapi v4 AuthenticatedSession JSON.
        const val PLAY_PROFILE_VERSION = 3
        const val DISPENSER_BACKOFF_MS = 5 * 60_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private val connectionPool = ConnectionPool(5, 30, TimeUnit.SECONDS)

    // Dedicated client: never inherit the app's shared OkHttpClient, which attaches both a disk
    // HTTP cache (caching GET /fdfe/delivery and /fdfe/details across session resets) and a
    // network interceptor that overwrites gplayapi's Dalvik/browser User-Agent header.
    internal val okHttpClient: OkHttpClient = buildPlayOkHttpClient(connectionPool)

    private val engine = OkHttpEngine(okHttpClient)

    private val sessionFactory = SessionFactory(engine, AndroidLogger)

    private val sessionJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val dispenserMutex = Mutex()

    @Volatile
    private var cachedDispensed: AuthenticatedSession? = null

    @Volatile
    private var dispenserBackoffUntilMs: Long = 0L

    @Volatile
    var activeMode: PlaySessionMode =
        if (prefs.playDirectCheckIn.get()) PlaySessionMode.DIRECT else PlaySessionMode.DISPENSER
        private set

    // NativeDeviceProperties.read() inspects EGL configs and must be computed once per process
    // so the DeviceProfile fingerprint stays stable across requests.
    private val deviceProfile: DeviceProfile by lazy { buildDeviceProfile() }

    private val authSessionSource = AuthSessionSource { resolveAuthenticatedSession() }

    val sessions: DefaultPlaySessions = DefaultPlaySessions(
        engine = engine,
        device = { deviceProfile },
        locale = { PlayLocales.preferredLocale(context) },
        additionalLocales = { PlayLocales.additionalLocales(context) },
        authenticated = authSessionSource,
        logger = AndroidLogger
    )

    val playClient: PlayClient = PlayClient(
        engine = engine,
        sessions = sessions,
        logger = AndroidLogger
    )

    val webPlayClient: WebPlayClient = WebPlayClient(
        engine = engine,
        locale = { PlayLocales.preferredLocale(context) }
    )

    fun resetSession() {
        cachedDispensed = null
        prefs.playAuthJson.put("")
        sessions.invalidateAnonymous()
        evictConnectionsSafely()
    }

    /** Called when the user toggles the manual direct check-in setting in Settings -> Sources. */
    fun onModeChanged() {
        dispenserBackoffUntilMs = 0L
        sessions.invalidateAnonymous()
        activeMode =
            if (prefs.playDirectCheckIn.get()) PlaySessionMode.DIRECT else PlaySessionMode.DISPENSER
        // Never close TLS sockets on the UI thread: Conscrypt writes a close_notify record inside
        // Socket.close(), triggering NetworkOnMainThreadException whenever an idle keep-alive
        // Play connection is sitting in the pool.
        evictConnectionsAsync()
    }

    private fun evictConnectionsSafely() {
        val onMain = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        if (onMain) {
            evictConnectionsAsync()
        } else {
            runCatching { connectionPool.evictAll() }
        }
    }

    private fun evictConnectionsAsync() {
        okHttpClient.dispatcher.executorService.execute {
            runCatching { connectionPool.evictAll() }
        }
    }

    /**
     * Forces a brand-new dispensed Google account from Aurora's dispenser. If the dispenser is
     * unreachable or rate-limited, enters temporary backoff so [DefaultPlaySessions] falls back
     * to accountless direct check-in.
     */
    suspend fun forceRefreshDispensedSession(): Result<AuthenticatedSession> =
        dispenserMutex.withLock {
            cachedDispensed = null
            prefs.playAuthJson.put("")
            dispenserBackoffUntilMs = 0L
            sessions.invalidateAnonymous()
            withContext(Dispatchers.IO) {
                runCatching { connectionPool.evictAll() }
            }
            val locale = PlayLocales.preferredLocale(context)
            try {
                val minted = mintDispensedSessionLocked(locale)
                saveDispensedLocked(minted)
                Result.success(minted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordDispenserFallbackLocked(e)
                Result.failure(e)
            }
        }

    private suspend fun resolveAuthenticatedSession(): AuthenticatedSession? {
        if (prefs.playDirectCheckIn.get()) {
            activeMode = PlaySessionMode.DIRECT
            return null
        }

        val profile = deviceProfile
        val locale = PlayLocales.preferredLocale(context)
        cachedDispensed
            ?.takeIf { isSessionMatching(it, profile.fingerprint, locale) }
            ?.let {
                activeMode = PlaySessionMode.DISPENSER
                return it
            }

        return dispenserMutex.withLock {
            if (prefs.playDirectCheckIn.get()) {
                activeMode = PlaySessionMode.DIRECT
                return@withLock null
            }

            cachedDispensed
                ?.takeIf { isSessionMatching(it, profile.fingerprint, locale) }
                ?.let {
                    activeMode = PlaySessionMode.DISPENSER
                    return@withLock it
                }

            loadPersistedSessionLocked(profile.fingerprint, locale)?.let { persisted ->
                cachedDispensed = persisted
                activeMode = PlaySessionMode.DISPENSER
                return@withLock persisted
            }

            if (System.currentTimeMillis() < dispenserBackoffUntilMs) {
                activeMode = PlaySessionMode.DIRECT_FALLBACK
                return@withLock null
            }

            try {
                val minted = mintDispensedSessionLocked(locale)
                saveDispensedLocked(minted)
                minted
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordDispenserFallbackLocked(e)
                null
            }
        }
    }

    private fun loadPersistedSessionLocked(fingerprint: String, locale: Locale): AuthenticatedSession? {
        if (prefs.playProfileVersion.get() != PLAY_PROFILE_VERSION) return null
        val raw = prefs.playAuthJson.get()
        if (raw.isBlank()) return null
        val decoded = runCatching {
            sessionJson.decodeFromString(AuthenticatedSession.serializer(), raw)
        }.onFailure {
            Log.w(TAG, "Discarding unreadable persisted Play session.", it)
            prefs.playAuthJson.put("")
        }.getOrNull() ?: return null

        return decoded.takeIf { isSessionMatching(it, fingerprint, locale) }
    }

    private fun saveDispensedLocked(session: AuthenticatedSession) {
        cachedDispensed = session
        dispenserBackoffUntilMs = 0L
        activeMode = PlaySessionMode.DISPENSER
        runCatching {
            prefs.playAuthJson.put(sessionJson.encodeToString(AuthenticatedSession.serializer(), session))
            prefs.playProfileVersion.put(PLAY_PROFILE_VERSION)
        }.onFailure {
            Log.w(TAG, "Could not persist Play session.", it)
        }
    }

    private fun recordDispenserFallbackLocked(error: Exception) {
        dispenserBackoffUntilMs = System.currentTimeMillis() + DISPENSER_BACKOFF_MS
        activeMode = PlaySessionMode.DIRECT_FALLBACK
        val reason = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        Log.w(TAG, "Play dispenser unavailable ($reason); falling back to direct check-in.", error)
        AppJournal.add(TAG, "Play dispenser unavailable ($reason); falling back to direct check-in.")
    }

    private suspend fun mintDispensedSessionLocked(locale: Locale): AuthenticatedSession {
        val profile = deviceProfile
        val creds = fetchDispenserCredentials(profile)
        return sessionFactory.authenticate(
            email = creds.email,
            token = creds.authToken,
            tokenType = TokenType.AUTH,
            device = profile,
            locale = locale,
            additionalLocales = PlayLocales.additionalLocales(context)
        ).copy(isDispensed = true)
    }

    private suspend fun fetchDispenserCredentials(profile: DeviceProfile): DispenserCredentials =
        withContext(Dispatchers.IO) {
            val requestBody = encodeDispenserRequest(profile.properties)
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = Request.Builder()
                .url(DISPENSER_URL)
                .header("User-Agent", DISPENSER_USER_AGENT)
                .post(requestBody)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                parseDispenserResponse(body)
                    ?: throw IOException("Empty account credentials")
            }
        }

    private fun buildDeviceProfile(): DeviceProfile {
        if (isHuaweiDevice()) {
            Log.i(TAG, "Huawei device detected; using default Pixel profile for Google Play.")
            return DeviceRegistry.default
        }
        return runCatching {
            DeviceRegistry.parse("native", NativeDeviceProperties.read(context))
        }.getOrElse { error ->
            Log.w(TAG, "Falling back to default Play device profile.", error)
            DeviceRegistry.default
        }
    }

    private fun isHuaweiDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val hardware = Build.HARDWARE.lowercase(Locale.ROOT)
        return manufacturer.contains("huawei") ||
            hardware.contains("kirin") ||
            hardware.contains("hi3")
    }
}

private val dispenserJson = Json { ignoreUnknownKeys = true }

internal fun encodeDispenserRequest(properties: Map<String, String>): String =
    dispenserJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), properties)

internal fun parseDispenserResponse(body: String): DispenserCredentials? {
    val obj = runCatching { dispenserJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val email = (obj["email"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    val auth = (obj["auth"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        .ifBlank { (obj["authToken"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty() }
    if (email.isBlank() || auth.isBlank()) return null
    return DispenserCredentials(email = email, authToken = auth)
}

internal fun isSessionMatching(
    session: AuthenticatedSession,
    fingerprint: String,
    locale: Locale
): Boolean = session.device.fingerprint == fingerprint && session.locale == locale

internal fun buildPlayOkHttpClient(
    connectionPool: ConnectionPool = ConnectionPool(5, 30, TimeUnit.SECONDS)
): OkHttpClient = OkHttpClient.Builder()
    .connectionPool(connectionPool)
    .connectTimeout(25, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .writeTimeout(25, TimeUnit.SECONDS)
    .callTimeout(45, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()
