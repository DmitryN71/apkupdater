package com.apkupdater.util

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.content.res.Resources
import android.graphics.Typeface
import android.os.Build
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.core.content.ContextCompat
import com.apkupdater.R
import io.github.g00fy2.versioncompare.Version
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

// A clickable modifier that will disable the default ripple
fun Modifier.clickableNoRipple(onClick: () -> Unit) = this.
	clickable(MutableInteractionSource(), null, onClick = onClick)

// Launches a coroutine and executes it inside the mutex
fun CoroutineScope.launchWithMutex(
	mutex: Mutex,
	context: CoroutineContext = EmptyCoroutineContext,
	block: suspend CoroutineScope.() -> Unit
) = launch(context) {
	mutex.withLock {
		block()
	}
}

fun Boolean?.orFalse() = this ?: false

fun PackageInfo.name(context: Context) = applicationInfo?.loadLabel(context.packageManager)?.toString() ?: packageName

fun Context.getAppIcon(packageName: String) = runCatching {
	packageManager.getApplicationIcon(packageName)
}.getOrElse {
	Log.e("getAppIcon", "App not found. Uninstalled most likely.")
	ContextCompat.getDrawable(this, R.drawable.ic_root)
}

fun Context.getAppName(packageName: String): String = runCatching {
	packageManager.getPackageInfo(packageName, 0).name(this)
}.getOrDefault("")

inline fun <reified T> List<Flow<T>>.combine(crossinline block: suspend (Array<T>) -> Unit) =
	combine(this) { block(it) }

fun ByteArray.toSha1(): String = MessageDigest
	.getInstance("SHA-1")
	.digest(this)
	.joinToString(separator = "", transform = { "%02x".format(it) })

fun String.toSha1Aptoide(): String = chunked(2).joinToString(separator = ":") { it.uppercase() }

fun ByteArray.toSha256(): String = MessageDigest
	.getInstance("SHA-256")
	.digest(this)
	.joinToString(separator = "", transform = { "%02x".format(it) })

fun PackageInfo.getSignature(): ByteArray = runCatching {
	if (Build.VERSION.SDK_INT >= 28) {
		signingInfo?.apkContentsSigners?.get(0)?.toByteArray() ?: ByteArray(0)
	} else {
		@Suppress("DEPRECATION")
		signatures?.get(0)?.toByteArray() ?: ByteArray(0)
	}
}.getOrDefault(ByteArray(0))

fun PackageInfo.getSignatureSha1(): String = getSignature().toSha1()

fun PackageInfo.getSignatureSha256(): String = getSignature().toSha256()

fun millisUntilHour(hour: Int): Long {
	val calendar = Calendar.getInstance()
	if (calendar.get(Calendar.HOUR_OF_DAY) >= hour) calendar.add(Calendar.HOUR, 24)
	calendar.set(Calendar.HOUR_OF_DAY, hour)
	calendar.set(Calendar.MINUTE, 0)
	return calendar.timeInMillis - System.currentTimeMillis()
}

fun Intent.getIntentExtra(): Intent? = when {
	Build.VERSION.SDK_INT > 33 -> getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
	else -> @Suppress("DEPRECATION") getParcelableExtra(Intent.EXTRA_INTENT)
}

fun Intent.getAppId() = runCatching {
	action?.split(".")?.get(1)?.toInt()
}.getOrNull()

fun PackageManager.isAndroidTv() = hasSystemFeature(PackageManager.FEATURE_LEANBACK)

