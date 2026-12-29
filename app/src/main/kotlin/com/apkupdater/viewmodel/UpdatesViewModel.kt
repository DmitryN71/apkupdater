package com.apkupdater.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.apkupdater.R
import com.apkupdater.data.snack.TextSnack
import com.apkupdater.data.ui.AppUpdate
import com.apkupdater.data.ui.Link
import com.apkupdater.data.ui.Source
import com.apkupdater.data.ui.UpdatesUiState
import com.apkupdater.data.ui.WatchedApp
import com.apkupdater.data.ui.removeId
import com.apkupdater.data.ui.markInstalledFrom
import com.apkupdater.data.ui.setIsInstalled
import com.apkupdater.data.ui.setIsInstalling
import com.apkupdater.data.ui.setProgress
import com.apkupdater.prefs.Prefs
import com.apkupdater.repository.PlayAccountSwitch
import com.apkupdater.repository.PlayRepository
import com.apkupdater.repository.UpdatesRepository
import com.apkupdater.service.RuStoreService
import com.apkupdater.util.AppVisibility
import com.apkupdater.util.ApkMirrorDownload
import com.apkupdater.util.BackgroundInstaller
import com.apkupdater.util.Badger
import com.apkupdater.util.clearDownloadCacheBytes
import com.apkupdater.util.downloadCacheSizeBytes
import com.apkupdater.util.Downloader
import com.apkupdater.util.UpdatesNotification
import com.apkupdater.util.WatchList
import com.apkupdater.util.isVersionDowngrade
import com.apkupdater.data.ui.AppInstallProgress
import com.apkupdater.util.InstallLog
import com.apkupdater.util.SessionInstaller
import com.apkupdater.util.RuStoreSession
import com.apkupdater.util.SnackBar
import com.apkupdater.util.Stringer
import com.apkupdater.util.installedFromMap
import com.apkupdater.util.launchWithMutex
import com.apkupdater.util.recordInstall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger


class UpdatesViewModel(
	private val updatesRepository: UpdatesRepository,
	private val installer: SessionInstaller,
	private val prefs: Prefs,
	private val badger: Badger,
	downloader: Downloader,
	snackBar: SnackBar,
	stringer: Stringer,
	installLog: InstallLog,
	ruStoreService: RuStoreService,
	context: Context,
	background: BackgroundInstaller,
	notification: UpdatesNotification,
	private val playRepository: PlayRepository,
	private val ruStoreSession: RuStoreSession,
	apkMirror: ApkMirrorDownload,
	private val watchList: WatchList
) : InstallViewModel(downloader, installer, prefs, snackBar, stringer, installLog, ruStoreService, context, background, notification, apkMirror) {

	private val mutex = Mutex()
	private val installMutex = Mutex()
	/**
	 * Starts as a check when the app checks at launch, and as Idle — a prompt to check — when it
	 * does not. MainViewModel.refreshOnStart reads the same switch, so the two always agree. The
	 * launch check's Loading is marked as starting from nothing, so stopping it before any source
	 * answers goes back to the prompt rather than to a false "All up to date".
	 */
	private val state = MutableStateFlow<UpdatesUiState>(
		if (prefs.checkOnLaunch.get()) UpdatesUiState.Loading(wasIdle = true) else UpdatesUiState.Idle
	)
	private val _refreshProgress = MutableStateFlow<String?>(null)
	val refreshProgress: StateFlow<String?> = _refreshProgress

	/**
	 * True while an update check is running, so the Refresh button can spin instead of sitting
	 * idle next to a separate indicator — and so tapping it can stop the check. Worth stopping:
	 * one slow source (F-Droid Main, reliably) holds the whole check up long after the others
	 * have answered.
	 */
	private val _isChecking = MutableStateFlow(false)
	val isChecking: StateFlow<Boolean> = _isChecking

	/**
	 * How far the running check has got, 0f..1f, or null while that is not yet known.
	 *
	 * The sources have been reporting their completion counts since build 140 — the Loading
	 * state has carried `completed` and `total` all along and nothing has ever read them. The
	 * button fills a ring with them now instead of turning meaninglessly. Null covers the two
	 * moments where a fraction would be a lie: before the app list is read, when even the
	 * number of sources is unknown, and at nought answered, where an empty ring on a
	 * just-pressed button reads as a freeze. Both spin instead.
	 */
	private val _checkProgress = MutableStateFlow<Float?>(null)
	val checkProgress: StateFlow<Float?> = _checkProgress
	private var refreshJob: Job? = null
	/** The one source the running check covers, or null for a full check. */
	@Volatile
	private var runningOnly: Source? = null
	/**
	 * The sources that have answered the running check. Only their cards are replaced when it is
	 * published; the cards of a source that failed, timed out or was never reached stay.
	 */
	private val answered: MutableSet<Source> =
		java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
	/** Bumped by every new check and by every cancel, so a superseded one keeps its hands off. */
	private val refreshGeneration = AtomicInteger(0)

	/**
	 * Everything the sources have answered with so far in the running check.
	 *
	 * Deliberately NOT published as it arrives. Publishing one source at a time would make the
	 * list shrink and then re-sort under the user on every answer, and a list that reorders
	 * itself mid-read is what build 130 removed for stranding D-pad focus on a television.
	 * It is kept here so that stopping the check can show what was found instead of nothing.
	 */
	@Volatile
	private var partialResults: List<AppUpdate> = emptyList()

	/**
	 * Aborts a running check. Whatever the sources already returned stays on screen.
	 *
	 * The screen is put right HERE rather than in the job's own finally, because cancelling a
	 * coroutine does not stop it — it asks it to stop, and the job stays alive until its
	 * children unwind. A source in the middle of a long blocking read can take a moment, and
	 * waiting for that left the button still spinning after the tap, which read as "the button
	 * does nothing". The finally checks the generation and does not undo any of this.
	 */
	fun cancelRefresh() {
		// isActive, not just non-null: refreshJob is never cleared when a check completes, and a
		// tap landing in the frame between the check finishing and the button redrawing as
		// Refresh used to republish that finished check's raw results over whatever the user had
		// hidden since.
		val job = refreshJob?.takeIf { it.isActive } ?: return
		refreshJob = null
		refreshGeneration.incrementAndGet()
		job.cancel()
		_isChecking.value = false
		_refreshProgress.value = null
		_checkProgress.value = null
		// What the sources managed to answer with, if any of them did. Stopping a check with
		// only one slow source left used to publish an empty list and claim "All up to date",
		// because the results of the eight that had already answered lived nowhere the screen
		// could see them. Falling back to the list Loading is carrying covers the other case:
		// stopped before anything answered at all, so put back what was on screen before.
		if (partialResults.isNotEmpty()) {
			setSuccess(partialResults, answered = answered.toSet(), only = runningOnly)
		} else {
			state.update { if (it is UpdatesUiState.Loading) it.restored() else it }
			badger.changeUpdatesBadge(state.value.updates().badgeCount())
		}
	}

	/**
	 * When the last check that got an answer ended, and whether it covered one source (3.10.0).
	 * Home's line under the big button reads it — "Last check 14:56 · updates: 2" — and links to
	 * this tab. Kept in memory only: a new start of the app has no list to point at either.
	 */
	data class LastCheck(val at: Long, val only: Source?)

	private val _lastCheck = MutableStateFlow<LastCheck?>(null)
	val lastCheck: StateFlow<LastCheck?> = _lastCheck

	/**
	 * Whether the skipped cards are drawn, dimmed, after the others (⋮ → "Show skipped", build
	 * 179). Off whenever the app starts: the skipped cards are the ones the user asked not to see,
	 * so showing them is a look, not a mode to live in.
	 */
	private val _showSkipped = MutableStateFlow(false)
	val showSkipped: StateFlow<Boolean> = _showSkipped

	fun toggleShowSkipped() {
		_showSkipped.value = !_showSkipped.value
		// The skipped cards replace the start screen, editor and all; Back must not stay with an
		// editor nobody can see, nor bring it back after "Hide skipped".
		_editingOrder.value = false
	}

	/** The apps followed without being installed (build 193), for the Watched side's rows. */
	val watched: StateFlow<List<WatchedApp>> = watchList.apps

	/**
	 * Which side of the tab is showing: the installed apps' updates, or the new versions of watched
	 * apps (build 193). Kept apart because they are different news — one is "update this", the
	 * other "something you are following has moved" — and Dmitry asked for them not to mix.
	 */
	private val _showWatched = MutableStateFlow(false)
	val showWatched: StateFlow<Boolean> = _showWatched

	fun setShowWatched(on: Boolean) {
		_showWatched.value = on
		// The skipped cards belong to the installed side; their look must not follow to the other.
		if (on) _showSkipped.value = false
	}

	/**
	 * The card's "Seen": [update]'s version is the one this app was last looked at, and only a newer
	 * one is news. Every card of the same app at that version or below goes — the same version can
	 * come from several sources — and a newer one from another source stays.
	 */
	fun markSeen(update: AppUpdate) = viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
		val version = update.version
		// The highest code any source gave for this version: a GitHub card has none, and seen
		// without one, Play's card of the very same version would come back on the next check.
		val code = state.value.updates()
			.filter { it.packageName == update.packageName && it.version == version }
			.maxOfOrNull { it.versionCode } ?: update.versionCode
		watchList.markSeen(update.packageName, version, code)
		val left = state.value.mutableUpdates().filterNot { card ->
			card.watched && card.packageName == update.packageName && !card.isInstalling &&
				(card.version == version ||
					(card.versionCode > 0L && code > 0L && card.versionCode <= code) ||
					((card.versionCode <= 0L || code <= 0L) && isVersionDowngrade(version, card.version)))
		}
		setSuccess(left + state.value.skipped(), keepLabel = true)
	}

	/** Stops following [packageName]; its cards on the Watched side go with it. */
	fun unwatch(packageName: String) = viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
		watchList.unwatch(packageName)
		val left = state.value.mutableUpdates().filterNot { it.watched && it.packageName == packageName && !it.isInstalling }
		setSuccess(left + state.value.skipped(), keepLabel = true)
		if (watchList.apps.value.isEmpty() && left.none { it.watched }) _showWatched.value = false
	}

	private val _cacheSize = MutableStateFlow(0L)
	val cacheSize: StateFlow<Long> = _cacheSize

	fun refreshCacheSize() = viewModelScope.launch(Dispatchers.IO) {
		_cacheSize.value = context.downloadCacheSizeBytes()
	}

	fun clearCache() = viewModelScope.launch(Dispatchers.IO) {
		// The other door into the download directory, and the only one that also wipes the
		// resumable partials. Tapping the chip during "Update all" would delete the APKs of
		// everything still queued behind the install lock — the exact failure the sweep guard
		// in Downloader.cleanUp() exists to prevent, reached from a different button.
		if (background.tasks.value.isNotEmpty()) {
			snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.cache_busy)))
			return@launch
		}
		context.clearDownloadCacheBytes()
		_cacheSize.value = 0L
	}

	init {
		subscribeToInstallStatus { state.value.updates() }
		subscribeToInstallProgress { progress ->
			state.update { it.withUpdates(it.mutableUpdates().setProgress(progress)) }
		}
	}

	fun state(): StateFlow<UpdatesUiState> = state

	/**
	 * @param only check this one source alone, from the ⋮ menu. The cards the other sources found
	 * earlier stay on screen — see [setSuccess]. Null checks everything.
	 */
	fun refresh(load: Boolean = true, only: Source? = null): Job {
		// One check at a time. A second call would only queue behind the mutex, and refreshJob
		// would then point at the QUEUED job — so Stop would cancel something that had not
		// started while the real check ran on, with the button spinning and the button dead.
		// Returning the running job also keeps MainViewModel's invokeOnCompletion honest.
		// Safe without locking: every caller reaches this on the main thread.
		refreshJob?.takeIf { it.isActive }?.let { return it }
		// A check started on Home should not find the order editor still open on the way back.
		_editingOrder.value = false
		// At once, not when the job gets the lock: Home opens the Updates tab right after this
		// call, and that tab decides where the D-pad goes by whether a check is running. The job
		// sets it again; a job cancelled before it starts is cancelled by cancelRefresh, which
		// clears it itself.
		_isChecking.value = true
		runningOnly = only
		// Here, on the main thread, rather than inside the job: a Stop tapped before the job got
		// as far as clearing them would have republished the previous check's results.
		partialResults = emptyList()
		answered.clear()
		val mine = refreshGeneration.incrementAndGet()
		val job = viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
			_isChecking.value = true
			_checkProgress.value = null
			var emitted = false
			try {
				// The WHOLE list is carried into Loading, not just the in-flight cards.
				//
				// setSuccess() looks here for downloads and installs still running, so a Refresh
				// during a download does not bring their cards back reading "Update" — that part
				// would only need the in-flight ones. The rest is carried because a check that
				// fails before ANY source answers never reaches setSuccess, and then this is all
				// the finally block has to put back on screen. setSuccess re-filters to in-flight
				// inside its own update block, so carrying everything costs nothing normally.
				//
				// Also when there is no list on screen, whatever the caller asked for: pull-to-refresh
				// and the launch check pass load = false to keep the list they are refreshing on
				// screen, but an Idle or empty screen has no list — it has the big Check button,
				// which would sit there for the whole check doing nothing when pressed.
				val nothingShown = state.value.let {
					it is UpdatesUiState.Idle || (it is UpdatesUiState.Success && it.updates.isEmpty() &&
						(!_showSkipped.value || it.skipped.isEmpty()))
				}
				if (load || nothingShown) state.update { current ->
					UpdatesUiState.Loading(
						updates = current.updates(),
						wasIdle = current is UpdatesUiState.Idle ||
							(current is UpdatesUiState.Loading && current.wasIdle),
						wasOnly = when (current) {
							is UpdatesUiState.Success -> current.only
							is UpdatesUiState.Loading -> current.wasOnly
							else -> null
						},
						skipped = current.skipped()
					)
				}
				_refreshProgress.value = stringer.get(R.string.checking_updates)
				badger.changeUpdatesBadge("")
				updatesRepository.updates(
					onSourceError = { failed, _ ->
						if (refreshGeneration.get() == mine) {
							// By name and held longer (build 185). "1 of 10 sources failed" went by
							// in a moment and named nothing, so a source refusing us — APKMirror
							// behind Cloudflare on 2026-10-12 — read as "no updates there".
							snackBar.snackBar(viewModelScope, TextSnack(
								stringer.get(R.string.sources_not_checked, failed.joinToString()),
								duration = androidx.compose.material3.SnackbarDuration.Long
							))
						}
					},
					onSourceComplete = { completed, total, remaining ->
						// Same guard as the finally below, and for the same reason. A stopped
						// check keeps unwinding long after the tap, and every source still
						// running reports its completion on the way out — writing the banner
						// back over the blank one cancelRefresh had just set. Nothing clears it
						// afterwards, because the finally is generation-guarded too, so the
						// stale "Checking: <source>" stayed up until the app was restarted.
						if (refreshGeneration.get() == mine) {
							_refreshProgress.value = if (remaining.isNotEmpty()) {
								stringer.get(R.string.checking_sources, remaining.joinToString(", "))
							} else null
							_checkProgress.value =
								if (total > 0 && completed > 0) completed.toFloat() / total else null
							// copy(), not a fresh Loading: a new one would drop the in-flight
							// cards this state is carrying. Inside update{} so the check and the
							// write cannot be separated by a concurrent install result landing
							// between them.
							state.update {
								if (it is UpdatesUiState.Loading) it.copy(completed = completed, total = total)
								else it
							}
						}
					},
					onSourceAnswered = { if (refreshGeneration.get() == mine) answered.add(it) },
					only = only
				).collect {
					// One emission per source now, each carrying everything found so far.
					// Recorded rather than published — see partialResults for why — and the
					// banner is left to onSourceComplete, which clears it when nothing is
					// left. The last emission is the complete answer, published below.
					emitted = true
					if (refreshGeneration.get() == mine) partialResults = it
				}
				val done = answered.toSet()
				// Nothing is published when nobody answered — every source failed or timed out, or
				// the one source asked did. Publishing would wipe the cards those sources found
				// before and, on an empty screen, claim "All up to date"; the failure snackbar has
				// already said what happened, and the finally below puts the previous screen back.
				if (emitted && done.isNotEmpty() && (only == null || only in done)) {
					setSuccess(partialResults, answered = done, only = only)
					// A check of one source that found nothing changes nothing on a list the other
					// sources have filled, which reads as "did it even run?". An empty list says it
					// on the screen itself; a full one needs saying here.
					if (only != null) {
						val shown = state.value.updates()
						if (shown.isNotEmpty() && shown.none { it.source == only }) {
							snackBar.snackBar(
								viewModelScope,
								TextSnack(stringer.get(R.string.source_no_updates, only.name))
							)
						}
					}
				}
				refreshCacheSize()
			} finally {
				// Only if this is still the current check. A stopped one can take a while to
				// unwind, and by the time it gets here the user may have started another —
				// clearing the flag or replacing the list then would break the new one.
				if (refreshGeneration.get() == mine) {
					_isChecking.value = false
					_refreshProgress.value = null
					_checkProgress.value = null
					// The net for a check that published nothing — it failed before any source
					// answered, so the state is still Loading. Put back the list the shimmer
					// replaced rather than leaving the shimmer up for good. A finished check
					// has already published Success, and a stopped one was handled by
					// cancelRefresh, so in both of those this is a no-op.
					state.update { if (it is UpdatesUiState.Loading) it.restored() else it }
					badger.changeUpdatesBadge(state.value.updates().badgeCount())
				}
			}
		}
		refreshJob = job
		return job
	}

	fun hideUpdate(id: Int) = viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
		val updated = state.updateAndGet { it.withUpdates(it.mutableUpdates().removeId(id)) }
		badger.changeUpdatesBadge(updated.updates().badgeCount())
	}

	/**
	 * Skip this version (the card's Skip), or bring a skipped one back ([skip] false — the
	 * "Unskip" of a skipped card, build 179).
	 *
	 * Explicit rather than the toggle it used to be. A toggle is right only while the button and
	 * the stored list agree, and since skipped cards are kept on screen they can disagree:
	 * "Clear ignored versions" in Settings empties the list while the cards still sit among the
	 * skipped, and toggling one of those would have skipped it again.
	 *
	 * The list on screen is republished whole — the cards and the skipped ones — and setSuccess
	 * sorts them back into the two piles by the list as it is now.
	 */
	fun ignoreVersion(id: Int, skip: Boolean = true) = viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
		val ignored = prefs.ignoredVersions.get().toMutableList()
		if (skip) {
			if (id !in ignored) ignored.add(id)
		} else {
			ignored.remove(id)
		}
		prefs.ignoredVersions.put(ignored)
		setSuccess(state.value.mutableUpdates() + state.value.skipped(), keepLabel = true)
	}

	override fun cancelInstall(id: Int): Job {
		// Released BEFORE queuing behind the refresh mutex. It guards nothing that mutex
		// protects, and refresh() holds that mutex for a whole multi-source check — so the
		// next install in a batch sat suspended on the commit lock until the check finished.
		installer.finish(id)
		return viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
			state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(id, false)) }
		}
	}

	override fun finishInstall(id: Int): Job {
		// Same reason as cancelInstall: never behind the refresh mutex.
		installer.finish(id)
		return viewModelScope.launchWithMutex(mutex, Dispatchers.IO) {
			// Deliberately NOT sorted here any more. Floating a finished app to the top made
			// the whole list jump the instant an install completed — everything below shifted,
			// and on a D-pad that strands the focus somewhere the user did not put it. The
			// ordering still happens in setSuccess(), i.e. on the next refresh, so a long list
			// still gathers the handled ones at the top; it just stops moving under the user
			// mid-session. A finished card is already obvious in place: it turns tertiary and
			// its button becomes Open.
			// The one moment the origin is certain — see util/InstallRecords.kt. Looked up before
			// the list changes, then stamped onto every card of the same package so the caption
			// is right at once and not only after the next check.
			val done = state.value.updates().find { it.id == id }
			if (done != null) prefs.recordInstall(done)
			// Installed now: from the next check on it is an installed app like any other. The
			// card stays where it is, offering Open, until then.
			if (done?.watched == true) watchList.unwatch(done.packageName)
			val updated = state.updateAndGet {
				it.withUpdates(it.mutableUpdates().setIsInstalled(id).markInstalledFrom(done))
			}
			badger.changeUpdatesBadge(updated.updates().badgeCount())
		}
	}

	// Install work runs in the process-lifetime background scope (not viewModelScope)
	// so it survives leaving the app; begin()/end() keep the foreground service alive.
	override fun downloadAndRootInstall(update: AppUpdate) = background.scope.launch {
		background.begin(update.id, update.name)
		try {
			state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(update.id, true)) }
			val link = resolveLinkOrReport(update) ?: return@launch
			// Root installs one APK with pm; a split archive goes to the standard installer
			// instead, which needs no root. Refusing it wasted a whole APKMirror chain — three
			// requests and a single-use download key — before saying "not supported". RuStore's
			// parts likewise (build 189) — only when its single APK could not be had, as root asks
			// RuStore for one.
			if (link is com.apkupdater.data.ui.Link.Xapk || link is com.apkupdater.data.ui.Link.Splits) {
				// That installer needs "install unknown apps", which a root user may never have
				// granted; checkPermission() opens the setting for it, as the standard path does.
				if (installer.checkPermission()) {
					downloadAndInstall(update.id, update.packageName, link, update.name)
				} else {
					cancelInstall(update.id)
				}
				return@launch
			}
			if (link !is com.apkupdater.data.ui.Link.Url) {
				snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.root_install_not_supported)))
				cancelInstall(update.id)
				return@launch
			}
			// Download in parallel (no mutex) — rootInstall() deletes the file itself
			val file = runCatching { downloader.downloadFile(link.link, update.id) }.getOrElse {
				Log.e("UpdatesViewModel", "Error downloading ${update.packageName} for root install.", it)
				snackInstallFailure(update.name, it, update.id, update.packageName)
				cancelInstall(update.id)
				return@launch
			}
			// The download is done and the file is the installer's now: from here a Cancel would
			// stop nothing, and setting its flag would go on to mute this install's own failure.
			downloader.beginInstall(update.id)
			// Same package guard as the standard path (root installs via pm install too).
			val wrongPackage = installer.verifyPackage(file, update.packageName)
			if (wrongPackage != null) {
				file.delete()
				snackBar.snackBar(viewModelScope, TextSnack(
					stringer.get(R.string.install_error_wrong_package, wrongPackage),
					type = com.apkupdater.data.snack.SnackType.ERROR))
				cancelInstall(update.id)
				return@launch
			}
			// Install sequentially
			installMutex.withLock {
				runCatching {
					val fake = prefs.fakePlayStore.get()
					// Returns the reason now instead of a bare Boolean, so a root failure finally
					// says what pm said — and a root SUCCESS finally says anything at all, which
					// it never did on this path.
					val error = installer.rootInstall(file, fake)
					if (error == null) {
						// Only when the user is looking. notifyInstalledIfBackground posts a
						// notification otherwise, and emitting both meant a backgrounded success
						// arrived twice: as a notification, then again as a queued message.
						if (notifyOnInstall() && AppVisibility.foreground) {
							snackBar.snackBar(viewModelScope, TextSnack(
								stringer.get(R.string.install_success, update.name),
								type = com.apkupdater.data.snack.SnackType.SUCCESS))
						}
						notifyInstalledIfBackground(update)
						finishInstall(update.id)
					} else {
						file.delete()
						reportFailure(update.name, error, update.id, update.packageName)
						cancelInstall(update.id)
					}
				}.getOrElse {
					file.delete()
					Log.e("UpdatesViewModel", "Error installing ${update.packageName} with root.", it)
					snackInstallFailure(update.name, it, update.id, update.packageName)
					cancelInstall(update.id)
				}
			}
		} finally {
			background.end(update.id)
		}
	}

	override fun downloadAndShizukuInstall(update: AppUpdate) = background.scope.launch {
		background.begin(update.id, update.name)
		try {
		state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(update.id, true)) }
		val link = resolveLinkOrReport(update) ?: return@launch
		// Download in parallel (no mutex) — shizuku install methods delete files themselves
		val files = runCatching {
			when (link) {
				is com.apkupdater.data.ui.Link.Url -> {
					val file = downloader.downloadFile(link.link, update.id) { progress, total ->
						installLog.emitProgress(AppInstallProgress(update.id, progress, total))
					}
					listOf(file)
				}
				is com.apkupdater.data.ui.Link.Xapk -> {
					val file = downloader.downloadFile(link.link, update.id) { progress, total ->
						installLog.emitProgress(AppInstallProgress(update.id, progress, total))
					}
					listOf(file)
				}
				is com.apkupdater.data.ui.Link.Splits -> downloadParts(update.id, link)
				is com.apkupdater.data.ui.Link.Play -> {
					val pairs = downloadPlayFiles(update.id, link)
					if (pairs.isEmpty()) {
						reportFailure(update.name, stringer.get(R.string.play_no_files), update.id, update.packageName)
						cancelInstall(update.id)
						return@launch
					}
					pairs.map { it.second }
				}
				else -> {
					snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.shizuku_install_not_supported)))
					cancelInstall(update.id)
					return@launch
				}
			}
		}.getOrElse {
			Log.e("UpdatesViewModel", "Error downloading ${update.packageName} for Shizuku install.", it)
			// Clear the bar too, not just the button. Without this the card kept the
			// percentage it died at, so restarting the download flashed the old figure
			// for an instant before jumping back to 0 — it read like a failed resume.
			installLog.emitProgress(AppInstallProgress(update.id, 0L))
			snackInstallFailure(update.name, it, update.id, update.packageName)
			cancelInstall(update.id)
			return@launch
		}
		// Downloads are done; the wait for the install lock below can be long, and a Cancel
		// pressed during it would stop nothing while muting the failure message.
		downloader.beginInstall(update.id)
		// Install sequentially
		installMutex.withLock {
			runCatching {
				val fake = prefs.fakePlayStore.get()
				// Same package guard as the standard path — Shizuku installs via
				// pm install and would otherwise let a wrong-channel APK
				// (e.g. Brave Nightly over Beta) install alongside.
				val wrongPackage = if (link is com.apkupdater.data.ui.Link.Url)
					installer.verifyPackage(files.first(), update.packageName) else null
				if (wrongPackage != null) {
					files.forEach { it.delete() }
					snackBar.snackBar(viewModelScope, TextSnack(
						stringer.get(R.string.install_error_wrong_package, wrongPackage),
						type = com.apkupdater.data.snack.SnackType.ERROR))
					installLog.emitProgress(AppInstallProgress(update.id, 0L))
					cancelInstall(update.id)
					return@runCatching
				}
				// Shizuku can go away while a download runs; the files then go to the standard
				// installer rather than into the bin (build 183).
				if (shizukuGoneAfterDownload(update.id, update.name, update.packageName, link, files)) return@runCatching
				val error = when (link) {
					is com.apkupdater.data.ui.Link.Xapk -> installer.shizukuInstallXapk(files.first(), fake)
					is com.apkupdater.data.ui.Link.Play, is com.apkupdater.data.ui.Link.Splits -> installer.shizukuInstallSplit(files, fake)
					else -> installer.shizukuInstall(files.first(), fake)
				}
				if (error == null) {
					if (notifyOnInstall() && AppVisibility.foreground) {
						snackBar.snackBar(viewModelScope, TextSnack(
							stringer.get(R.string.install_success, update.name),
							type = com.apkupdater.data.snack.SnackType.SUCCESS))
					}
					notifyInstalledIfBackground(update)
					finishInstall(update.id)
				} else {
					files.forEach { it.delete() }
					reportFailure(update.name, error, update.id, update.packageName)
					installLog.emitProgress(AppInstallProgress(update.id, 0L))
					cancelInstall(update.id)
				}
			}.getOrElse {
				files.forEach { it.delete() }
				Log.e("UpdatesViewModel", "Error installing ${update.packageName} with Shizuku.", it)
				// Was silent: every sibling branch in this function reports, this one did not.
				snackInstallFailure(update.name, it, update.id, update.packageName)
				cancelInstall(update.id)
			}
		}
		} finally {
			background.end(update.id)
		}
	}

	override fun downloadAndInstall(update: AppUpdate) = background.scope.launch {
		if (installer.checkPermission()) {
			background.begin(update.id, update.name)
			try {
				state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(update.id, true)) }
				// No ViewModel mutex — downloads run in parallel.
				// SessionInstaller has its own mutex for commit sequencing.
				val link = resolveLinkOrReport(update) ?: return@launch
				downloadAndInstall(update.id, update.packageName, link, update.name)
			} finally {
				background.end(update.id)
			}
		}
	}

	fun installAll(
		uriHandler: androidx.compose.ui.platform.UriHandler,
		notificationPermission: androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean>? = null
	) {
		// ApkMirror normally has no direct download — install() opens its page in the browser —
		// so "Update all" used to open one browser tab per ApkMirror update on top of the real
		// installs. Those stay a manual tap, unless the user switched on in-app downloads.
		val updates = state.value.updates()
			.filter {
				// Never a watched app: it is not installed, and following one is not asking for it.
				!it.isInstalling && !it.isInstalled && !it.watched && isBatchInstallable(it)
			}
			// Nor anything without a direct APK: install() opens the release page for those, so
			// each such GitLab or GitHub card became one more browser tab.
			.filterNot { (it.link as? Link.Url)?.link?.isBlank() == true }
			// One install per app. The list shows every source's offer on purpose, so a single
			// tap can choose; "all" used to install each of them in turn, and the second download
			// of the same app either reinstalled it or failed on a signature mismatch. Prefer the
			// source it was last installed from — it already carries that source's signature —
			// and otherwise the first card.
			.groupBy { it.packageName }
			.map { (_, cards) -> cards.firstOrNull { it.installedFrom == it.source.name } ?: cards.first() }
		// Only the first carries the launcher: Android allows one permission request at a
		// time and answers the rest with an immediate cancel, filling the log with warnings.
		updates.forEachIndexed { index, update ->
			install(update, uriHandler, if (index == 0) notificationPermission else null)
		}
	}

	/** Shared with the screen, which shows "Update all" only when there is something for it. */
	fun isBatchInstallable(update: AppUpdate) =
		update.source != com.apkupdater.data.ui.ApkMirrorSource ||
			// Not an app APKMirror just refused: Update on it opens the browser, and "Update all"
			// opening a browser tab in the middle of a batch is what this filter exists to prevent.
			(isApkMirrorDirect(update) && !isApkMirrorPaused(update))

	override fun startDownloadProgress(id: Int) {
		state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(id, true)) }
	}

	override fun finishDownloadProgress(id: Int) {
		state.update { it.withUpdates(it.mutableUpdates().setIsInstalling(id, false)) }
	}

	/**
	 * Finished updates float to the top, so in a long list it stays obvious which ones were
	 * already handled. Deliberately only applied once an install COMPLETES — a card that is
	 * still installing keeps its place, otherwise its progress would jump out of view the
	 * moment the user tapped Update.
	 */
	private fun List<AppUpdate>.sortFinishedFirst() = sortedWith(
		compareByDescending<AppUpdate> { it.isInstalled }.thenBy { it.name.lowercase() }
	)

	/** The badge counts what still needs doing: a card already installed is done. */
	private fun List<AppUpdate>.badgeCount() = count { !it.isInstalled && !it.watched }.toString()

	/**
	 * Publishes the result of a check.
	 *
	 * @param answered the sources that answered it. Their cards are replaced by [updates]; every
	 * other card on screen is kept — the cards of a source that failed or timed out, and all but
	 * the chosen source's after a check of one source — minus any that no longer apply (see the
	 * filter). Null replaces the whole list, for callers republishing the list already on screen.
	 * @param only the one source a check was limited to, remembered so an empty screen can say
	 * "GitHub: no updates" instead of claiming every source is up to date.
	 * @param keepLabel set when republishing the list already on screen after the ignore list
	 * changed: nothing was checked, so the screen goes on saying what it said.
	 */
	private fun setSuccess(
		updates: List<AppUpdate>,
		answered: Set<Source>? = null,
		only: Source? = null,
		keepLabel: Boolean = false
	) {
		// Read the ignore list once, outside: the block below can be re-run under contention
		// and must stay free of side effects.
		val ignored = prefs.ignoredVersions.get().toHashSet()
		val installedFrom = prefs.installedFromMap()
		// Also outside, for the same reason: what a kept card is checked against.
		//
		// A source switched off in Settings, or an app ignored in the Apps tab, would be left out
		// of a full check — so their cards must not survive a partial one either.
		//
		// And the version each kept card's app is at NOW. Every source records the version that
		// was installed when it was checked (the card's oldVersionCode); once the app has moved
		// on — updated from somewhere else, or removed — the card describes something that no
		// longer exists and may offer an update already installed. A full check drops those by
		// not finding them again; a merge has to drop them itself. Zero means the source did not
		// know the version, so there is nothing to compare and the card stays.
		val enabled: Set<Source>
		val ignoredApps: Set<String>
		val installedNow: Map<String, Long>
		// A watched card is checked against the version last seen instead: the app is not
		// installed, so its "installed version" is always nought.
		val watchedNow = watchList.apps.value.associateBy { it.packageName }
		if (answered == null) {
			enabled = emptySet()
			ignoredApps = emptySet()
			installedNow = emptyMap()
		} else {
			enabled = updatesRepository.enabledSources().toSet()
			ignoredApps = prefs.ignoredApps.get().toSet()
			installedNow = (state.value.updates() + state.value.skipped())
				.filter { it.source !in answered }
				.map { it.packageName }
				.distinct()
				.associateWith { getInstalledVersionCode(it) }
		}
		// A refresh rebuilds the list from scratch, but downloads/installs keep running in
		// BackgroundInstaller's process-wide scope. Carry their state over, otherwise a refresh
		// would reset a running download's card back to "Update" while it is still downloading.
		// The carry-over is read INSIDE the update block on purpose: the writers that flip a
		// card to installing run on the background scope and take no mutex, so a tap landing
		// between a separate read and the write was published and then thrown away.
		val merged = state.updateAndGet { current ->
			val inFlight = current.updates()
				.filter { it.isInstalling || it.isInstalled }
				.associateBy { it.id }
			// The skipped cards are kept by the same rules: a check of one source must not lose the
			// other sources' skipped cards, or ⋮ → "Show skipped" would show fewer after it.
			val kept = if (answered == null) emptyList() else (current.updates() + current.skipped()).filter { card ->
				card.source !in answered &&
					card.source in enabled &&
					card.packageName !in ignoredApps &&
					(card.isInstalling ||
						if (card.watched) watchedNow[card.packageName].let { it != null && it.seenVersion != card.version }
						else card.oldVersionCode <= 0L ||
							(installedNow[card.packageName] ?: card.oldVersionCode) == card.oldVersionCode)
			}
			// Fresh cards first: should one ever share an id with a kept card, the fresh one is
			// what distinctBy keeps.
			val fresh = updates + kept
			val freshIds = fresh.mapTo(HashSet()) { it.id }
			// A card whose download or install is still running stays, even when the check did not
			// bring it back — its source failed, or has since published a newer version under a new
			// id. Dropping it took the Cancel button away mid-download, and when the install then
			// finished there was no card to record it against or to offer Open.
			val running = current.updates().filter { it.isInstalling && it.id !in freshIds }
			val all = (fresh + running)
				.map { it.copy(installedFrom = installedFrom[it.packageName].orEmpty()) }
				.distinctBy { it.id }
				.map { card ->
					inFlight[card.id]?.let {
						card.copy(
							isInstalling = it.isInstalling,
							isInstalled = it.isInstalled,
							progress = it.progress,
							total = it.total
						)
					} ?: card
				}
			// Sorted into two piles instead of the skipped ones being thrown away (build 179). A card
			// that is downloading or installing stays with the others whatever the list says — the
			// Cancel and the progress live on it — though Skip is disabled while one runs anyway.
			val (skipped, shown) = all.partition { it.id in ignored && !it.isInstalling }
			UpdatesUiState.Success(
				shown.sortFinishedFirst(),
				skipped = skipped.sortedBy { it.name.lowercase() },
				only = if (keepLabel) (current as? UpdatesUiState.Success)?.only else only
			)
		}
		badger.changeUpdatesBadge(merged.updates().badgeCount())
		// A real check, not a republish of the list on screen.
		if (answered != null) _lastCheck.value = LastCheck(System.currentTimeMillis(), only)
		// Nothing left to show: the menu item goes, so the switch goes with it. Left on, the next
		// Skip would leave its card on screen, dimmed, instead of taking it away.
		if (merged.skipped().isEmpty()) _showSkipped.value = false
	}

	/**
	 * Draws a new RuStore device, the counterpart of [switchPlayAccount] for that store.
	 *
	 * No network and no account: RuStore has neither. The id it keys its staged rollout on is
	 * simply thrown away, and the next check introduces itself as somebody else — which is the
	 * only way to be offered a version this device is not in line for yet. Cheap enough to need
	 * no limit; it costs one handshake on the next check.
	 */
	private var ruStoreWarmUpJob: Job? = null

	fun switchRuStoreDevice() {
		ruStoreWarmUpJob?.cancel()
		ruStoreWarmUpJob = viewModelScope.launch(Dispatchers.IO) {
			ruStoreSession.newDevice()
			Log.i("UpdatesViewModel", "RuStore device re-rolled at the user's request.")
			snackBar.snackBar(viewModelScope, TextSnack(stringer.get(R.string.rustore_device_switched)))
			// Pre-warm the new device pool immediately so the next RuStore check does not wait
			// for handshakes. Shares per-slot locks with current(), so starting a check early
			// joins the in-flight handshakes without issuing duplicate nonce calls.
			val slots = RuStoreSession.poolSize(prefs)
			coroutineScope {
				(0 until slots).forEach { slot ->
					launch { ruStoreSession.warmSlot(slot) }
				}
			}
		}
	}

	/**
	 * The user's order of the sources (build 180), as Source names. A flow so the start screen
	 * redraws the moment a tile is moved; pass its value to [enabledSources] from composition.
	 */
	private val _sourceOrder = MutableStateFlow(prefs.sourceOrder.get())
	val sourceOrder: StateFlow<List<String>> = _sourceOrder

	/** Every source in the user's order: the ones the stored list names, then the rest as before. */
	private fun orderedSources(order: List<String>): List<Source> {
		val all = updatesRepository.allSources()
		val byName = all.associateBy { it.name }
		val named = order.mapNotNull { byName[it] }.distinct()
		return named + all.filter { it !in named }
	}

	/**
	 * What the start screen's tiles and the "check only" menu offer: the sources switched on in
	 * Settings, in the user's order. Read each time rather than cached, so a source switched on
	 * or off a moment ago is already right.
	 */
	fun enabledSources(order: List<String> = _sourceOrder.value): List<Source> {
		val enabled = updatesRepository.enabledSources().toSet()
		return orderedSources(order).filter { it in enabled }
	}

	/**
	 * Moves [source] one place earlier ([delta] -1) or later (+1) among the enabled sources. It
	 * swaps places with its enabled neighbour in the full list, so the sources switched off keep
	 * where they were for the day they are switched back on. At either end it does nothing.
	 */
	fun moveSource(source: Source, delta: Int) {
		val enabled = enabledSources()
		val from = enabled.indexOf(source)
		val to = from + delta
		if (from < 0 || to !in enabled.indices) return
		val other = enabled[to]
		val names = orderedSources(_sourceOrder.value).map { it.name }.toMutableList()
		val a = names.indexOf(source.name)
		val b = names.indexOf(other.name)
		names[a] = other.name
		names[b] = source.name
		saveSourceOrder(names)
	}

	/** The "A–Z" button of the order editor: every source by name. */
	fun sortSourcesByName() =
		saveSourceOrder(orderedSources(_sourceOrder.value).sortedBy { it.name.lowercase() }.map { it.name })

	/**
	 * Picks up an order written behind this ViewModel's back — Settings' config import. Called
	 * whenever the Updates tab is opened; without it the imported order showed only after a
	 * restart, and the first move or A–Z wrote the old one back over it.
	 */
	fun reloadSourceOrder() {
		_sourceOrder.value = prefs.sourceOrder.get()
	}

	private fun saveSourceOrder(names: List<String>) {
		prefs.sourceOrder.put(names)
		_sourceOrder.value = names
	}

	/**
	 * The start screen is showing the order editor instead of the big button and the tiles
	 * (⋮ → "Order of sources"). Left by its Done button, by Back, and by any check starting.
	 */
	private val _editingOrder = MutableStateFlow(false)
	val editingOrder: StateFlow<Boolean> = _editingOrder

	fun setEditingOrder(on: Boolean) {
		_editingOrder.value = on
	}

	private val _switchingPlayAccount = MutableStateFlow(false)
	/** True while a manual switch of the Play account is under way; its menu item waits. */
	val switchingPlayAccount: StateFlow<Boolean> = _switchingPlayAccount

	/**
	 * Asks for a fresh anonymous Play account. See PlayRepository.switchAccount for why this
	 * exists next to the automatic switch, and for the once-a-minute limit the two share.
	 */
	fun switchPlayAccount() {
		if (!_switchingPlayAccount.compareAndSet(false, true)) return
		// In the banner the checks use: the menu has closed by the time this runs, and a sign-in
		// is four requests and several seconds — long enough to wonder whether the tap took. Put
		// up only if no check owns the banner, and taken down only if it is still ours, so the
		// two never erase each other's text.
		val progress = stringer.get(R.string.play_switching_account)
		_refreshProgress.compareAndSet(null, progress)
		viewModelScope.launch(Dispatchers.IO) {
			val message = try {
				when (val result = playRepository.switchAccount()) {
					PlayAccountSwitch.Done -> stringer.get(R.string.play_account_switched)
					is PlayAccountSwitch.DoneFallback ->
						stringer.get(R.string.play_account_switched_fallback, result.reason)
					PlayAccountSwitch.TooSoon -> stringer.get(R.string.play_account_switch_too_soon)
					PlayAccountSwitch.EmptyResponse -> stringer.get(R.string.play_account_switch_empty)
					is PlayAccountSwitch.Failed ->
						stringer.get(R.string.play_account_switch_failed, result.reason)
				}
			} finally {
				_refreshProgress.compareAndSet(progress, null)
				_switchingPlayAccount.value = false
			}
			snackBar.snackBar(viewModelScope, TextSnack(message))
		}
	}
}
