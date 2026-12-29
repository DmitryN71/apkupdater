package com.apkupdater.util

import android.os.Build
import com.apkupdater.prefs.Prefs
import android.util.Base64
import android.util.Log
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random


/**
 * A signed RuStore session, which is what unlocks its current catalogue.
 *
 * RuStore serves anonymous callers a stale snapshot: verified against the live API, an unsigned
 * request returned МАКС 26.27.1 (12 Aug 2026) while the store itself already offered 26.28.0
 * (18 Aug) — a whole version behind. Requests carrying a session signature get the same data the
 * official client sees. Since August 2026 the API also answers HTTP 419 to unsigned callers that
 * claim a current client version, so without this the source can end up showing nothing at all.
 *
 * The handshake: ask [NONCE_URL] for a nonce, then sign `nonce || certSha256` with HMAC-SHA256.
 * The key and certificate hash are constants of the RuStore client's protocol.
 *
 * Device values are the real ones from [Build] rather than a spoofed handset — RuStore uses them
 * to pick which APK variant to serve, so lying here would earn us the wrong downloads.
 */
class RuStoreSession(private val client: OkHttpClient, private val prefs: Prefs) {

	data class Session(val deviceId: String, val signature: String)

	/**
	 * One session per device slot (build 186). Slot 0 is the device every call uses unless it
	 * names another; the update check also asks as slots 1 until [poolSize] — see [POOL_SIZE].
	 */
	private val cached = ConcurrentHashMap<Int, Session>()

	/**
	 * One lock per slot (build 187): the check asks every slot at once, and under a single lock
	 * sixteen handshakes would queue behind each other, about three seconds at every app start.
	 */
	private val slotLocks = ConcurrentHashMap<Int, Any>()

	/** Guards the kept ids in [Prefs], which slots read and grow concurrently. */
	private val idLock = Any()

	/** Incremented on every [newDevice] so a superseded warm-up never caches stale sessions. */
	private val generation = AtomicInteger(0)

	private fun lockFor(slot: Int): Any {
		val fresh = Any()
		return slotLocks.putIfAbsent(slot, fresh) ?: fresh
	}

	/** Cached session of [slot], created on first use. Null when the handshake failed. */
	fun current(slot: Int = 0): Session? {
		cached[slot]?.let { return it }
		return synchronized(lockFor(slot)) {
			cached[slot]?.let { return@synchronized it }
			val gen = generation.get()
			create(slot)?.also { if (generation.get() == gen) cached[slot] = it }
		}
	}

	/** Forces a new session for [slot] — call after the API rejects the current one with 419. */
	fun refresh(slot: Int = 0): Session? = synchronized(lockFor(slot)) {
		val gen = generation.get()
		create(slot).also {
			if (generation.get() == gen) {
				if (it != null) cached[slot] = it else cached.remove(slot)
			}
		}
	}

	/**
	 * Draws new devices — the user asking, from the ⋮ menu, for another roll of RuStore's staged
	 * rollout. Every slot is re-rolled, not just the first.
	 *
	 * RuStore hands a given id a fixed share of the rollout (measured: twelve fresh ids, nine
	 * saw the old version and three the new one; one id repeated always answered the same), so
	 * this is the only way to be offered a version none of the current ids is in line for. The
	 * next check does the handshakes again with the new ids.
	 */
	fun newDevice() = synchronized(idLock) {
		generation.incrementAndGet()
		prefs.ruStoreDeviceId.put(randomHalf())
		prefs.ruStoreExtraDeviceIds.put(List(POOL_SIZE - 1) { randomHalf() })
		cached.clear()
		winners.clear()
	}

	/**
	 * Pre-fetches signed sessions for [slot] if not already cached. Safe to run concurrently with
	 * an update check: both share [lockFor] and [cached], so no duplicate nonce calls are made.
	 */
	fun warmSlot(slot: Int) {
		current(slot)
	}

	/**
	 * Headers the RuStore client sends. Without a session we fall back to [FALLBACK_VER_CODE]:
	 * the version check is a ceiling, so a lower value is still served (stale data, but working)
	 * instead of the 419 that [CLIENT_VER_CODE] would earn us while unsigned.
	 */
	fun headers(session: Session?): Map<String, String> = buildMap {
		put("firmwareVer", Build.VERSION.RELEASE.orEmpty())
		put("androidSdkVer", Build.VERSION.SDK_INT.toString())
		put("deviceManufacturerName", Build.MANUFACTURER.orEmpty())
		put("deviceModelName", Build.MODEL.orEmpty())
		put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
		put("firmwareLang", Locale.getDefault().language)
		// deviceType is deliberately absent: RuStore uses it as a filter, so each call picks its
		// own (see RuStoreService). The interceptor must not override what a call already set.
		put("User-Agent", userAgent())
		if (session != null) {
			put("deviceId", session.deviceId)
			put("X-Client-Signature", session.signature)
			put("ruStoreVerCode", CLIENT_VER_CODE)
		} else {
			put("ruStoreVerCode", FALLBACK_VER_CODE)
		}
	}