fun Context.isAndroidTv() = packageManager.isAndroidTv() ||
	(resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * The intent that opens [packageName], or null if it has no launcher entry at all.
 *
 * getLaunchIntentForPackage looks only for a CATEGORY_LAUNCHER activity, and an app made for
 * television often declares only CATEGORY_LEANBACK_LAUNCHER — so on a TV its Open button did
 * nothing at all and its "installed" notification offered no Open action. The leanback entry is
 * the fallback, never the first choice: an app that has both should open the way the phone
 * launcher would open it.
 */
fun Context.launchIntentFor(packageName: String): android.content.Intent? =
	packageManager.getLaunchIntentForPackage(packageName)
		?: packageManager.getLeanbackLaunchIntentForPackage(packageName)

/** Locale-aware medium date, e.g. "18 Jul 2026" / "18 июл. 2026". */
fun formatDate(millis: Long): String =
	java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(millis))

/**
 * Parses a source release date (ISO-8601-ish: "2026-07-15T10:20:30Z",
 * with a timezone offset, or plain "2026-07-15") into a locale-formatted date.
 * Returns "" if it can't be parsed.
 */
fun formatIsoDate(raw: String): String {
	val s = raw.trim()
	if (s.isBlank()) return ""
	val normalized = s.replace('T', ' ').substringBefore('+').substringBefore('Z').substringBefore('.').trim()
	for (pattern in listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd")) {
		val date = runCatching {
			java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
				isLenient = false
				timeZone = java.util.TimeZone.getTimeZone("UTC")
			}.parse(normalized)
		}.getOrNull()
		if (date != null) return formatDate(date.time)
	}
	return ""
}

/** Human-readable byte size, e.g. "142.5 MB". */
fun formatBytes(b: Long): String = when {
	b >= 1_073_741_824 -> "%.1f GB".format(b / 1_073_741_824.0)
	b >= 1_048_576 -> "%.1f MB".format(b / 1_048_576.0)
	b >= 1024 -> "%.0f KB".format(b / 1024.0)
	else -> "$b B"
}

/**
 * Size of leftover APK downloads — only the app's own download temp dir
 * (cache/downloads). Deliberately excludes other cache (Coil images, HTTP
 * metadata, gplayapi data) which is not ours to count or clear.
 */
fun Context.downloadCacheSizeBytes(): Long =
	File(cacheDir, "downloads").walkBottomUp().filter { it.isFile }.sumOf { it.length() }

/** Deletes the leftover APK downloads; returns bytes freed. */
fun Context.clearDownloadCacheBytes(): Long {
	val freed = downloadCacheSizeBytes()
	runCatching {
		// Recursive: half-finished downloads waiting to be resumed live in a subdirectory,
		// and clearing the cache by hand is meant to reclaim those too.
		File(cacheDir, "downloads").listFiles()?.forEach { it.deleteRecursively() }
	}
	return freed
}

fun randomUUID() = UUID.randomUUID().toString()

fun isDark() = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

fun Spanned.toAnnotatedString(): AnnotatedString = runCatching {
	buildAnnotatedString {
		val spanned = this@toAnnotatedString
		val text = spanned.toString()
		append(text)
		getSpans(0, spanned.length, Any::class.java).forEach { span ->
			val start = getSpanStart(span)
			val end = getSpanEnd(span)
			if (start < 0 || end < 0 || start > end || end > text.length) return@forEach
			when (span) {
				is StyleSpan -> when (span.style) {
					Typeface.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
					Typeface.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
					Typeface.BOLD_ITALIC -> addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), start, end)
				}
				is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
				is ForegroundColorSpan -> addStyle(SpanStyle(color = Color(span.foregroundColor)), start, end)
			}
		}
	}
}.getOrElse { AnnotatedString(this.toString()) }

fun OkHttpClient.Builder.addUserAgentInterceptor(agent: String) = addNetworkInterceptor {
	it.proceed(it.request().newBuilder().header("User-Agent", agent).build())
}

fun filterVersionTag(version: String) = version
	.replace(Regex("^\\D*"), "")
	//.replace(Regex("\\D+\$"), "") // In case we want to remove non-numeric at end too

