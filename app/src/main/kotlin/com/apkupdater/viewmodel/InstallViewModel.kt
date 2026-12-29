package com.apkupdater.viewmodel

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.material3.SnackbarDuration
import androidx.compose.ui.platform.UriHandler
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apkupdater.R
import com.apkupdater.data.snack.SnackType
import com.apkupdater.data.snack.TextSnack
import com.apkupdater.data.ui.ApkMirrorSource
import com.apkupdater.data.rustore.RuStoreDownloadRequest
import com.apkupdater.data.rustore.toLink
import com.apkupdater.data.ui.AppInstallProgress
import com.apkupdater.data.ui.AppInstallStatus
import com.apkupdater.data.ui.AppUpdate
import com.apkupdater.data.ui.Link
import com.apkupdater.data.ui.RuStoreSource
import com.apkupdater.prefs.Prefs
import com.apkupdater.service.RuStoreService
import com.apkupdater.util.ApkMirrorDownload
import com.apkupdater.util.AppJournal
import com.apkupdater.util.RuStoreSession
import com.apkupdater.util.AppVisibility
import com.apkupdater.util.BackgroundInstaller
import com.apkupdater.util.DownloadFolder
import com.apkupdater.util.Downloader
import com.apkupdater.util.randomUUID
import com.apkupdater.util.InstallLog
import com.apkupdater.util.SessionInstaller
import com.apkupdater.util.UpdatesNotification
import com.apkupdater.util.canUninstallPackage
import com.apkupdater.util.installErrorResId
import com.apkupdater.util.SnackBar
import com.apkupdater.util.Stringer
import com.apkupdater.util.uninstallApp
import com.aurora.gplayapi.PlayException
import com.aurora.gplayapi.model.AppFile
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap


abstract class InstallViewModel(
    protected val downloader: Downloader,
    private val installer: SessionInstaller,
    private val prefs: Prefs,
    protected val snackBar: SnackBar,
    protected val stringer: Stringer,
    protected val installLog: InstallLog,
    private val ruStoreService: RuStoreService,
    protected val context: Context,
    protected val background: BackgroundInstaller,
    protected val notification: UpdatesNotification,
    private val apkMirror: ApkMirrorDownload
): ViewModel() {

    /**
     * Whether a *successful* install announces itself. Opt-out via Settings, because during a
     * batch update the success popups stack up over the Cancel buttons. Failures ignore this —
     * silent failures are what confused users in the first place.
     */
    protected fun notifyOnInstall() = prefs.notifyOnInstall.get()

    /** After a background install, show a "installed — Open?" notification. */
    protected fun notifyInstalledIfBackground(update: AppUpdate) {
        if (!AppVisibility.foreground && notifyOnInstall()) {
            notification.showInstallSuccessNotification(update.packageName, update.name, update.id)
        }
    }

    /**
     * [notificationPermission] is asked for here, at the first Update tap, and nowhere else.
     * Until now the only thing that ever requested POST_NOTIFICATIONS was the scheduled-check
     * switch, so for anyone who never turned that on every notification this app posts was
     * silently dropped by the system — including the install confirmation, which is what left
     * cards stuck at "Cancel 100%". Fire-and-forget: the dialog appears over the app while the
     * download runs, and the answer is in long before anything needs to be posted.
     */
    fun install(
        update: AppUpdate,
        uriHandler: UriHandler,
        notificationPermission: ManagedActivityResultLauncher<String, Boolean>? = null
    ) {
        notificationPermission?.let { notification.checkNotificationPermission(it) }
        // Clear whatever the LAST attempt on this app left in the shade. It has to happen
        // here, when a new attempt starts — doing it in finishInstall() cancelled the success
        // notification that had just been posted a line earlier, because both use the same id.
        // By name as well as by id: the id encodes the version, so a failure recorded before a
        // newer version appeared is filed under an id this update no longer has.
        notification.cancelInstallNotification(update.id)
        notification.cancelFailureFor(update.name)
        // Some releases have no directly downloadable APK (e.g. a GitLab project that only
        // publishes source archives). Without this, Update silently did nothing and Download
        // failed deep inside OkHttp — open the release page so the user can still get it.
        val link = update.link
        if (link is Link.Url && link.link.isBlank()) {
            snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.no_direct_download)))
            if (update.sourceUrl.isNotEmpty()) uriHandler.openUri(update.sourceUrl)
            return
        }
        // APKMirror opens its page in the browser unless the user switched on in-app downloads,
        // and even then only for a variant page — see isApkMirrorDirect.
        // Also when APKMirror has just refused this app's pages (build 184): asking again would
        // only be refused again, and in the browser the person can pass the check themselves.
        if (update.source == ApkMirrorSource && (!isApkMirrorDirect(update) || isApkMirrorPaused(update))) {
            uriHandler.openUri((update.link as Link.Url).link)
            return
        }
        if (isAlreadyUpToDate(update)) {
            snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.already_up_to_date)))
            return
        }
        val method = when {
            prefs.rootInstall.get() -> "root"
            prefs.shizukuInstall.get() -> "Shizuku"
            else -> "standard installer"
        }
        AppJournal.add("Install", "${update.name} (${update.packageName}) ${update.oldVersion} -> ${update.version} from ${update.source.name}, $method")
        if (prefs.rootInstall.get()) {
            downloadAndRootInstall(update)
        } else if (prefs.shizukuInstall.get()) {
            installWithShizuku(update)
        } else {
            downloadAndInstall(update)
        }
    }

    /**
     * Shizuku is asked whether it can install BEFORE anything is downloaded (build 183). When it
     * cannot — not running, typically after a reboot, or its permission withdrawn — the update
     * goes through Android's standard installer instead of failing after the whole download.
     *
     * Not with "Set Installer as Play Store" on: only Shizuku can record Play as the installer,
     * and an app some user wants to look Play-installed must not quietly stop looking it. That
     * case is refused, before any download, with a sentence saying why.
     */
    private fun installWithShizuku(update: AppUpdate) {
        // The card takes its Cancel at the tap: a Shizuku that is down is given a moment to
        // answer, and a second tap meanwhile would have started a second install of the app.
        startDownloadProgress(update.id)
        shizukuChecks += update.id
        viewModelScope.launch {
            val ready = installer.shizukuReady()
            // Cancelled while Shizuku was being asked: userCancelInstall has reset the card.
            if (!shizukuChecks.remove(update.id)) return@launch
            when {
                ready -> downloadAndShizukuInstall(update)
                prefs.fakePlayStore.get() -> {
                    AppJournal.add("Install", "Shizuku not available, Play Store installer set: refused ${update.packageName}")
                    finishDownloadProgress(update.id)
                    noteShizukuOnce(R.string.shizuku_down_play_installer, SnackType.ERROR)
                }
                // checkPermission opens the "install unknown apps" screen when that is missing,
                // which a Shizuku user may never have needed; the standard path asks it again,
                // harmlessly, once it is granted.
                !installer.checkPermission() -> finishDownloadProgress(update.id)
                else -> {
                    AppJournal.add("Install", "Shizuku not available: standard installer for ${update.packageName}")
                    noteShizukuOnce(R.string.shizuku_fallback, SnackType.INFO)
                    downloadAndInstall(update)
                }
            }
        }
    }

    /**
     * Cards whose Shizuku check is still running. Cancel pressed meanwhile has no download to
     * stop yet — it takes the card out of here instead, and the check then ends without starting
     * one. Without this, Cancel answered "too late to cancel" and the install went ahead.
     */
    private val shizukuChecks: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    /**
     * One message per batch, not one per card: "Update all" sends every card through here within
     * a moment, and fifteen identical toasts would bury the Cancel buttons. Shared by both screens.
     */
    private fun noteShizukuOnce(text: Int, type: SnackType) {
        val now = SystemClock.elapsedRealtime()
        if (lastShizukuNote != 0L && now - lastShizukuNote < SHIZUKU_NOTE_GAP_MS) return
        lastShizukuNote = now
        snackBar.snackBar(viewModelScope, TextSnack(stringer.get(text), type = type))
    }

    /**
     * The second half of the Shizuku fallback: Shizuku went away while [files] were downloading.
     * Rather than throw the download away, the files go to the standard installer — whose result
     * then arrives like any standard install's, through InstallReceiver. Returns true when the
     * install was taken over or stopped here, and the caller must not go on to Shizuku.
     */
    protected suspend fun shizukuGoneAfterDownload(
        id: Int,
        name: String,
        packageName: String,
        link: Link,
        files: List<File>
    ): Boolean {
        if (installer.shizukuReady()) return false
        AppJournal.add("Install", "Shizuku went away during the download of $packageName")
        if (prefs.fakePlayStore.get() || !installer.checkPermission()) {
            files.forEach { it.delete() }
            reportFailure(name, stringer.get(
                if (prefs.fakePlayStore.get()) R.string.shizuku_down_play_installer else R.string.shizuku_fallback_permission
            ), id)
            installLog.emitProgress(AppInstallProgress(id, 0L))
            cancelInstall(id)
            return true
        }
        noteShizukuOnce(R.string.shizuku_fallback, SnackType.INFO)
        installer.installDownloaded(id, packageName, files, archive = link is Link.Xapk)
        return true
    }

    /**
     * Whether this APKMirror update is downloaded by the app rather than opened in the browser:
     * only with the switch in Settings on, and only for a variant page, which is what the update
     * check links to. A search result links to a release page, where a person picks the variant.
     */
    fun isApkMirrorDirect(update: AppUpdate): Boolean = update.source == ApkMirrorSource &&
        prefs.apkMirrorDirect.get() &&
        (update.link as? Link.Url)?.link?.let { ApkMirrorDownload.isVariantPage(it) } == true

    /** A direct APKMirror download whose app APKMirror refused moments ago. See ApkMirrorDownload. */
    fun isApkMirrorPaused(update: AppUpdate): Boolean = isApkMirrorDirect(update) &&
        apkMirror.isAppPaused((update.link as Link.Url).link)

    fun getInstalledVersionCode(packageName: String): Long = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            context.packageManager.getPackageInfo(packageName, 0).longVersionCode
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0).versionCode.toLong()
        }
    }.getOrElse { 0L }

    /** Returns true if the installed versionCode is already >= what we're about to install. */
    private fun isAlreadyUpToDate(update: AppUpdate): Boolean {
        if (update.versionCode <= 0L) return false
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageInfo(update.packageName, 0).longVersionCode
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(update.packageName, 0).versionCode.toLong()
            }
        }.getOrElse { return false }
        return installed >= update.versionCode
    }

    /**
     * [resolveLink] for the install paths, which run in the background scope: that scope has no
     * exception handler, so a throw here would take the whole app down. A failure is reported,
     * the card is reset, and null tells the caller to stop.
     */
    protected suspend fun resolveLinkOrReport(update: AppUpdate): Link? = runCatching {
        resolveLink(update)
    }.getOrElse {
        Log.e("InstallViewModel", "Could not get a download for ${update.packageName}", it)
        installLog.emitProgress(AppInstallProgress(update.id, 0L))
        snackInstallFailure(update.name, it, update.id, update.packageName)
        cancelInstall(update.id)
        null
    }

    /**
     * The link to download now. [singleFile]: one installable APK is needed, not parts to install
     * together — for saving to a folder. Root asks for one as well, see the RuStore branch.
     */
    protected suspend fun resolveLink(update: AppUpdate, singleFile: Boolean = false): Link {
        // Walked at install time, never at check time: the file link APKMirror hands out is
        // signed and short-lived. Unlike RuStore below, a failure THROWS — falling back to the
        // page link would download a web page and try to install it.
        if (isApkMirrorDirect(update)) {
            val page = update.link as Link.Url
            // Asked before each request: a chain queued behind others is dropped the moment its
            // card is cancelled or the setting is switched off, instead of walking all three pages.
            val resolved = apkMirror.resolve(page.link) {
                downloader.isCancelled(update.id) || !prefs.apkMirrorDirect.get()
            }
            return if (resolved.bundle) Link.Xapk(resolved.url, page.size) else Link.Url(resolved.url, page.size)
        }
        // Every other APKMirror link is a web page. The screens route those to the browser, and
        // this makes sure no future path can hand one to an installer or save it as an APK.
        if (update.source == ApkMirrorSource) {
            throw ApkMirrorDownload.Failure(R.string.apkmirror_failed, "Not a direct APKMirror download: ${update.link}")
        }
        if (update.source == RuStoreSource && (update.link is Link.Url || update.link is Link.Splits)) {
            return runCatching {
                // As the device that found this version (build 186): RuStore offers a version
                // to some device ids only, and asked as another it would hand out the old one.
                val slot = RuStoreSession.slotFor(update.packageName)
                // RuStore answers for one device kind at a time, so try both: a TV app is a 404
                // for a "mobile" request and a phone app is a 404 for a "tv" one.
                val (appInfo, deviceType) = RuStoreSession.DEVICE_TYPES
                    .firstNotNullOfOrNull { type ->
                        runCatching { ruStoreService.getAppInfo(update.packageName, type, slot) }
                            .getOrNull()
                            ?.takeIf { it.code == "OK" && it.body.appId != 0L }
                            ?.let { it to type }
                    } ?: (null to RuStoreSession.DEVICE_MOBILE)

                // Older than the card says — the device the check used is gone (a re-roll since)
                // or the rollout was pulled. The link the check fetched is for the card's version;
                // a fresh one here would install something older than the card promised.
                if (appInfo != null && update.versionCode > 0 && appInfo.body.versionCode < update.versionCode) {
                    Log.w("InstallViewModel", "RuStore now offers ${appInfo.body.versionCode} of ${update.packageName}, the card ${update.versionCode}; keeping the check's link")
                    return@runCatching update.link
                }
                if (appInfo != null) {
                    // In the parts this device needs (build 189), unless they cannot be installed
                    // together: root installs a single APK with pm, and a saved file must be one.
                    val whole = singleFile || prefs.rootInstall.get()
                    val request = RuStoreDownloadRequest(appInfo.body.appId, withoutSplits = whole)
                    // v3 carries no status field — a usable URL is the success signal.
                    ruStoreService.getDownloadLink(request, deviceType, slot).toLink() ?: update.link
                } else update.link
            }.getOrElse {
                Log.e("InstallViewModel", "Failed to refresh RuStore download URL", it)
                update.link
            }
        }
        return update.link
    }

    // Takes a getter, NOT a snapshot: subclasses call this from init, when their state is still
    // Loading and the list is empty. Capturing it there meant sendInstallSnack could never find
    // the app, so install success/failure messages were silently never shown.
    protected fun subscribeToInstallStatus(updates: () -> List<AppUpdate>) = installLog.status().onEach {
        sendInstallSnack(updates(), it)
        // No cleanUp() here any more. This collector runs on the MAIN thread, and the sweep
        // ends in an OkHttp cache eviction that can block behind an IO-thread one. The last
        // task out already sweeps, from BackgroundInstaller.end().
        if (it.success) {
            finishInstall(it.id).join()
        } else {
            installLog.emitProgress(AppInstallProgress(it.id, 0L))
            cancelInstall(it.id).join()
        }
    }.launchIn(viewModelScope)

    protected fun subscribeToInstallProgress(
        block: (AppInstallProgress) -> Unit
    ) = installLog.progress().onEach {
        block(it)
    }.launchIn(viewModelScope)

    /**
     * Stops an install whose downloaded APK turns out to belong to a different app, and says so.
     *
     * Returns true when the caller must give up. The check itself is [SessionInstaller
     * .verifyPackage] and it is old; what is new is that all three installers reach it. The
     * default installer has checked since build 129, and the Updates tab checks on its own root
     * and Shizuku paths — but the same install started from SEARCH went through the base helpers
     * below, which were never given a package name to compare against and so skipped it
     * silently. Anyone on root or Shizuku, which is most people who chose them, had no check on
     * half the app.
     */
    private fun rejectWrongPackage(file: File, packageName: String, id: Int): Boolean {
        val wrongPackage = installer.verifyPackage(file, packageName) ?: return false
        // A mismatch is only a danger when the app we EXPECTED is on the device: installing the
        // other package would then put a second copy beside it (the Brave Nightly-over-Beta
        // case). When the expected package is not installed at all, the APK's own package name
        // is the truth and the card's was a guess — which is what the GitHub catalogue's
        // package names are. SmartTube renamed itself to org.smarttube.stable; our catalogue
        // still said com.teamsmart.videomanager.tv, so a search install of the real release was
        // refused as "a different app". Reported by InternetUser from a TV.
        if (getInstalledVersionCode(packageName) <= 0L) {
            Log.w("InstallViewModel", "APK is $wrongPackage, card said $packageName; the latter is not installed, so installing")
            return false
        }
        file.delete()
        // Shown directly rather than through the status channel, whose snack lookup uses a
        // stale list — the user always sees why.
        snackBar.snackBar(viewModelScope, TextSnack(
            stringer.get(R.string.install_error_wrong_package, wrongPackage),
            type = SnackType.ERROR))
        installLog.emitProgress(AppInstallProgress(id, 0L))
        cancelInstall(id)
        return true
    }

    /**
     * Downloads every part of [link] — RuStore's base and config splits (build 189) — under one
     * progress bar over their sum. A failure part-way deletes the parts already fetched.
     */
    protected fun downloadParts(id: Int, link: Link.Splits): List<File> {
        val total = link.parts.sumOf { it.size }
        if (total > 0) installLog.emitProgress(AppInstallProgress(id, 0L, total))
        val files = mutableListOf<File>()
        try {
            var done = 0L
            link.parts.forEach { part ->
                val offset = done
                files += downloader.downloadFile(part.link, id) { progress, _ ->
                    if (total > 0) installLog.emitProgress(AppInstallProgress(id, offset + progress, total))
                }
                // The part's own size, not the file's: the file is the APK unpacked from it.
                done += part.size
            }
        } catch (t: Throwable) {
            files.forEach { it.delete() }
            throw t
        }
        return files
    }

    /**
     * Resolves and downloads every APK/split from Google Play under one combined progress bar,
     * verifying each file's SHA-256 checksum when Play provides one. Deletes already-fetched
     * temp files on any failure so no corrupted partial stays behind.
     */
    protected suspend fun downloadPlayFiles(id: Int, link: Link.Play): List<Pair<AppFile, File>> {
        val files = link.getInstallFiles()
        if (files.isEmpty()) return emptyList()
        val totalSize = files.sumOf { it.size }
        if (totalSize > 0) installLog.emitProgress(AppInstallProgress(id, 0L, totalSize))
        val downloaded = mutableListOf<Pair<AppFile, File>>()
        try {
            var downloadedSoFar = 0L
            files.forEach { playFile ->
                val offset = downloadedSoFar
                val file = downloader.downloadFile(playFile.url, id) { progress, _ ->
                    if (totalSize > 0) installLog.emitProgress(AppInstallProgress(id, offset + progress, totalSize))
                }
                verifyPlayFileSha256(file, playFile.sha256)
                downloadedSoFar += file.length()
                downloaded += playFile to file
            }
        } catch (t: Throwable) {
            downloaded.forEach { it.second.delete() }
            throw t
        }
        return downloaded
    }

    protected fun downloadAndRootInstall(id: Int, name: String, packageName: String, link: Link) = runCatching {
        val fake = prefs.fakePlayStore.get()
        when (link) {
            is Link.Url -> {
                // Pass the id: without it the call isn't registered anywhere and Cancel can't
                // reach it — which now matters much more, since a failing download retries.
                val file = downloader.downloadFile(link.link, id)
                downloader.beginInstall(id)
                if (rejectWrongPackage(file, packageName, id)) return@runCatching
                val error = installer.rootInstall(file, fake)
                if (error == null) {
                    if (notifyOnInstall()) snackBar.snackBar(viewModelScope, TextSnack(
                        stringer.get(R.string.install_success, name), type = SnackType.SUCCESS
                    ))
                    finishInstall(id)
                } else {
                    reportFailure(name, error, id, packageName)
                    cancelInstall(id)
                }
            }
            else -> snackBar.snackBar(
                viewModelScope,
                TextSnack(stringer.get(R.string.root_install_not_supported))
            )
        }
    }.getOrElse {
        Log.e("InstallViewModel", "Error in downloadAndRootInstall.", it)
        snackInstallFailure(name, it, id, packageName)
        cancelInstall(id)
    }

    protected suspend fun downloadAndShizukuInstall(id: Int, name: String, packageName: String, link: Link) = runCatching {
        val fake = prefs.fakePlayStore.get()
        // Shizuku methods return null on success, or error message on failure
        val error: String? = when (link) {
            is Link.Url -> {
                val file = downloader.downloadFile(link.link, id) { progress, total ->
                    installLog.emitProgress(AppInstallProgress(id, progress, total))
                }
                downloader.beginInstall(id)
                if (rejectWrongPackage(file, packageName, id)) return@runCatching
                if (shizukuGoneAfterDownload(id, name, packageName, link, listOf(file))) return@runCatching
                installer.shizukuInstall(file, fake)
            }
            is Link.Play -> {
                val pairs = downloadPlayFiles(id, link)
                if (pairs.isEmpty()) {
                    snackBar.snackBar(viewModelScope, TextSnack(
                        stringer.get(R.string.play_no_files), type = SnackType.ERROR))
                    cancelInstall(id)
                    return@runCatching
                }
                val tempFiles = pairs.map { it.second }
                downloader.beginInstall(id)
                if (shizukuGoneAfterDownload(id, name, packageName, link, tempFiles)) return@runCatching
                installer.shizukuInstallSplit(tempFiles, fake)
            }
            is Link.Xapk -> {
                val file = downloader.downloadFile(link.link, id) { progress, total ->
                    installLog.emitProgress(AppInstallProgress(id, progress, total))
                }
                downloader.beginInstall(id)
                if (shizukuGoneAfterDownload(id, name, packageName, link, listOf(file))) return@runCatching
                installer.shizukuInstallXapk(file, fake)
            }
            is Link.Splits -> {
                val files = downloadParts(id, link)
                downloader.beginInstall(id)
                if (shizukuGoneAfterDownload(id, name, packageName, link, files)) return@runCatching
                installer.shizukuInstallSplit(files, fake)
            }
            else -> {
                snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.shizuku_install_not_supported)))
                return@runCatching
            }
        }
        if (error == null) {
            if (prefs.cleanUpAfterInstall.get()) downloader.cleanUp()
            if (notifyOnInstall()) snackBar.snackBar(viewModelScope, TextSnack(
                stringer.get(R.string.install_success, name), type = SnackType.SUCCESS
            ))
            finishInstall(id)
        } else {
            reportFailure(name, error, id, packageName)
            installLog.emitProgress(AppInstallProgress(id, 0L))
            cancelInstall(id)
        }
    }.getOrElse {
        Log.e("InstallViewModel", "Error in downloadAndShizukuInstall.", it)
        if (prefs.cleanUpAfterInstall.get()) downloader.cleanUp()
        // Was: silent for every network error, and a raw install-error lookup otherwise, which
        // is how a plain Cancel produced "unexpected error". The shared helper knows a cancel
        // from a failure, and a download that died on the network deserves saying so too.
        snackInstallFailure(name, it, id, packageName)
        installLog.emitProgress(AppInstallProgress(id, 0L))
        cancelInstall(id)
    }

    protected suspend fun downloadAndInstall(id: Int, packageName: String, link: Link, name: String = "") = runCatching {
        when (link) {
            Link.Empty -> { Log.e("InstallViewModel", "downloadAndInstall: Unsupported.")}
            is Link.Play -> {
                val pairs = downloadPlayFiles(id, link)
                if (pairs.isEmpty()) {
                    snackBar.snackBar(viewModelScope, TextSnack(
                        stringer.get(R.string.play_no_files), type = SnackType.ERROR))
                    cancelInstall(id)
                    return@runCatching
                }
                val tempFiles = pairs.map { it.second }
                downloader.beginInstall(id)
                val streams = mutableListOf<java.io.InputStream>()
                try {
                    tempFiles.forEach { streams += it.inputStream() }
                    installer.playInstall(id, packageName, streams)
                } finally {
                    streams.forEach { runCatching { it.close() } }
                    tempFiles.forEach { it.delete() }
                }
            }
            is Link.Url -> {
                // Download to a temp file so we can verify the APK's package before
                // installing — a streamed install can't be checked and would let a
                // wrong-channel APK (e.g. Brave Nightly over Beta) install alongside.
                val file = downloader.downloadFile(link.link, id) { downloaded, total ->
                    installLog.emitProgress(AppInstallProgress(id, downloaded, total))
                }
                // Before verifyPackage, which parses the whole APK and takes a noticeable
                // moment on a big one. A Cancel landing in there stops nothing anyway, and
                // would leave the flag raised to mute the install's own failure. The root path
                // marks it at the same point.
                downloader.beginInstall(id)
                if (rejectWrongPackage(file, packageName, id)) return@runCatching
                // Progress already shown during download — install without re-tracking.
                file.inputStream().use { installer.install(id, packageName, it, trackProgress = false) }
                file.delete()
            }
            is Link.Splits -> {
                val files = downloadParts(id, link)
                downloader.beginInstall(id)
                // One session for all the parts; the files are deleted whatever happens.
                installer.installDownloaded(id, packageName, files, archive = false)
            }
            is Link.Xapk -> {
                val result = downloader.downloadStreamWithSize(link.link, id)
                if (result != null) {
                    if (result.size > 0) {
                        installLog.emitProgress(AppInstallProgress(id, 0L, result.size))
                    }
                    // Same as the Play branch: the transfer happens inside installXapk.
                    installer.installXapk(id, packageName, result.stream, result.size)
                } else {
                    // downloadStreamWithSize swallows its own exceptions and returns null, so
                    // nothing ever reached snackInstallFailure — the one branch 117 left silent.
                    Log.e("InstallViewModel", "Failed to download XAPK")
                    installLog.emitProgress(AppInstallProgress(id, 0L))
                    snackInstallFailure(name, IOException(
                        if (downloader.isCancelled(id)) "Canceled" else "Download failed"
                    ), id, packageName)
                    cancelInstall(id)
                }
            }
        }
    }.getOrElse {
        Log.e("InstallViewModel", "Error in downloadAndInstall.", it)
        if (prefs.cleanUpAfterInstall.get()) downloader.cleanUp()
        // This path — the default one, used unless root/Shizuku is enabled — used to fail in
        // complete silence: the card simply reverted to "Update". Reported as "downloads, then
        // stops with no message at all". Only a deliberate user cancel stays quiet now; even a
        // network drop mid-download gets explained.
        snackInstallFailure(name, it, id, packageName)
        installLog.emitProgress(AppInstallProgress(id, 0L))
        cancelInstall(id)
    }

    /**
     * Public cancel triggered from UI. Aborts in-flight HTTP calls; the
     * IOException that surfaces from cancellation propagates to the existing
     * .onFailure handlers, which call cancelInstall(id) to reset UI state.
     */
    fun userCancelInstall(id: Int) {
        // Still waiting for Shizuku to answer: nothing has started, so nothing needs stopping.
        if (shizukuChecks.remove(id)) {
            finishDownloadProgress(id)
            return
        }
        // Once the installer has the file there is nothing left to abort: no HTTP call to
        // cancel, and pm/the session is already running. Pressing Cancel then used to do
        // NOTHING AT ALL — the button kept saying Cancel, the install went ahead — and worse,
        // it left the cancel flag raised, which made snackInstallFailure swallow the install's
        // own failure a moment later. Say so instead of lying twice.
        if (!downloader.isCancellable(id)) {
            snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.cancel_too_late)))
            return
        }
        downloader.cancel(id)
    }

    /**
     * Reports a failure by whichever route the user can actually see.
     *
     * An in-app message emitted while the app is off screen is DROPPED — SnackBar is a
     * SharedFlow with no replay, so with nobody collecting it simply evaporates. That is why a
     * backgrounded batch update used to report nothing at all for the ones that failed.
     */
    protected fun reportFailure(
        name: String,
        reason: String,
        id: Int?,
        packageName: String? = null
    ) {
        AppJournal.add("Install", "Failed: $name: $reason")
        // Only skip the in-app message when the notification ACTUALLY went out. It is dropped
        // without a word when notifications are not permitted, and returning regardless left a
        // backgrounded failure completely silent for exactly the people who had denied that
        // permission — worse than before this existed. The in-app message is not as useless as
        // it first looks either: the collector lives in the composition, so while the Activity
        // is merely stopped the message is queued and does reach the user on return. It is
        // only lost once the Activity is destroyed, which is what the notification is for.
        if (!AppVisibility.foreground && name.isNotBlank() &&
            notification.showInstallFailureNotification(name, reason, id ?: 0)
        ) return
        snackBar.snackBar(viewModelScope, buildFailureSnack(name, reason, packageName))
    }

    /**
     * Turns a Throwable into a reason and reports it. Every install path must call this:
     * silence was the single most confusing thing users hit ("it downloads, then nothing
     * happens"). Only a cancel the user asked for stays quiet.
     */
    protected fun snackInstallFailure(
        name: String,
        error: Throwable? = null,
        id: Int? = null,
        packageName: String? = null
    ) {
        // Ask the downloader outright rather than reading tea leaves in the exception text.
        // Cancelling a download surfaces as any of several socket exceptions, and the ones
        // whose message doesn't happen to say "canceled" were slipping through as a bogus
        // "failed to install — unexpected error" the moment the user pressed Cancel.
        if (id != null && downloader.isCancelled(id)) return
        if (error is ApkMirrorDownload.Stopped) return
        if (error is kotlinx.coroutines.CancellationException) return
        if (id == null && error != null && isCancellation(error)) return
        val playReason = error?.let { playErrorResId(it) }
        val reason = when {
            error == null -> stringer.get(R.string.install_error_unknown)
            error is ApkMirrorDownload.Failure -> stringer.get(error.reason)
            playReason != null -> stringer.get(playReason)
            isNetworkError(error) || isDownloadError(error) -> stringer.get(R.string.download_failed)
            else -> stringer.get(installErrorResId(error.message))
        }
        reportFailure(name, reason, id, packageName)
    }

    private fun sendInstallSnack(updates: List<AppUpdate>, log: AppInstallStatus) {
        if (!log.snack) return
        // Only the screen that actually lists this app speaks. Updates and Search both subscribe
        // to the same install-status flow, so a nameless fallback here meant every install
        // produced two toasts — "<app> installed." from Updates and a bare "installed." from
        // Search, whose list is empty. Failures raised by the install paths themselves go
        // through snackInstallFailure and are unaffected by this.
        val update = updates.find { log.id == it.id } ?: return
        val name = update.name
        // Only when the user is actually looking. This collector lives in viewModelScope, so
        // once the Activity is destroyed it is cancelled and never runs at all — which is
        // exactly when a message matters most. InstallReceiver owns both notifications for
        // this path: it is a BroadcastReceiver, it is process-scoped, and it always runs.
        // Without this check the two would double up whenever the app was merely stopped.
        if (!AppVisibility.foreground) return
        if (log.success) {
            if (!notifyOnInstall()) return
            snackBar.snackBar(viewModelScope, TextSnack(
                stringer.get(R.string.install_success, name).trim(),
                type = SnackType.SUCCESS
            ))
        } else {
            snackBar.snackBar(
                viewModelScope,
                buildFailureSnack(
                    name = name,
                    reason = log.reason.orEmpty(),
                    packageName = update.packageName,
                    isSignatureConflict = log.isSignatureConflict
                )
            )
        }
    }

    /**
     * Builds the error snackbar for a failed install. When the failure is a signature mismatch
     * and the conflicting package can be removed via Android's uninstall dialog, attaches an
     * inline "Uninstall" action and gives the snackbar Long duration so the user can act right
     * from the Updates screen and then tap Update again.
     */
    private fun buildFailureSnack(
        name: String,
        reason: String,
        packageName: String?,
        isSignatureConflict: Boolean = false
    ): TextSnack {
        val base = stringer.get(R.string.install_failure, name).trim()
        val text = if (reason.isNotBlank()) "$base\n$reason" else base
        val signatureError = isSignatureConflict ||
            reason == stringer.get(R.string.install_error_signature)
        val targetPkg = packageName?.takeIf { signatureError && context.canUninstallPackage(it) }
        return if (targetPkg != null) {
            TextSnack(
                message = text,
                actionLabel = stringer.get(R.string.uninstall_cd),
                duration = SnackbarDuration.Long,
                type = SnackType.ERROR,
                onAction = { context.uninstallApp(targetPkg) }
            )
        } else {
            TextSnack(text, type = SnackType.ERROR)
        }
    }

    private fun isNetworkError(e: Throwable): Boolean {
        val msg = e.message?.lowercase() ?: return false
        return msg.contains("unable to resolve host") ||
            msg.contains("failed to connect") ||
            msg.contains("network is unreachable") ||
            msg.contains("connection reset") ||
            msg.contains("connection refused") ||
            msg.contains("timeout") ||
            e is java.net.UnknownHostException ||
            e is java.net.SocketTimeoutException ||
            e is java.net.ConnectException
    }

    /**
     * Turns a Google Play refusal into a reason a person can act on.
     *
     * Every gplayapi exception calls `Exception()` with NO message — the reason string goes
     * into a private field the base class never sees (verified by disassembling the library).
     * So `error.message` is always null, the generic classifier could only ever answer
     * "unexpected error", and "Play has no build for your device" was indistinguishable from
     * "you don't own this paid app". Matching on the TYPE is compile-checked and survives
     * minification, unlike hunting for substrings that aren't there in the first place.
     */
    private fun playErrorResId(error: Throwable): Int? = when (error) {
        is PlayException.AppNotSupported -> R.string.play_not_supported
        is PlayException.AppNotPurchased -> R.string.play_not_purchased
        is PlayException.AppRemoved, is PlayException.NotFound -> R.string.play_app_removed
        is PlayException.RateLimited, is PlayException.NoFilesAvailable, is PlayException.Unauthorized -> R.string.play_no_files
        is PlayException.ServerError -> R.string.download_failed
        is PlayException -> R.string.play_no_files
        else -> null
    }

    /**
     * Downloader gave up: a bad HTTP status, or every retry exhausted on a truncated file.
     * Those read as a download problem, not as an install one.
     */
    private fun isDownloadError(e: Throwable): Boolean {
        val msg = e.message?.lowercase() ?: return false
        return msg.startsWith("http ") || msg.contains("download incomplete") ||
            msg.contains("download failed")
    }

    /** Detects OkHttp Call cancellation (user pressed cancel button). */
    protected fun isCancellation(e: Throwable): Boolean {
        val msg = e.message?.lowercase() ?: return false
        return msg.contains("canceled") || msg.contains("cancelled") || msg.contains("socket closed")
    }

    /** Cards with a save to the folder already running, so another tap on Download is ignored. */
    private val folderDownloads: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    // Runs in the process-lifetime scope so the download survives leaving the app;
    // begin()/end() keep the foreground service (and its notification) alive meanwhile.
    fun downloadToFolder(update: AppUpdate) {
        // One save per card at a time. Until the card showed progress, every further tap
        // queued another complete download: four copies of Continuity Service on 2026-09-29.
        if (!folderDownloads.add(update.id)) return
        // At the tap, BEFORE the link is resolved, as the install paths do. Resolving can take
        // seconds — APKMirror walks three pages about four seconds apart, Play asks for a
        // purchase — and the card sat unchanged with its button still live all that time.
        startDownloadProgress(update.id)
        background.scope.launch(Dispatchers.IO) {
            try {
                saveToFolderTask(update)
            } finally {
                folderDownloads.remove(update.id)
            }
        }
    }

    private suspend fun saveToFolderTask(update: AppUpdate) {
        background.begin(update.id, update.name)
        try {
        runCatching {
            val link = resolveLink(update, singleFile = true)
            val safeName = update.name.replace(Regex("[^\\p{L}\\p{N}._\\- ]"), "").trim().ifEmpty { update.packageName }
            // The source belongs in the name. The same version from two sources is not the
            // same file — different signing key, sometimes a different build — and under one
            // name the second download was deduped into a copy Android could not read.
            // "F-Droid (Izzy)" becomes "F-Droid-Izzy": no spaces or brackets in a file name.
            val sourceTag = update.source.name
                .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
                .trim('-')
                .ifEmpty { "source" }

            when (link) {
                is Link.Play -> downloadPlayToFolder(update.id, safeName, update.version, sourceTag, link)
                is Link.Url, is Link.Xapk -> {
                    // Exhaustive: the outer branch already narrowed link to Url or Xapk.
                    val url = when (link) {
                        is Link.Url -> link.link
                        is Link.Xapk -> link.link
                    }
                    val isXapk = link is Link.Xapk || url.contains(".xapk", true)
                    // An APKMirror bundle keeps APKMirror's own extension, so the saved file
                    // says what it is and opens in their installer as well as in SAI.
                    val ext = when {
                        link is Link.Xapk && update.source == ApkMirrorSource -> "apkm"
                        isXapk -> "xapk"
                        else -> "apk"
                    }
                    val fileName = "$safeName-${update.version}-$sourceTag.$ext"

                    val tempFile = downloader.downloadFile(url, update.id) { bytesDownloaded, totalBytes ->
                        installLog.emitProgress(AppInstallProgress(update.id, bytesDownloaded, totalBytes))
                    }

                    if (tempFile.length() == 0L) {
                        tempFile.delete()
                        finishDownloadProgress(update.id)
                        snackBar.snackBar(viewModelScope, TextSnack(
                            stringer.get(R.string.download_failed), type = SnackType.ERROR
                        ))
                        return
                    }

                    val saved = saveToFolder(tempFile, fileName)
                    tempFile.delete()
                    downloader.cleanUp()
                    finishDownloadProgress(update.id)

                    snackBar.snackBar(viewModelScope, savedSnack(saved))
                }
                // RuStore parts (build 189). Asked for as one APK above, but every fallback there
                // hands back the check's link — parts — and until 191 that ended here in "not
                // supported" while installing the same card worked. Reported on 4PDA by Maximoff.
                is Link.Splits -> savePartsToFolder(update.id, safeName, update.version, sourceTag, link)
                else -> {
                    finishDownloadProgress(update.id)
                    snackBar.snackBar(viewModelScope, TextSnack(
                        stringer.get(R.string.download_not_supported), type = SnackType.ERROR
                    ))
                }
            }
        }.onFailure {
            Log.e("InstallViewModel", "Error downloading to folder", it)
            downloader.cleanUp()
            finishDownloadProgress(update.id)
            // Ask the downloader whether this was the user's Cancel, as the install paths do
            // since 129. Filtering on the exception text hid every real network failure — a
            // Wi-Fi drop that outlived the retries ended in silence — while a cancel whose
            // exception happened not to say "canceled" showed "Download failed".
            if (!downloader.isCancelled(update.id) && it !is ApkMirrorDownload.Stopped) {
                // A Play refusal is an exception now, and it reaches this path too: say what
                // Play said rather than a generic "download failed".
                snackBar.snackBar(viewModelScope, TextSnack(
                    stringer.get(
                        (it as? ApkMirrorDownload.Failure)?.reason ?: playErrorResId(it) ?: R.string.download_failed
                    ),
                    type = SnackType.ERROR
                ))
            }
        }
        } finally {
            background.end(update.id)
        }
    }

    private suspend fun downloadPlayToFolder(
        id: Int,
        safeName: String,
        version: String,
        sourceTag: String,
        link: Link.Play
    ) {
        val pairs = downloadPlayFiles(id, link)
        // Without this the throttled case ends in a SUCCESS message: zipping zero entries does
        // not fail, it just writes an empty archive, so the user was told "Saved: Foo.apks" and
        // got a 22-byte file that opens in nothing.
        if (pairs.isEmpty()) throw IOException("Download failed: no download link")

        val tempFiles = pairs.mapIndexed { index, (playFile, tempFile) ->
            // Use the real split APK name from Google Play (base.apk, config.ru.apk, etc.)
            // Fall back to numeric index if name is missing or malformed
            val zipName = playFile.name
                .takeIf { it.isNotBlank() && it.endsWith(".apk", true) }
                ?: "$index.apk"
            Pair(zipName, tempFile)
        }

        // Pack into .apks (zip) file
        val apksFile = File(context.cacheDir, randomUUID())
        java.util.zip.ZipOutputStream(apksFile.outputStream()).use { zip ->
            tempFiles.forEach { (name, file) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                file.delete()
            }
        }

        val fileName = "$safeName-${version}-$sourceTag.apks"
        // The zip sits in cacheDir's root, which no sweep touches — delete it on every exit,
        // including a save that throws.
        val saved = try { saveToFolder(apksFile, fileName) } finally { apksFile.delete() }
        downloader.cleanUp()
        finishDownloadProgress(id)

        snackBar.snackBar(viewModelScope, savedSnack(saved))
    }

    /** Saves RuStore's parts as one .apks bundle, the same file a Play save makes. */
    private fun savePartsToFolder(
        id: Int,
        safeName: String,
        version: String,
        sourceTag: String,
        link: Link.Splits
    ) {
        // Already the APKs: the downloader unpacked each part from RuStore's .zip wrapper.
        val parts = downloadParts(id, link)
        val apksFile = File(context.cacheDir, randomUUID())
        try {
            // RuStore names no part, and its order is not checked. The base is the one with
            // code: the device parts are config splits (ABI, density, language) and carry none.
            val base = parts.indexOfFirst { file ->
                runCatching { java.util.zip.ZipFile(file).use { it.getEntry("classes.dex") != null } }
                    .getOrDefault(false)
            }.coerceAtLeast(0)
            java.util.zip.ZipOutputStream(apksFile.outputStream()).use { zip ->
                parts.forEachIndexed { index, file ->
                    zip.putNextEntry(java.util.zip.ZipEntry(if (index == base) "base.apk" else "split_$index.apk"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val saved = saveToFolder(apksFile, "$safeName-$version-$sourceTag.apks")
            downloader.cleanUp()
            finishDownloadProgress(id)
            snackBar.snackBar(viewModelScope, savedSnack(saved))
        } finally {
            parts.forEach { it.delete() }
            apksFile.delete()
        }
    }

    private fun saveToFolder(file: File, fileName: String) =
        DownloadFolder.save(context, prefs.downloadFolder.get(), file, fileName)

    /**
     * A fallback is reported differently on purpose. The user chose a folder, so telling them
     * "Saved: Foo.apk" while the file went to Downloads would send them looking in the wrong
     * place — the one failure mode of this feature that costs them real time.
     */
    private fun savedSnack(saved: DownloadFolder.Saved) = TextSnack(
        if (saved.usedFallback) stringer.get(R.string.saved_to_downloads_fallback, saved.fileName)
        else stringer.get(R.string.saved_to_downloads, saved.fileName),
        type = if (saved.usedFallback) SnackType.ERROR else SnackType.SUCCESS
    )

    companion object {
        /** When [noteShizukuOnce] last spoke, on elapsedRealtime. In here so both screens share it. */
        @Volatile private var lastShizukuNote = 0L

        /**
         * Long enough to cover one "Update all" — its cards all ask Shizuku at once, and wait at
         * most 1.5 s — and short enough that a later tap, a new action, is told again.
         */
        private const val SHIZUKU_NOTE_GAP_MS = 5_000L
    }

    protected abstract fun downloadAndInstall(update: AppUpdate): Job
    protected abstract fun downloadAndRootInstall(update: AppUpdate): Job
    protected abstract fun downloadAndShizukuInstall(update: AppUpdate): Job
    protected abstract fun cancelInstall(id: Int): Job
    protected abstract fun finishInstall(id: Int): Job
    protected abstract fun startDownloadProgress(id: Int)
    protected abstract fun finishDownloadProgress(id: Int)
}

/**
 * Verifies [file] against the expected lowercase hex SHA-256 checksum reported by Google Play.
 * Skips verification only when Play did not provide a valid 64-character hex digest.
 */
internal fun verifyPlayFileSha256(file: File, expectedSha256: String?) {
    val expected = expectedSha256?.trim()?.lowercase().orEmpty()
    if (expected.length != 64 || !expected.all { it in '0'..'9' || it in 'a'..'f' }) return
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    if (actual != expected) {
        file.delete()
        throw IOException("Download failed: SHA-256 mismatch for ${file.name}")
    }
}