	private fun create(slot: Int): Session? = runCatching {
		val deviceId = deviceId(slot)
		val nonce = fetchNonce(deviceId, slot) ?: return null
		Session(deviceId, sign(nonce))
	}.getOrElse {
		Log.e("RuStoreSession", "Could not create a signed session.", it)
		null
	}

	/**
	 * The nonce, asked again after a short pause when RuStore answers 429.
	 * Extra pool slots retry at most once so a rate-limited extra slot never stalls the whole check
	 * for several seconds behind a slot lock.
	 */
	private fun fetchNonce(deviceId: String, slot: Int): String? {
		val delays = nonceRetryDelays(slot)
		delays.forEach { pause ->
			val (nonce, limited) = requestNonce(deviceId)
			if (!limited) return nonce
			Thread.sleep(pause)
		}
		return requestNonce(deviceId).first
	}

	/** One nonce request: the nonce or null, and whether RuStore refused it with 429. */
	private fun requestNonce(deviceId: String): Pair<String?, Boolean> {
		val builder = Request.Builder()
			.url(NONCE_URL)
			.post(ByteArray(0).toRequestBody())
		headers(null).forEach { (name, value) -> builder.header(name, value) }
		builder.header("deviceId", deviceId)
		builder.header("deviceType", DEVICE_MOBILE)
		client.newCall(builder.build()).execute().use { response ->
			if (!response.isSuccessful) {
				Log.e("RuStoreSession", "Nonce request failed: ${response.code}")
				return null to (response.code == 429)
			}
			val body = response.body.string()
			return JsonParser.parseString(body).asJsonObject.get("nonce")?.asString to false
		}
	}

	/** signature = base64(HMAC-SHA256(key, decode(nonce) || certSha256)) */
	private fun sign(nonce: String): String {
		val key = Base64.decode(HMAC_KEY, Base64.DEFAULT)
		val cert = Base64.decode(CERT_SHA256, Base64.DEFAULT)
		val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
		val signed = mac.doFinal(Base64.decode(nonce, Base64.DEFAULT) + cert)
		return Base64.encodeToString(signed, Base64.NO_WRAP)
	}

	/**
	 * `<random 8 bytes as hex>-<suffix>`, where the suffix mixes the Java string hashes of the
	 * device identity exactly as the client does (Int arithmetic wraps the same way in Kotlin,
	 * so no explicit 32-bit truncation is needed). The random half stands in for ANDROID_ID.
	 *
	 * KEPT between runs since build 158. It used to be drawn fresh every session, which sounds
	 * harmless and was not: RuStore keys its staged rollout on this id, so every check was a new
	 * draw and an update could appear, be installed, and be followed at once by the next one —
	 * or appear and vanish. Reported on 4PDA and measured, see [[rustore-source-facts]].
	 * The id stays random and local — nothing about the device leaks into the random half, and
	 * [newDevice] throws it away on request — but a stable value does let RuStore tell one check
	 * from another, which the old behaviour prevented. That is the trade the user was given a
	 * button for.
	 */
	private fun deviceId(slot: Int): String {
		val manufacturer = javaHash(Build.MANUFACTURER.orEmpty())
		val model = javaHash(Build.MODEL.orEmpty())
		val hardware = javaHash(Build.HARDWARE.orEmpty())
		val suffix = ((manufacturer * 31 + model) * 31 + hardware) * 31 + hardware
		val random = synchronized(idLock) {
			if (slot == 0) {
				prefs.ruStoreDeviceId.get().ifEmpty { randomHalf().also { prefs.ruStoreDeviceId.put(it) } }
			} else {
				extraHalf(slot)
			}
		}
		return "$random-$suffix"
	}

	/**
	 * The kept random half of extra slot [slot] (1-based), drawn and saved the first time. Grown to
	 * the whole pool at once, so the existing ids are kept when [POOL_SIZE] grows (4 to 16 in 187).
	 * Under [idLock]: two slots growing the list at the same moment would each save their own copy,
	 * and one slot's id would change under a session already made with it.
	 */
	private fun extraHalf(slot: Int): String {
		val extras = prefs.ruStoreExtraDeviceIds.get()
		if (extras.size >= slot) return extras[slot - 1]
		val size = maxOf(slot, POOL_SIZE - 1)
		val grown = extras + List(size - extras.size) { randomHalf() }
		prefs.ruStoreExtraDeviceIds.put(grown)
		return grown[slot - 1]
	}

