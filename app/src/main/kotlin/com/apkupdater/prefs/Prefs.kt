package com.apkupdater.prefs

import com.apkupdater.data.github.CustomGitRepo
import com.apkupdater.data.ui.InstallRecord
import com.apkupdater.data.ui.Screen
import com.apkupdater.data.ui.WatchedApp
import com.kryptoprefs.context.KryptoContext
import com.kryptoprefs.gson.json
import com.kryptoprefs.preferences.KryptoPrefs


class Prefs(
	prefs: KryptoPrefs,
	isAndroidTv: Boolean,
	/** Whether the device is in Russia — see util/DeviceCountry.kt. Decides RuStore's default. */
	inRussia: Boolean
): KryptoContext(prefs) {
	val ignoredApps = json("ignoredApps", emptyList<String>(), true)
	val ignoredVersions = json("ignoredVersions", emptyList<Int>(), true)
	/**
	 * The order of the start screen's source tiles, by Source.name (build 180). Empty until the
	 * user changes it; sources the list does not name follow in their default order, so a source
	 * added in a later version simply appears at the end.
	 */
	val sourceOrder = json("sourceOrder", emptyList<String>(), true)
	/**
	 * Search asks every source, whether or not it is switched on in Settings (build 181, asked for
	 * by WhitezRUS on 4PDA). Off by default: a source is often off for a reason — APKMirror's site
	 * search can be stopped by Cloudflare, Play signs in from a pool shared with every Aurora user
	 * — and a search of ten sources takes longer than one of four.
	 */
	val searchAllSources = boolean("searchAllSources", defValue = false, backed = true)
	val excludeSystem = boolean("excludeSystem", defValue = true, backed = true)
	val excludeDisabled = boolean("excludeDisabled", defValue = true, backed = true)
	val excludeStore = boolean("excludeStore", defValue = false, backed = true)
	val portraitColumns = int("portraitColumns", 3, true)
	val landscapeColumns = int("landscapeColumns", 6, true)
	val playTextAnimations = boolean("playTextAnimations", defValue = true, backed = true)
	// Off by default: it changes how every list in the app looks, and nobody asked for that
	// on their behalf. Whoever finds the cards too big turns it on.
	val compactCards = boolean("compactCards", defValue = false, backed = true)
	/** 0 = by name, 1 = recently updated, 2 = recently installed. See AppsSort. */
	val appsSortOrder = int("appsSortOrder", 0, true)
	val ignoreAlpha = boolean("ignoreAlpha", defValue = true, backed = true)
	val ignoreBeta = boolean("ignoreBeta", defValue = true, backed = true)
	val ignorePreRelease = boolean("ignorePreRelease", defValue = true, backed = true)
	/**
	 * On hybrid 64/32-bit devices, reject 32-bit-only builds from APKMirror and APKPure (and ask
	 * APKPure with 64-bit ABIs only). System WebView still enforces dual-ABI on hybrid devices.
	 */
	val only64Bit = boolean("only64Bit", defValue = false, backed = true)
	val useSafeStores = boolean("useSafeStores", defValue = true, backed = true)
	val useApkMirror = boolean("useApkMirror", defValue = false, backed = true)
	// Downloading from APKMirror inside the app instead of opening its page — see
	// util/ApkMirrorDownload.kt. Off by default and only switched on through a warning.
	val apkMirrorDirect = boolean("apkMirrorDirect", defValue = false, backed = true)
	val useGitHub = boolean("useGitHub", defValue = true, backed = true)
	val useGitLab = boolean("useGitLab", defValue = true, backed = true)
	val useFdroid = boolean("useFdroid", defValue = true, backed = true)
	val useIzzy = boolean("useIzzy", defValue = true, backed = true)
	val useAptoide = boolean("useAptoide", defValue = true, backed = true)
	val useApkPure = boolean("useApkPure", defValue = true, backed = true)
	val usePlay = boolean("usePlay", defValue = true, backed = true)
	// Fallback Play mode: bypass Aurora's token dispenser and use accountless device check-in.
	// Off by default (dispenser is primary with automatic fallback to direct check-in on outage)
	// and only switched on manually through a warning dialog.
	val playDirectCheckIn = boolean("playDirectCheckIn", defValue = false, backed = true)
	// On by default on a device in Russia since build 185 (util/DeviceCountry.kt), off elsewhere.
	// It was off for everyone, and a newcomer on 4PDA found no Yota, Spar or VK Messenger — all
	// in RuStore — and took the app for broken. Only the default moved: whoever switched it off
	// keeps it off, but whoever never touched it finds it on after updating, which the release
	// post says.
	val useRuStore = boolean("useRuStore", defValue = inRussia, backed = true)
	/** Set once [useRuStore]'s default has been written down — see the init block below. */
	private val ruStoreDefaultWritten = boolean("ruStoreDefaultWritten", defValue = false, backed = true)

	init {
		// The default is decided once, on the first launch of 185, and then kept. Read live it
		// could flip from one launch to the next — the mobile network's country is one of the
		// signals, and it changes when roaming — switching a source on and off under the user.
		// An explicit choice is already stored, so writing its own value back changes nothing.
		if (!ruStoreDefaultWritten.get()) {
			useRuStore.put(useRuStore.get())
			ruStoreDefaultWritten.put(true)
		}
	}
	// Off by default, like every source that is not on for everyone: it carries Russian
	// banking and state apps that left Play, and nothing at all for most other people.
	val useAppGallery = boolean("useAppGallery", defValue = false, backed = true)
	// Off by default since build 156. A launch used to start a full check of every source even
	// when the app was opened for Search or the Apps tab — spending the GitHub hourly quota and
	// Play's patience on nothing. The Updates tab now opens on a big Check button instead, and
	// whoever wants the old behaviour turns this on.
	val checkOnLaunch = boolean("checkOnLaunch", defValue = false, backed = true)
	val enableAlarm = boolean("enableAlarm", defValue = false, backed = true)
	val alarmHour = int("alarmHour", defValue = 12, backed = true)
	val alarmFrequency = int("alarmFrequency", 0, backed = true)
	val androidTvUi = boolean("androidTvUi", defValue = true, backed = true)
	val rootInstall = boolean("rootInstall", defValue = false, backed = true)
	val shizukuInstall = boolean("shizukuInstall", defValue = false, backed = true)
	val fakePlayStore = boolean("fakePlayStore", defValue = false, backed = true)
	val theme = int("theme", defValue = 0, backed = true)
	val useDynamicColor = boolean("useDynamicColor", defValue = true, backed = true)
	/** Preset key ("indigo", "blue", "teal", "green", "amber", "rose", "purple", "slate") or "#RRGGBB". */
	val accentColor = string("accentColor", defValue = "indigo", backed = true)
	/** 0 = Tonal Spot, 1 = Expressive, 2 = Vibrant, 3 = Neutral, 4 = Monochrome. */
	val paletteStyle = int("paletteStyle", defValue = 0, backed = true)
	val amoledBlack = boolean("amoledBlack", defValue = false, backed = true)
	val highContrast = boolean("highContrast", defValue = false, backed = true)
	/** 0 = by repo name (A–Z), 1 = by owner/repo (A–Z), 2 = order added. */
	val customReposSortOrder = int("customReposSortOrder", defValue = 0, backed = true)
	val cleanUpAfterInstall = boolean("cleanUpAfterInstall", defValue = true, backed = true)
	// Success only. Failures are always reported — silent failures were the single most
	// confusing thing users hit, and this switch exists to unclutter batch updates, where
	// the success popups pile up over the Cancel buttons.
	val notifyOnInstall = boolean("notifyOnInstall", defValue = true, backed = true)
	// A tree Uri from the system folder picker, empty meaning Downloads/APKUpdater. Only ever
	// written together with a persisted grant on it — see util/DownloadFolder.
	val downloadFolder = string("downloadFolder", defValue = "", backed = true)
	val lastTab = string("lastTab", defValue = Screen.Updates.route, backed = true)
	// The Play session as a JSON string, written and read with the library's own serialiser
	// (see PlayRepository). Until build 142 this was a Gson-backed object under a different
	// key; that key is simply left behind and a fresh anonymous sign-in happens once.
	val playAuthJson = string("playAuthJson", defValue = "", backed = true)
	val lastPlayCheck = long("lastPlayCheck", 0L, true)
	// Device properties are uploaded once, when the Play session is created, so a saved
	// session keeps using whatever profile it was made with. Bumping the version constant in
	// PlayRepository forces one re-auth so profile changes actually reach Play.
	val playProfileVersion = int("playProfileVersion", 0, true)
	// The random half of the id RuStore is told, kept so that every check lands in the same
	// rollout bucket — see util/RuStoreSession.kt. Re-rolled from the ⋮ menu, never derived from
	// anything real about the device.
	val ruStoreDeviceId = string("ruStoreDeviceId", defValue = "", backed = true)
	/**
	 * The random halves of the extra devices a RuStore check also asks as (build 186), kept for the
	 * same reason as [ruStoreDeviceId] and re-rolled with it — see util/RuStoreSession.kt.
	 */
	val ruStoreExtraDeviceIds = json("ruStoreExtraDeviceIds", emptyList<String>(), true)
	/** Whether a RuStore check asks as several devices (build 186). On by default. */
	val ruStoreDevicePool = boolean("ruStoreDevicePool", defValue = true, backed = true)
	/** Kept for the same reason as [ruStoreDeviceId] — see util/AppGallerySession.kt. */
	val appGalleryDeviceId = string("appGalleryDeviceId", defValue = "", backed = true)
	val ruStore404Packages = json("ruStore404Packages", emptyList<RuStore404Entry>(), true)
	val customGitRepos = json("customGitRepos", emptyList<CustomGitRepo>(), true)
	/** Where this app installed each package from. See util/InstallRecords.kt. */
	val installRecords = json("installRecords", emptyList<InstallRecord>(), true)
	/** Apps followed without being installed (build 193). Read and written by util/WatchList.kt. */
	val watchedApps = json("watchedApps", emptyList<WatchedApp>(), true)
	/** A scheduled check also announces new versions of watched apps, in a notification of its own. */
	val notifyWatched = boolean("notifyWatched", defValue = true, backed = true)
	val githubToken = string("githubToken", defValue = "", backed = true)
}