/**
 * Compares two version names — a release tag and an installed versionName — with both put
 * through [filterVersionTag]. Negative, zero or positive, like any comparator.
 *
 * [Version] decides first. It reads `2.4.0-261013` as 2.4.0 plus a suffix, and a suffix that is
 * not alpha/beta/rc/… is ignored, so `2.4.0-261013` and `2.4.0-260818` came out EQUAL and the
 * newer one was never offered. Reported by Maximoff (2026-10-12) for his Apktool M, whose tags
 * and versionNames have that shape since he switched them to suit Obtainium; checked against the
 * library itself. So when [Version] calls two names equal and BOTH carry a plain number after
 * the dash, that number decides.
 *
 * Both, not either: a tag `1.5.0-2` against an installed `1.5.0` stays equal. An app whose
 * versionName never carries the build number would otherwise be offered the same release for
 * ever, because installing it would not change what the app reports.
 */
fun compareVersionNames(a: String, b: String): Int {
	val va = Version(filterVersionTag(a))
	val vb = Version(filterVersionTag(b))
	// A bare build stamp against a dotted version (build 188): Maximoff's Apktool M has one old
	// release tagged `v2026072802`, which read as version 2 026 072 802 and beat 2.4.0-261014, so
	// the July build was offered as an update to the October one, for good. The two shapes cannot
	// be compared, and the stamp is taken as the lower: offering nothing beats offering a downgrade
	// that never goes away. Checked against every catalogued repository: Apktool M is the only one
	// that mixes the two.
	val stampA = isBuildStamp(va)
	val stampB = isBuildStamp(vb)
	if (stampA != stampB && (if (stampA) isDotted(vb) else isDotted(va))) return if (stampA) -1 else 1
	val byLibrary = va.compareTo(vb)
	if (byLibrary != 0) return byLibrary
	val sa = numericSuffix(va.suffix) ?: return 0
	val sb = numericSuffix(vb.suffix) ?: return 0
	return sa.compareTo(sb)
}

/**
 * Non-semver date/build stamp that `Version` reads as a single huge major number:
 * - 8+ digit build stamps: `2026072802`, `20261026` (Apktool M)
 * - Hyphenated year-month tags: `2026-12-update`, `2026-11`, `2026-12-28` (Dropls)
 */
private fun isBuildStamp(version: Version): Boolean {
	if (version.subversionNumbers.size != 1) return false
	val major = version.subversionNumbers[0]
	if (major >= 10_000_000) return true
	return major in 2000..2099 && YEAR_MONTH_SUFFIX.matches(version.suffix.orEmpty())
}

private val YEAR_MONTH_SUFFIX = Regex("-(0?[1-9]|1[0-2])($|[-_].*)")

/** Two parts or more, the first of them small: `2.4.0`, `1.13`, not `2026.10.26`. */
private fun isDotted(version: Version) =
	version.subversionNumbers.size >= 2 && version.subversionNumbers[0] < 1000

/** `-261013`, `.7`, `+42` or `_3` → the number; anything else, including no suffix, → null. */
private fun numericSuffix(suffix: String?): Long? =
	NUMERIC_SUFFIX.matchEntire(suffix.orEmpty())?.groupValues?.get(1)?.toLongOrNull()

private val NUMERIC_SUFFIX = Regex("[-+._]?(\\d+)")

fun Float.to2f() = String
	.format("%.2f", this)
	.replace('.', DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator)

/**
 * Returns true if [newVersion] looks like a downgrade compared to [oldVersion].
 * Compares numeric segments left-to-right: "16.21.22" vs "16.15.10" → 21 > 15 → downgrade.
 * Returns false (not a downgrade) if either version is empty or non-parseable.
 */
fun isVersionDowngrade(oldVersion: String, newVersion: String): Boolean {
	if (oldVersion.isBlank() || newVersion.isBlank()) return false
	val oldParts = oldVersion.split(Regex("[.\\-_+]")).mapNotNull { it.filter(Char::isDigit).toLongOrNull() }
	val newParts = newVersion.split(Regex("[.\\-_+]")).mapNotNull { it.filter(Char::isDigit).toLongOrNull() }
	if (oldParts.isEmpty() || newParts.isEmpty()) return false
	val len = minOf(oldParts.size, newParts.size)
	for (i in 0 until len) {
		if (newParts[i] < oldParts[i]) return true
		if (newParts[i] > oldParts[i]) return false
	}
	return false
}

