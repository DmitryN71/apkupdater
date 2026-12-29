package com.apkupdater.viewmodel

import com.apkupdater.BuildConfig
import com.apkupdater.util.WatchList
import com.apkupdater.util.installRecordsReport

import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.apkupdater.R
import com.apkupdater.data.github.CustomGitRepo
import com.apkupdater.data.github.GitProvider
import com.apkupdater.data.github.parseRepoQuery
import com.apkupdater.data.github.parseRepoUrl
import com.apkupdater.data.snack.SnackType
import com.apkupdater.data.snack.TextSnack
import com.apkupdater.data.ui.WatchedApp
import com.apkupdater.data.ui.PlaySource
import com.apkupdater.data.ui.AppInstalled
import com.apkupdater.data.ui.SettingsUiState
import com.apkupdater.prefs.Prefs
import com.apkupdater.repository.AppsRepository
import com.apkupdater.ui.theme.isDarkTheme
import com.apkupdater.util.AppJournal
import com.apkupdater.util.Clipboard
import com.apkupdater.util.isAndroidTv
import android.os.Build
import android.util.Log
import android.content.ClipData
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.withContext
import com.apkupdater.util.CrashHandler
import com.apkupdater.util.DownloadFolder
import com.apkupdater.util.SnackBar
import com.apkupdater.util.Stringer
import com.apkupdater.util.Themer
import com.apkupdater.util.UpdatesNotification
import com.apkupdater.util.play.PlayClientProvider
import com.apkupdater.worker.UpdatesWorker
import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch


class SettingsViewModel(
    private val prefs: Prefs,
    private val notification: UpdatesNotification,
    private val workManager: WorkManager,
	private val clipboard: Clipboard,
	private val appsRepository: AppsRepository,
	private val gson: Gson = GsonBuilder().setPrettyPrinting().create(),
	private val themer: Themer,
	private val context: Context,
	private val snackBar: SnackBar,
	private val stringer: Stringer,
	private val watchList: WatchList,
	private val playClientProvider: PlayClientProvider
) : ViewModel() {

	val state = MutableStateFlow<SettingsUiState>(SettingsUiState.Settings)

	private val _installedApps = MutableStateFlow<List<AppInstalled>>(emptyList())
	val installedApps: StateFlow<List<AppInstalled>> = _installedApps

	fun loadInstalledApps() = viewModelScope.launch(Dispatchers.IO) {
		appsRepository.getApps().collectLatest { result ->
			result.onSuccess { _installedApps.value = it }
		}
	}

	private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
		if (grantResult == PackageManager.PERMISSION_GRANTED) {
			prefs.shizukuInstall.put(true)
			prefs.rootInstall.put(false)
		}
	}

	init {
		try { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) } catch (_: Exception) {}
	}

	override fun onCleared() {
		super.onCleared()
		try { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) } catch (_: Exception) {}
	}

	fun setPortraitColumns(n: Int) = prefs.portraitColumns.put(n)
	fun getPortraitColumns() = prefs.portraitColumns.get()
	fun setLandscapeColumns(n: Int) = prefs.landscapeColumns.put(n)
	fun getLandscapeColumns() = prefs.landscapeColumns.get()
	fun setPlayTextAnimations(b: Boolean) = prefs.playTextAnimations.put(b)
	fun getPlayTextAnimations() = prefs.playTextAnimations.get()
	fun setCompactCards(b: Boolean) = prefs.compactCards.put(b)
	fun getCompactCards() = prefs.compactCards.get()
	fun setIgnoreAlpha(b: Boolean) = prefs.ignoreAlpha.put(b)
	fun getIgnoreAlpha() = prefs.ignoreAlpha.get()
	fun setIgnoreBeta(b: Boolean) = prefs.ignoreBeta.put(b)
	fun getIgnoreBeta() = prefs.ignoreBeta.get()
	fun setCheckOnLaunch(b: Boolean) = prefs.checkOnLaunch.put(b)
	fun getCheckOnLaunch() = prefs.checkOnLaunch.get()
	fun setIgnorePreRelease(b: Boolean) = prefs.ignorePreRelease.put(b)
	fun getIgnorePreRelease() = prefs.ignorePreRelease.get()
	fun setOnly64Bit(b: Boolean) = prefs.only64Bit.put(b)
	fun getOnly64Bit() = prefs.only64Bit.get()
	fun getUseSafeStores() = prefs.useSafeStores.get()
	fun setUseSafeStores(b: Boolean) = prefs.useSafeStores.put(b)
	fun getUseApkMirror() = prefs.useApkMirror.get()
	fun setUseApkMirror(b: Boolean) = prefs.useApkMirror.put(b)
	fun getApkMirrorDirect() = prefs.apkMirrorDirect.get()
	fun setApkMirrorDirect(b: Boolean) = prefs.apkMirrorDirect.put(b)
	fun getUseFdroid() = prefs.useFdroid.get()
	fun setUseFdroid(b: Boolean) = prefs.useFdroid.put(b)
	fun getUseIzzy() = prefs.useIzzy.get()
	fun setUseIzzy(b: Boolean) = prefs.useIzzy.put(b)
	fun getUseGitHub() = prefs.useGitHub.get()
	fun setUseGitHub(b: Boolean) = prefs.useGitHub.put(b)
	fun getGitHubToken() = prefs.githubToken.get()
	fun setGitHubToken(token: String) = prefs.githubToken.put(token.trim())
	fun getUseGitLab() = prefs.useGitLab.get()
	fun setUseGitLab(b: Boolean) = prefs.useGitLab.put(b)
	fun getUseAptoide() = prefs.useAptoide.get()
	fun setUseAptoide(b: Boolean) = prefs.useAptoide.put(b)
	fun getUseApkPure() = prefs.useApkPure.get()
	fun setUseApkPure(b: Boolean) = prefs.useApkPure.put(b)
	fun getUsePlay() = prefs.usePlay.get()
	fun setUsePlay(b: Boolean) = prefs.usePlay.put(b)
	fun getPlayDirectCheckIn() = prefs.playDirectCheckIn.get()
	fun setPlayDirectCheckIn(b: Boolean) {
		prefs.playDirectCheckIn.put(b)
		playClientProvider.onModeChanged()
	}
	fun getUseRuStore() = prefs.useRuStore.get()
	fun setUseAppGallery(b: Boolean) = prefs.useAppGallery.put(b)
	fun getUseAppGallery() = prefs.useAppGallery.get()
	fun setUseRuStore(b: Boolean) = prefs.useRuStore.put(b)

	fun getRuStoreDevicePool() = prefs.ruStoreDevicePool.get()

	fun setRuStoreDevicePool(b: Boolean) = prefs.ruStoreDevicePool.put(b)
	fun getAndroidTvUi() = prefs.androidTvUi.get()
	fun setAndroidTvUi(b: Boolean) = prefs.androidTvUi.put(b)
	fun getEnableAlarm() = prefs.enableAlarm.get()
	fun getRootInstall() = prefs.rootInstall.get()
	fun getCleanUpAfterInstall() = prefs.cleanUpAfterInstall.get()
	fun setCleanUpAfterInstall(b: Boolean) = prefs.cleanUpAfterInstall.put(b)
	fun getNotifyOnInstall() = prefs.notifyOnInstall.get()
	fun setNotifyOnInstall(b: Boolean) = prefs.notifyOnInstall.put(b)
	fun getNotifyWatched() = prefs.notifyWatched.get()
	fun setNotifyWatched(b: Boolean) = prefs.notifyWatched.put(b)

	/**
	 * The folder shown under the setting, or null while the default is in use. A StateFlow
	 * rather than a getter because the picker returns asynchronously and the row has to catch
	 * up on its own; [refreshDownloadFolder] also re-checks the grant, which the user can
	 * revoke from system settings behind our back.
	 */
	private val _downloadFolder = MutableStateFlow(downloadFolderLabel())
	val downloadFolder: StateFlow<String?> = _downloadFolder

	private fun downloadFolderLabel(): String? {
		val uri = prefs.downloadFolder.get()
		if (uri.isEmpty()) return null
		if (!DownloadFolder.isUsable(context, uri)) {
			// The grant did not survive but the pref did: a reinstall restores prefs from
			// backup and never the grant, or the app providing the folder is gone. Left in
			// place, the pref would turn every download into the red fallback message while
			// this screen showed the default and offered no reset. Clearing it makes both
			// sides agree again. Runs at app start too, since MainScreen builds this ViewModel.
			prefs.downloadFolder.put("")
			return null
		}
		return DownloadFolder.label(context, uri)
	}

	fun refreshDownloadFolder() { _downloadFolder.value = downloadFolderLabel() }

	/**
	 * Stores the picked folder only if the grant on it actually stuck. Storing a Uri we cannot
	 * write to would show the user a folder their downloads never reach.
	 */
	fun setDownloadFolder(uri: Uri) {
		val previous = prefs.downloadFolder.get()
		if (DownloadFolder.remember(context, previous, uri)) {
			prefs.downloadFolder.put(uri.toString())
		} else {
			snackBar.snackBar(viewModelScope, TextSnack(
				stringer.get(R.string.download_folder_failed), type = SnackType.ERROR
			))
		}
		refreshDownloadFolder()
	}

	fun resetDownloadFolder() {
		DownloadFolder.release(context, prefs.downloadFolder.get())
		prefs.downloadFolder.put("")
		refreshDownloadFolder()
	}

	fun downloadFolderUnavailable() = snackBar.snackBar(viewModelScope, TextSnack(
		stringer.get(R.string.download_folder_no_picker), type = SnackType.ERROR
	))

	/** The same for a file: settings and repository lists open and save through the system picker. */
	fun filePickerUnavailable() = snackBar.snackBar(viewModelScope, TextSnack(
		stringer.get(R.string.no_file_picker), type = SnackType.ERROR
	))

	fun getAlarmHour() = prefs.alarmHour.get()
	fun getAlarmFrequency() = prefs.alarmFrequency.get()
	fun getTheme() = prefs.theme.get()

	fun setTheme(theme: Int) {
		prefs.theme.put(theme)
		themer.refresh()
	}

	fun getUseDynamicColor() = prefs.useDynamicColor.get()
	fun setUseDynamicColor(b: Boolean) {
		prefs.useDynamicColor.put(b)
		themer.refresh()
	}

	fun getAccentColor() = prefs.accentColor.get()
	fun setAccentColor(color: String) {
		prefs.accentColor.put(color)
		themer.refresh()
	}

	fun getPaletteStyle() = prefs.paletteStyle.get()
	fun setPaletteStyle(style: Int) {
		prefs.paletteStyle.put(style)
		themer.refresh()
	}

	fun getAmoledBlack() = prefs.amoledBlack.get()
	fun setAmoledBlack(b: Boolean) {
		prefs.amoledBlack.put(b)
		themer.refresh()
	}

	fun getHighContrast() = prefs.highContrast.get()
	fun setHighContrast(b: Boolean) {
		prefs.highContrast.put(b)
		themer.refresh()
	}

	fun setRootInstall(b: Boolean) {
		// Touch NO libsu here — not even the "passive" Shell.isAppGrantedRoot(). On some Treble
		// GSIs (reported: Inoi A75 / InfinityX) any contact with libsu's su path from this toggle
		// crashes the app natively, which no try/catch can stop (libsu 5.2.1's isAppGrantedRoot
		// still reaches su under the hood). Just record the user's intent. Real root access is
		// exercised only at install time (SessionInstaller.rootInstall -> Shell.cmd().exec()),
		// which returns a Boolean and fails cleanly in the normal case instead of at the toggle.
		prefs.rootInstall.put(b)
		if (b) prefs.shizukuInstall.put(false)
	}

	fun getFakePlayStore() = prefs.fakePlayStore.get()
	fun setFakePlayStore(b: Boolean) = prefs.fakePlayStore.put(b)

	fun getShizukuInstall() = prefs.shizukuInstall.get()

	fun setShizukuInstall(b: Boolean) {
		if (b) {
			try {
				if (Shizuku.pingBinder()) {
					if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
						prefs.shizukuInstall.put(true)
						prefs.rootInstall.put(false)
					} else {
						// Permission dialog shown; listener flips the pref on grant.
						Shizuku.requestPermission(0)
						prefs.shizukuInstall.put(false)
					}
				} else {
					prefs.shizukuInstall.put(false)
					snackBar.snackBar(message = TextSnack(stringer.get(R.string.shizuku_not_running), type = SnackType.ERROR))
				}
			} catch (e: Exception) {
				prefs.shizukuInstall.put(false)
				snackBar.snackBar(message = TextSnack(stringer.get(R.string.shizuku_unavailable), type = SnackType.ERROR))
			}
		} else {
			prefs.shizukuInstall.put(false)
		}
	}

	fun setAlarmFrequency(frequency: Int) {
		prefs.alarmFrequency.put(frequency)
		if (getEnableAlarm()) UpdatesWorker.launch(workManager) else UpdatesWorker.cancel(workManager)
	}

	fun setEnableAlarm(b: Boolean, launcher: ManagedActivityResultLauncher<String, Boolean>) {
		prefs.enableAlarm.put(b)
		if (b) {
			notification.checkNotificationPermission(launcher)
			UpdatesWorker.launch(workManager)
		} else {
			UpdatesWorker.cancel(workManager)
		}
	}

	fun setAlarmHour(hour: Int) {
		prefs.alarmHour.put(hour)
		if (getEnableAlarm()) UpdatesWorker.launch(workManager) else UpdatesWorker.cancel(workManager)
	}

	fun setAbout() {
		state.value = SettingsUiState.About
	}

	fun setSources() { state.value = SettingsUiState.Sources }
	fun setUpdates() { state.value = SettingsUiState.Updates }
	fun setInstall() {
		// The grant can be revoked from system settings while we are not looking, so re-check
		// it on the way in rather than trusting what was read when the ViewModel was built.
		refreshDownloadFolder()
		state.value = SettingsUiState.Install
	}
	fun setAppearance() { state.value = SettingsUiState.Appearance }
	fun setTools() { state.value = SettingsUiState.Tools }

	// Every source toggle, so the front page can say "7 of 10 enabled" without opening the list.
	// Add a source here as well as to UpdatesRepository, or the front page keeps counting the
	// old total — AppGallery was missing in 160 and the page still said "9 of 9".
	private val sourcePrefs get() = listOf(
		prefs.useGitHub, prefs.useGitLab, prefs.useApkMirror, prefs.useFdroid, prefs.useIzzy,
		prefs.useAptoide, prefs.useApkPure, prefs.usePlay, prefs.useRuStore, prefs.useAppGallery
	)

	fun getEnabledSourceCount() = sourcePrefs.count { it.get() }
	fun getSourceCount() = sourcePrefs.size

	fun setSettings() {
		state.value = SettingsUiState.Settings
	}

	fun setCustomRepos() {
		state.value = SettingsUiState.CustomRepos
	}

	fun copyAppList() = viewModelScope.launch(Dispatchers.IO) {
		appsRepository.getApps().collectLatest { apps ->
			apps.onSuccess {
				clipboard.copy(gson.toJson(it), "App List")
			}
		}
	}

	fun copyAppLogs() = viewModelScope.launch(Dispatchers.IO) {
		// Both tails only: the clipboard goes through a binder transaction that fails past about
		// a megabyte, and a full journal plus a chatty system log reaches that.
		runCatching { clipboard.copy(appLogsText(LOG_JOURNAL_CHARS, LOG_SYSTEM_CHARS), "App Logs") }
			.onFailure { Log.e("SettingsViewModel", "Copying the logs failed", it) }
	}

	/**
	 * The same report into a file the user picks (build 188), and whole: a file has no clipboard
	 * limit to trim for. Asked for by Dmitry from his car's head unit, where handing over a log
	 * meant a file manager, a new text file in Google Drive, no Paste in the menu, and a keyboard
	 * that might paste the clipboard cut short.
	 */
	fun saveAppLogs(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
		val saved = runCatching {
			context.contentResolver.openOutputStream(uri)?.use { it.write(appLogsText().toByteArray()) } != null
		}.onFailure { Log.e("SettingsViewModel", "Saving the logs failed", it) }.getOrDefault(false)
		snackBar.snackBar(viewModelScope, TextSnack(
			stringer.get(if (saved) R.string.app_logs_saved else R.string.app_logs_save_failed),
			type = if (saved) SnackType.SUCCESS else SnackType.ERROR
		))
	}

	/**
	 * The same whole report handed to the share sheet as a file (build 188), for Telegram, Google
	 * Drive or mail to take as it is. A file rather than the text, since an intent's extras cross
	 * the same binder as the clipboard. Written to the cache, where only the newest one is kept.
	 */
	fun shareAppLogs() = viewModelScope.launch(Dispatchers.IO) {
		val name = appLogsFileName()
		val uri = runCatching {
			val dir = File(context.cacheDir, SHARED_DIR).apply { mkdirs() }
			dir.listFiles()?.forEach { it.delete() }
			val file = File(dir, name).apply { writeText(appLogsText()) }
			FileProvider.getUriForFile(context, "${context.packageName}.files", file)
		}.onFailure { Log.e("SettingsViewModel", "Writing the logs for sharing failed", it) }.getOrNull()
		if (uri == null) {
			snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.app_logs_save_failed), type = SnackType.ERROR))
			return@launch
		}
		val send = Intent(Intent.ACTION_SEND).apply {
			type = "text/plain"
			putExtra(Intent.EXTRA_STREAM, uri)
			putExtra(Intent.EXTRA_SUBJECT, name)
			// The read grant reaches the app chosen through the chooser by ClipData, not by the
			// extra alone.
			clipData = ClipData.newRawUri(name, uri)
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		val chooser = Intent.createChooser(send, stringer.get(R.string.share_app_logs))
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		withContext(Dispatchers.Main) {
			runCatching { context.startActivity(chooser) }.onFailure {
				Log.e("SettingsViewModel", "No share sheet", it)
				snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.no_share_target), type = SnackType.ERROR))
			}
		}
	}

	/** `apkupdater-log-20261026-1758.txt`: sortable, and says when it was taken. */
	fun appLogsFileName(): String =
		"apkupdater-log-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".txt"

	/**
	 * What Copy App Logs, Save and Send hand over: header, install records, the journal, the
	 * system log. Only the clipboard asks for tails ([journalChars], [systemChars]).
	 */
	private fun appLogsText(journalChars: Int = Int.MAX_VALUE, systemChars: Int = Int.MAX_VALUE): String {
		val data = runCatching { Runtime.getRuntime().exec("logcat -d").inputStream.use { it.readBytes() } }
			.onFailure { Log.e("SettingsViewModel", "Reading the system log failed", it) }
			.getOrDefault(ByteArray(0))
		// Our own record of where each app was installed from leads the dump, because "where
		// did you install it from?" is the question every forum report starts with and the
		// reporter usually cannot answer. Ahead of the log, which is long.
		val records = prefs.installRecordsReport().ifEmpty { "(none)" }
		// The device and how the app installs (build 186): every report had to ask for these.
		val method = when {
			prefs.rootInstall.get() -> "root"
			prefs.shizukuInstall.get() -> "Shizuku (" + (if (runCatching { Shizuku.pingBinder() }.getOrDefault(false)) "running" else "not running") + ")"
			else -> "standard installer"
		}
		val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), " +
			"${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}${if (context.isAndroidTv()) ", TV" else ""}"
		// The app's own journal, which does not depend on the ROM letting us read the system log
		// — two reports came back with an empty one. See util/AppJournal.kt.
		val journal = AppJournal.read().takeLast(journalChars).ifEmpty { "(empty)\n" }
		val log = data.decodeToString().takeLast(systemChars).ifBlank { "(empty: this ROM does not let apps read the system log)\n" }
		val header = "APKUpdater ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
			"Device: $device\nInstalls with: $method\n\n" +
			"Installed by APKUpdater, newest first:\n$records\n\n" +
			"Journal:\n$journal\nSystem log:\n"
		return header + log
	}

	// Crash report captured by CrashHandler on the previous run (see util/CrashHandler.kt).
	fun hasCrashReport() = CrashHandler.file(context).exists()

	fun copyCrashReport() = viewModelScope.launch(Dispatchers.IO) {
		val file = CrashHandler.file(context)
		if (file.exists()) clipboard.copy(file.readText(), "Crash report")
	}

	fun getIgnoredVersionsCount(): Int = prefs.ignoredVersions.get().size

	fun clearIgnoredVersions() = prefs.ignoredVersions.put(emptyList())

	fun getCustomGitRepos(): List<CustomGitRepo> = prefs.customGitRepos.get()

	private val _customReposSortOrder = MutableStateFlow(prefs.customReposSortOrder.get())
	val customReposSortOrder: StateFlow<Int> = _customReposSortOrder

	fun setCustomReposSortOrder(order: Int) {
		prefs.customReposSortOrder.put(order)
		_customReposSortOrder.value = order
	}

	fun sortCustomGitRepos(repos: List<CustomGitRepo>, order: Int): List<CustomGitRepo> = when (order) {
		0 -> repos.sortedWith(compareBy({ it.repo.lowercase() }, { it.user.lowercase() }))
		1 -> repos.sortedWith(compareBy({ it.user.lowercase() }, { it.repo.lowercase() }))
		else -> repos
	}

	private val _customReposRevision = MutableStateFlow(0)

	/** Bumped when the stored list changes outside the screen's own edits — an import. */
	val customReposRevision: StateFlow<Int> = _customReposRevision

	fun refreshCustomRepos() {
		_customReposRevision.value++
	}

	fun addCustomGitRepo(
		url: String,
		installedPkgName: String = "",
		releaseInclude: String = "",
		releaseExclude: String = ""
	): Boolean {
		val repo = parseRepoUrl(url) ?: return false
		val current = prefs.customGitRepos.get()
		val inc = releaseInclude.trim().ifEmpty { null }
		val exc = releaseExclude.trim().ifEmpty { null }
		if (current.any { it.user == repo.user && it.repo == repo.repo }) return true
		prefs.customGitRepos.put(
			current + repo.copy(
				installedPackageName = installedPkgName,
				releaseInclude = inc,
				releaseExclude = exc
			)
		)
		return true
	}

	fun updateCustomGitRepo(
		id: String,
		url: String,
		installedPkgName: String,
		releaseInclude: String = "",
		releaseExclude: String = ""
	): Boolean {
		val parsed = parseRepoUrl(url) ?: return false
		val current = prefs.customGitRepos.get()
		val inc = releaseInclude.trim().ifEmpty { null }
		val exc = releaseExclude.trim().ifEmpty { null }
		prefs.customGitRepos.put(current.map {
			if (it.id == id) {
				parsed.copy(
					id = id,
					installedPackageName = installedPkgName,
					releaseInclude = inc,
					releaseExclude = exc
				)
			} else it
		})
		return true
	}

	fun removeCustomGitRepo(id: String) {
		val current = prefs.customGitRepos.get()
		prefs.customGitRepos.put(current.filterNot { it.id == id })
	}

	fun exportConfig(): String {
		val config = JsonObject().apply {
			addProperty("excludeSystem", prefs.excludeSystem.get())
			addProperty("excludeDisabled", prefs.excludeDisabled.get())
			addProperty("excludeStore", prefs.excludeStore.get())
			addProperty("playTextAnimations", prefs.playTextAnimations.get())
			addProperty("compactCards", prefs.compactCards.get())
			addProperty("ignoreAlpha", prefs.ignoreAlpha.get())
			addProperty("ignoreBeta", prefs.ignoreBeta.get())
			addProperty("ignorePreRelease", prefs.ignorePreRelease.get())
			addProperty("useSafeStores", prefs.useSafeStores.get())
			addProperty("useApkMirror", prefs.useApkMirror.get())
			addProperty("useGitHub", prefs.useGitHub.get())
			addProperty("useGitLab", prefs.useGitLab.get())
			addProperty("useFdroid", prefs.useFdroid.get())
			addProperty("useIzzy", prefs.useIzzy.get())
			addProperty("useAptoide", prefs.useAptoide.get())
			addProperty("useApkPure", prefs.useApkPure.get())
			addProperty("usePlay", prefs.usePlay.get())
			addProperty("useRuStore", prefs.useRuStore.get())
			addProperty("useAppGallery", prefs.useAppGallery.get())
			addProperty("checkOnLaunch", prefs.checkOnLaunch.get())
			addProperty("enableAlarm", prefs.enableAlarm.get())
			addProperty("alarmHour", prefs.alarmHour.get())
			addProperty("alarmFrequency", prefs.alarmFrequency.get())
			addProperty("rootInstall", prefs.rootInstall.get())
			addProperty("shizukuInstall", prefs.shizukuInstall.get())
			addProperty("fakePlayStore", prefs.fakePlayStore.get())
			addProperty("theme", prefs.theme.get())
			addProperty("cleanUpAfterInstall", prefs.cleanUpAfterInstall.get())
			addProperty("notifyOnInstall", prefs.notifyOnInstall.get())
			addProperty("githubToken", prefs.githubToken.get())
			add("ignoredApps", gson.toJsonTree(prefs.ignoredApps.get()))
			add("sourceOrder", gson.toJsonTree(prefs.sourceOrder.get()))
			addProperty("searchAllSources", prefs.searchAllSources.get())
			add("customGitRepos", gson.toJsonTree(prefs.customGitRepos.get()))
			addProperty("ruStoreDevicePool", prefs.ruStoreDevicePool.get())
			addProperty("notifyWatched", prefs.notifyWatched.get())
			add("watchedApps", gson.toJsonTree(watchList.apps.value))
		}
		return gson.toJson(config)
	}

	fun exportConfigToUri(uri: Uri): Boolean = runCatching {
		context.contentResolver.openOutputStream(uri)?.use { stream ->
			stream.write(exportConfig().toByteArray())
		}
		true
	}.getOrElse { false }

	fun importConfigFromUri(uri: Uri): Boolean = runCatching {
		val json = context.contentResolver.openInputStream(uri)?.use { stream ->
			stream.bufferedReader().readText()
		} ?: return false
		importConfig(json)
	}.getOrElse { false }

	private fun importConfig(json: String): Boolean = runCatching {
		val obj = JsonParser.parseString(json).asJsonObject
		obj.get("excludeSystem")?.asBoolean?.let { prefs.excludeSystem.put(it) }
		obj.get("excludeDisabled")?.asBoolean?.let { prefs.excludeDisabled.put(it) }
		obj.get("excludeStore")?.asBoolean?.let { prefs.excludeStore.put(it) }
		obj.get("playTextAnimations")?.asBoolean?.let { prefs.playTextAnimations.put(it) }
		obj.get("compactCards")?.asBoolean?.let { prefs.compactCards.put(it) }
		obj.get("ignoreAlpha")?.asBoolean?.let { prefs.ignoreAlpha.put(it) }
		obj.get("ignoreBeta")?.asBoolean?.let { prefs.ignoreBeta.put(it) }
		obj.get("ignorePreRelease")?.asBoolean?.let { prefs.ignorePreRelease.put(it) }
		obj.get("useSafeStores")?.asBoolean?.let { prefs.useSafeStores.put(it) }
		obj.get("useApkMirror")?.asBoolean?.let { prefs.useApkMirror.put(it) }
		obj.get("useGitHub")?.asBoolean?.let { prefs.useGitHub.put(it) }
		obj.get("useGitLab")?.asBoolean?.let { prefs.useGitLab.put(it) }
		obj.get("useFdroid")?.asBoolean?.let { prefs.useFdroid.put(it) }
		obj.get("useIzzy")?.asBoolean?.let { prefs.useIzzy.put(it) }
		obj.get("useAptoide")?.asBoolean?.let { prefs.useAptoide.put(it) }
		obj.get("useApkPure")?.asBoolean?.let { prefs.useApkPure.put(it) }
		obj.get("usePlay")?.asBoolean?.let { prefs.usePlay.put(it) }
		obj.get("useRuStore")?.asBoolean?.let { prefs.useRuStore.put(it) }
		obj.get("useAppGallery")?.asBoolean?.let { prefs.useAppGallery.put(it) }
		obj.get("checkOnLaunch")?.asBoolean?.let { prefs.checkOnLaunch.put(it) }
		obj.get("enableAlarm")?.asBoolean?.let { prefs.enableAlarm.put(it) }
		obj.get("alarmHour")?.asInt?.let { prefs.alarmHour.put(it) }
		obj.get("alarmFrequency")?.asInt?.let { prefs.alarmFrequency.put(it) }
		obj.get("rootInstall")?.asBoolean?.let { prefs.rootInstall.put(it) }
		obj.get("shizukuInstall")?.asBoolean?.let { prefs.shizukuInstall.put(it) }
		obj.get("fakePlayStore")?.asBoolean?.let { prefs.fakePlayStore.put(it) }
		obj.get("theme")?.asInt?.let { prefs.theme.put(it); themer.setTheme(isDarkTheme(it)) }
		obj.get("cleanUpAfterInstall")?.asBoolean?.let { prefs.cleanUpAfterInstall.put(it) }
		obj.get("notifyOnInstall")?.asBoolean?.let { prefs.notifyOnInstall.put(it) }
		obj.get("githubToken")?.asString?.let { prefs.githubToken.put(it) }
		obj.get("ignoredApps")?.let {
			prefs.ignoredApps.put(gson.fromJson(it, Array<String>::class.java).toList())
		}
		obj.get("searchAllSources")?.asBoolean?.let { prefs.searchAllSources.put(it) }
		obj.get("sourceOrder")?.let {
			prefs.sourceOrder.put(gson.fromJson(it, Array<String>::class.java).toList())
		}
		// Merged, not replaced (build 186): importing an older file used to drop every repository
		// added since. Asked for on 4PDA.
		obj.get("customGitRepos")?.let {
			mergeCustomGitRepos(gson.fromJson(it, Array<CustomGitRepo?>::class.java).filterNotNull())
		}
		obj.get("ruStoreDevicePool")?.asBoolean?.let { prefs.ruStoreDevicePool.put(it) }
		obj.get("notifyWatched")?.asBoolean?.let { prefs.notifyWatched.put(it) }
		// Merged like the repositories: a file from another device adds what it follows, and an app
		// already watched here keeps the version it was last seen at here.
		obj.get("watchedApps")?.let {
			watchList.merge(gson.fromJson(it, Array<WatchedApp?>::class.java).filterNotNull())
		}
		true
	}.getOrElse { false }

	/**
	 * Reads App Watcher's export (build 193) into the watchlist: its "apps" array, each with
	 * packageName, title, iconUrl and the version it last saw. That version becomes the one seen
	 * here, so only what comes after it is news. Null when the file is not such a list.
	 */
	fun importAppWatcherFromUri(uri: Uri): WatchList.ImportResult? = runCatching {
		val json = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
			?: return null
		val apps = JsonParser.parseString(json).asJsonObject.getAsJsonArray("apps") ?: return null
		val now = System.currentTimeMillis()
		val entries = apps.mapNotNull { element ->
			val app = element as? JsonObject ?: return@mapNotNull null
			// 2 is App Watcher's STATUS_DELETED (entities/App.kt): taken off its list.
			if (app.text("status") == "2") return@mapNotNull null
			val packageName = app.text("packageName").ifEmpty { app.text("id") }
			if (packageName.isEmpty()) return@mapNotNull null
			WatchedApp(
				packageName = packageName,
				name = app.text("title"),
				iconUrl = app.text("iconUrl").takeIf { it.startsWith("http") }.orEmpty(),
				seenVersion = app.text("versionName"),
				seenVersionCode = app.text("versionCode").toLongOrNull() ?: 0L,
				seenAt = now,
				// App Watcher follows Google Play only.
				source = PlaySource.name,
				addedAt = now
			)
		}
		if (entries.isEmpty()) null else watchList.import(entries)
	}.getOrNull()

	private fun JsonObject.text(name: String): String =
		get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

	/**
	 * Adds [incoming] to the custom repositories and returns (added, already there). A repository
	 * is already there when the host and owner/repo match, letter case aside; one of those keeps
	 * its entry, and takes the file's linked app only when it had none of its own.
	 */
	fun mergeCustomGitRepos(incoming: List<CustomGitRepo>): Pair<Int, Int> {
		val current = prefs.customGitRepos.get().toMutableList()
		var added = 0
		var known = 0
		// Rebuilt field by field: Gson fills a field missing from the file with null whatever
		// Kotlin's types say, and a hand-edited file may well lack some.
		val clean = incoming.mapNotNull { raw ->
			val user: String? = raw.user
			val name: String? = raw.repo
			val platform: GitProvider? = raw.platform
			val app: String? = raw.installedPackageName
			val inc = raw.releaseInclude?.trim()?.ifEmpty { null }
			val exc = raw.releaseExclude?.trim()?.ifEmpty { null }
			if (user.isNullOrBlank() || name.isNullOrBlank()) null
			else CustomGitRepo(platform ?: GitProvider.GITHUB, user, name, "$user/$name", app.orEmpty(), releaseInclude = inc, releaseExclude = exc)
		}
		clean.forEach { repo ->
			val index = current.indexOfFirst {
				it.platform == repo.platform && it.user.equals(repo.user, true) && it.repo.equals(repo.repo, true)
			}
			if (index >= 0) {
				known++
				val existing = current[index]
				val ownApp: String? = existing.installedPackageName
				val ownInc: String? = existing.releaseInclude
				val ownExc: String? = existing.releaseExclude
				val updated = existing.copy(
					installedPackageName = if (ownApp.isNullOrEmpty()) repo.installedPackageName else existing.installedPackageName,
					releaseInclude = if (ownInc.isNullOrBlank()) repo.releaseInclude else existing.releaseInclude,
					releaseExclude = if (ownExc.isNullOrBlank()) repo.releaseExclude else existing.releaseExclude
				)
				if (updated != existing) current[index] = updated
			} else {
				// A new id: one from another phone's file could collide with an entry here.
				current += repo.copy(id = java.util.UUID.randomUUID().toString())
				added++
			}
		}
		prefs.customGitRepos.put(current)
		return added to known
	}

	/**
	 * The custom repositories as plain text (build 186): one link per line, then the linked app's
	 * package if there is one. Readable, and pasteable into a forum post — which is how such
	 * lists get shared — and read back by [importCustomReposFromUri].
	 */
	private fun customReposText(): String = prefs.customGitRepos.get().joinToString("") { repo ->
		val host = if (repo.platform == GitProvider.GITHUB) "github.com" else "gitlab.com"
		val app = if (repo.installedPackageName.isNotEmpty()) " ${repo.installedPackageName}" else ""
		"https://$host/${repo.user}/${repo.repo}$app\n"
	}

	/** Writes [customReposText] to [uri]; the number written, or null when it failed. */
	fun exportCustomReposToUri(uri: Uri): Int? = runCatching {
		context.contentResolver.openOutputStream(uri)?.use { it.write(customReposText().toByteArray()) }
			?: return null
		prefs.customGitRepos.get().size
	}.getOrNull()

	/**
	 * Adds the repositories in [uri] to the list — (added, already there), or null when nothing
	 * in it could be read. Takes the list [exportCustomReposToUri] writes, any text with one link
	 * or `owner/repo` per line, or a whole settings file, from which only the repositories are
	 * taken; nothing else in it is touched.
	 */
	fun importCustomReposFromUri(uri: Uri): Pair<Int, Int>? = runCatching {
		val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
			?: return null
		val repos = parseCustomRepos(text)
		if (repos.isEmpty()) null else mergeCustomGitRepos(repos)
	}.getOrNull()

	private fun parseCustomRepos(text: String): List<CustomGitRepo> {
		val trimmed = text.removePrefix("\uFEFF").trim()
		if (trimmed.startsWith("{")) {
			val array = JsonParser.parseString(trimmed).asJsonObject.get("customGitRepos") ?: return emptyList()
			return gson.fromJson(array, Array<CustomGitRepo?>::class.java).filterNotNull()
		}
		if (trimmed.startsWith("[")) {
			// `null` elements are dropped: Gson keeps them, and the merge would trip on one.
			return gson.fromJson(trimmed, Array<CustomGitRepo?>::class.java).filterNotNull()
		}
		return trimmed.lines().mapNotNull { line ->
			val tokens = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
			val first = tokens.firstOrNull()?.takeUnless { it.startsWith("#") } ?: return@mapNotNull null
			// A link, or a bare owner/repo, which is GitHub's (the first provider parseRepoQuery
			// offers for it).
			val repo = parseRepoQuery(first).firstOrNull() ?: return@mapNotNull null
			// `github.com/owner` — an owner's page, no repository — reads as owner/repo too.
			if (repo.user.lowercase().removePrefix("www.") in HOSTS) return@mapNotNull null
			val app = tokens.getOrNull(1)?.takeIf { Regex("^[A-Za-z][\\w]*(\\.[A-Za-z][\\w]*)+$").matches(it) }
			if (app != null) repo.copy(installedPackageName = app) else repo
		}
	}

	private companion object {
		const val LOG_JOURNAL_CHARS = 150_000
		const val LOG_SYSTEM_CHARS = 200_000
		/** Under cacheDir, and named in res/xml/shared_files.xml for the FileProvider. */
		const val SHARED_DIR = "shared"
		val HOSTS = setOf("github.com", "gitlab.com")
	}

}