	private fun randomHalf() = (0 until 8).joinToString("") { "%02x".format(Random.nextInt(256)) }

	private fun javaHash(value: String): Int = value.fold(0) { hash, char -> 31 * hash + char.code }

	private fun userAgent(): String {
		val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
		return "RuStore/$CLIENT_VERSION_NAME (Android ${Build.VERSION.RELEASE}; " +
			"SDK ${Build.VERSION.SDK_INT}; $abi; ${Build.MANUFACTURER} ${Build.MODEL}; " +
			"${Locale.getDefault().language})"
	}

	companion object {
		/**
		 * How many devices an update check asks as, with [Prefs.ruStoreDevicePool] on (build 186).
		 *
		 * RuStore rolls a new version out to a share of device ids, so one id misses part of every
		 * rollout. Measured on 2026-10-21 over Dmitry's 89 RuStore apps: 13 were mid-rollout, and
		 * the newest version was seen by 1 id for 8 of them, by 2 ids for 10, 4 ids for 11, 8 ids
		 * for all 13. The ids are KEPT, like slot 0's, so the answer is the same from one check to
		 * the next instead of updates appearing and vanishing (build 158).
		 *
		 * Ten since build 206: RuStore's nginx `/v1/secure/nonce` enforces a leaky-bucket burst of
		 * 11 immediate requests (measured 2026-12-16: requests 1..11 return 200 in 0.35 s, 12..16
		 * hit 429 and force a 4+ s backoff stall on cold start and after every "New device"). Ten
		 * devices fit cleanly inside the burst with zero 429s (~0.26 s total) while still catching
		 * ~54% of a 7.5% rollout on a single check.
		 */
		const val POOL_SIZE = 10

		/**
		 * The internal request header naming the device slot a call is made as. Read and removed
		 * by the signing interceptor in MainModule; never sent to RuStore.
		 */
		const val SLOT_HEADER = "X-APKUpdater-RuStore-Slot"

		/** Pauses before asking for a nonce again after a 429, see fetchNonce. */
		internal val PRIMARY_NONCE_RETRY_MS = listOf(500L, 1_500L)
		internal val EXTRA_NONCE_RETRY_MS = listOf(500L)

		internal fun nonceRetryDelays(slot: Int): List<Long> =
			if (slot == 0) PRIMARY_NONCE_RETRY_MS else EXTRA_NONCE_RETRY_MS

		fun poolSize(prefs: Prefs) = if (prefs.ruStoreDevicePool.get()) POOL_SIZE else 1

		/**
		 * Which slot found each package's update, for the install. A version only some devices
		 * are offered has to be fetched AS one of them: asked as slot 0, RuStore hands out the
		 * version slot 0 is in line for, and the card's new version would install as the old one.
		 * Process-wide and in memory, like the update list it belongs to.
		 */
		private val winners = ConcurrentHashMap<String, Int>()

		fun rememberSlot(packageName: String, slot: Int) {
			if (slot == 0) winners.remove(packageName) else winners[packageName] = slot
		}

		fun slotFor(packageName: String): Int = winners[packageName] ?: 0

		const val DEVICE_MOBILE = "mobile"
		const val DEVICE_TV = "tv"

		/** RuStore answers for one device kind at a time, so anything catalogue-wide asks both. */
		val DEVICE_TYPES = listOf(DEVICE_MOBILE, DEVICE_TV)

		private const val NONCE_URL = "https://api.rustore.ru/v1/secure/nonce"
		private const val CLIENT_VERSION_NAME = "1.105.0.2"

		/** Version the signed session presents itself as — matches [CLIENT_VERSION_NAME]. */
		const val CLIENT_VER_CODE = "1105002"

		/**
		 * Unsigned fallback. RuStore validates this header as a CEILING, not a minimum:
		 * everything below 1105002 is accepted while 1105002 and above is refused with 419.
		 * So never raise this number when requests start failing — probe downwards instead.
		 */
		const val FALLBACK_VER_CODE = "1105001"

		// Constants of the RuStore client's signing protocol.
		private const val HMAC_KEY = "K+eeiCbnVFnZ71KEVal0g5siHaX6v6drh8upeLgEPoU="
		private const val CERT_SHA256 = "Zh8ggo73gN4LebxZ8mowhkMWNV8w5Pkc+hSiB5GDmRQ="
	}
}