/**
 * A readable name for the package that installed an app.
 *
 * Answers the question that otherwise takes a forum round trip — "why does this never update
 * from Play?" — because the answer is usually that Play did not install it. Returns "" when
 * nothing useful is known: an empty installer covers both a sideloaded APK and a system app, and
 * labelling the latter "sideloaded" would be a lie. The system installers are mapped to "" for
 * the same reason — "com.android.packageinstaller" tells the user nothing they can act on.
 *
 * Unknown installers are returned as-is: a raw package name is still a real answer.
 */
fun installerLabel(installer: String): String = when {
	installer.isEmpty() -> ""
	// "Play", not "Google Play": it is what the source chip on every card has said since the
	// beginning, and this label now sits beside chips drawn from our own install records,
	// which carry that source name. One store, one word — two on one screen was reported.
	installer.startsWith("com.android.vending") -> "Play"
	installer.startsWith("ru.vk.store") -> "RuStore"
	installer.startsWith("org.fdroid") -> "F-Droid"
	installer.startsWith("com.aurora.store") -> "Aurora Store"
	installer.startsWith("com.apkupdater") -> "APKUpdater"
	installer.startsWith("com.amazon") -> "Amazon"
	installer.startsWith("com.huawei.appmarket") -> "AppGallery"
	installer.startsWith("com.sec.android.app.samsungapps") -> "Galaxy Store"
	installer.startsWith("com.xiaomi") || installer.startsWith("com.mi.") -> "GetApps"
	installer.endsWith("packageinstaller") -> ""
	else -> installer
}

/**
 * The system's own "App info" screen for a package: open, force stop, uninstall, permissions and
 * storage, all of which belong to Android rather than to us. Silently does nothing if no activity
 * answers, which happens on stripped-down TV builds.
 */
fun Context.openAppInfo(packageName: String) = runCatching {
	startActivity(
		Intent(
			android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
			Uri.fromParts("package", packageName, null)
		).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
	)
}.onFailure { Log.w("Extensions", "No App info screen for $packageName", it) }

/**
 * Pure check for whether [packageName] can safely be offered an Uninstall action.
 * Excludes self, missing packages ([flags] == null), and non-updated system ROM packages
 * (which Android's uninstall dialog cannot remove; updated system apps can still uninstall
 * their updates back to factory).
 */
internal fun isPackageUninstallable(
	packageName: String,
	ownPackageName: String,
	flags: Int?
): Boolean {
	if (packageName.isBlank() || packageName == ownPackageName || flags == null) return false
	val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
	val isUpdatedSystem = (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
	return !isSystem || isUpdatedSystem
}

/** ApplicationInfo flags for [packageName], or null if the package is not installed. */
fun Context.packageApplicationFlags(packageName: String): Int? = runCatching {
	packageManager.getApplicationInfo(packageName, 0).flags
}.getOrNull()

/** Whether [packageName] is currently installed and can be sent to Android's uninstall dialog. */
fun Context.canUninstallPackage(packageName: String): Boolean =
	isPackageUninstallable(packageName, this.packageName, packageApplicationFlags(packageName))

/**
 * Opens Android's native uninstall confirmation dialog for [packageName] (ACTION_DELETE).
 * Always asks the user through the system UI — never silently removes app data.
 */
fun Context.uninstallApp(packageName: String): Boolean = runCatching {
	startActivity(
		Intent(
			Intent.ACTION_DELETE,
			Uri.fromParts("package", packageName, null)
		).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
	)
	true
}.onFailure {
	Log.w("Extensions", "Could not launch uninstall dialog for $packageName", it)
}.getOrDefault(false)
