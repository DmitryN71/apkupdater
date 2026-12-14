package com.apkupdater.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import com.apkupdater.ui.component.TvFocus
import com.apkupdater.ui.component.tvFocusFrame
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.apkupdater.ui.component.ActionTile
import com.apkupdater.ui.component.SettingsContentRow
import com.apkupdater.ui.component.SettingsGroup
import com.apkupdater.ui.component.IconChip
import com.apkupdater.ui.component.SourceActionChip
import com.apkupdater.ui.theme.Design
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.clip
import androidx.compose.material3.pullrefresh.PullRefreshIndicator
import androidx.compose.material3.pullrefresh.pullRefresh
import androidx.compose.material3.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apkupdater.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.apkupdater.util.isAndroidTv
import com.apkupdater.util.launchIntentFor
import com.apkupdater.util.openAppInfo
import com.apkupdater.util.uninstallApp
import com.apkupdater.data.ui.AppUpdate
import com.apkupdater.data.ui.PlaySource
import com.apkupdater.data.ui.RuStoreSource
import com.apkupdater.data.ui.Source
import com.apkupdater.data.ui.UpdatesUiState
import com.apkupdater.data.ui.WatchedApp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.apkupdater.ui.component.TvWatchedItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.apkupdater.ui.component.DefaultErrorScreen
import com.apkupdater.ui.component.LoadingGrid
import com.apkupdater.ui.component.RefreshIcon
import com.apkupdater.ui.component.RequestInitialTvFocus
import com.apkupdater.ui.component.StopCheckingIcon
import com.apkupdater.ui.component.TvEqualRows
import com.apkupdater.ui.component.TvUpdateItem
import com.apkupdater.ui.component.TvIconButton
import com.apkupdater.ui.theme.statusBarColor
import com.apkupdater.util.formatBytes
import com.apkupdater.viewmodel.UpdatesViewModel


@Composable
fun UpdatesScreen(
	viewModel: UpdatesViewModel,
	onRefresh: () -> Unit = {}
) = Column {
	// The top bar is built ONCE here, outside the state branches. It used to be repeated inside
	// UpdatesScreenLoading and UpdatesScreenSuccess — two different call sites, so every switch
	// between "checking" and "done" DISPOSED the Refresh button the user had just pressed. With
	// its node gone the focus system fell back to the first item of the bottom bar and sat there
	// for the whole check, which is exactly what was reported from a TV. Hoisting it keeps the
	// button alive, so focus stays where the user left it.
	//
	// It also lets the big Check button hand the D-pad to the top-bar button before it disappears: the
	// prompt is replaced by the shimmer the moment the check starts, and a focused node that is
	// disposed drops focus to the bottom bar (build 137). The top-bar button stays put, turns
	// into the Stop ring, and is exactly where the user wants to be during a check.
	val refreshFocus = remember { FocusRequester() }
	UpdatesTopBar(viewModel, refreshFocus)
	ProgressBanner(viewModel.refreshProgress.collectAsStateWithLifecycle().value)
	WatchedSwitch(viewModel)

	// Placed once per visit to the tab, not once per refresh. UpdatesScreen survives the state
	// changes now, so LaunchedEffect(Unit) fires only when the tab is opened: it waits for the
	// list to have something in it, then puts focus on the first card. Re-firing after every
	// check would yank focus off the Refresh button the moment the check finished — the other
	// half of what was reported from the TV.
	val firstItemFocus = remember { FocusRequester() }
	val isTv = LocalContext.current.isAndroidTv()
	// Asked at the first Update tap, which is the only moment it makes sense: until now the
	// scheduled-check switch was the ONLY thing that ever requested it, so for most users every
	// notification this app posts was dropped by the system without a word — the confirmation,
	// the success and now the failure alike. The result is ignored on purpose; if the user says
	// no, the in-app messages still work exactly as before.
	val notificationPermission = rememberLauncherForActivityResult(
		ActivityResultContracts.RequestPermission()
	) {}
	// With no list yet the D-pad goes to the top bar's button instead (3.10.0): a check started on
	// Home opens this tab mid-check, and the Home button pressed for it has left with that tab —
	// so here it lands on Stop, where the check can be watched or stopped, and moves on to the
	// first card when the list arrives. Decided once, as the tab opens, so a check finishing
	// later does not take the D-pad back.
	val openedWithList = remember {
		!viewModel.isChecking.value &&
			viewModel.state().value.let { it is UpdatesUiState.Success && it.updates.isNotEmpty() }
	}
	RequestInitialTvFocus(refreshFocus, enabled = !openedWithList)
	LaunchedEffect(Unit) {
		if (!isTv) return@LaunchedEffect
		// The finished list, not the one a running check is about to replace — Home starts a
		// check and opens this tab, and focusing the old list's first card would aim at a card
		// the shimmer takes away a moment later.
		kotlinx.coroutines.flow.combine(viewModel.state(), viewModel.isChecking) { state, checking ->
			!checking && state is UpdatesUiState.Success && state.updates.isNotEmpty()
		}.first { it }
		repeat(3) {
			delay(150)
			if (runCatching { firstItemFocus.requestFocus() }.isSuccess) return@LaunchedEffect
		}
	}

	val onCheck = {
		if (isTv) runCatching { refreshFocus.requestFocus() }
		viewModel.refresh()
		Unit
	}
	val showSkipped = viewModel.showSkipped.collectAsStateWithLifecycle().value
	val showWatched = viewModel.showWatched.collectAsStateWithLifecycle().value
	val state = viewModel.state().collectAsStateWithLifecycle().value
	val watched = viewModel.watched.collectAsStateWithLifecycle().value
	val installedSide: @Composable ColumnScope.() -> Unit = {
		state.onLoading {
			UpdatesScreenLoading()
		}.onIdle {
			UpdatesScreenIdle(onRefresh, onCheck, isTv)
		}.onError {
			UpdatesScreenError()
		}.onSuccess {
			// Installed apps only (build 193): the watched ones have the other side of the switch.
			UpdatesScreenSuccess(
				viewModel, it.updates.filter { u -> !u.watched }, onRefresh, firstItemFocus, isTv, notificationPermission,
				only = it.only, onCheck = onCheck, refreshFocus = refreshFocus,
				skipped = if (showSkipped) it.skipped.filter { u -> !u.watched } else emptyList()
			)
		}
	}
	val watchedSide: @Composable ColumnScope.() -> Unit = {
		// The watched side has no Idle or Error of its own: it always has its rows to show, the
		// apps followed, whether or not a check has been run.
		if (state is UpdatesUiState.Loading) UpdatesScreenLoading()
		else WatchedScreen(viewModel, state.updates().filter { it.watched }, onRefresh, isTv, notificationPermission, refreshFocus)
	}
	// Swiped between on a phone (build 196, asked for by Dmitry). Not on a TV: there is no finger,
	// and a pager between the switch and the cards would be one more thing for the D-pad to fight.
	val twoSides = watched.isNotEmpty() || state.updates().any { it.watched }
	if (twoSides && !isTv) {
		SwipeableSides(showWatched, { viewModel.setShowWatched(it) }, installedSide, watchedSide)
	} else if (showWatched) watchedSide() else installedSide()
}

/**
 * The two sides of the Installed | Watched switch as pages, so a swipe changes side as a tap on the
 * switch does. The switch stays the one source of truth: a tap moves the pager, and a swipe that
 * settles on a page moves the switch.
 */
@Composable
private fun ColumnScope.SwipeableSides(
	showWatched: Boolean,
	onSide: (watched: Boolean) -> Unit,
	installed: @Composable ColumnScope.() -> Unit,
	watched: @Composable ColumnScope.() -> Unit
) {
	val pager = rememberPagerState(initialPage = if (showWatched) 1 else 0) { 2 }
	val currentOnSide by rememberUpdatedState(onSide)
	LaunchedEffect(showWatched) {
		val target = if (showWatched) 1 else 0
		if (pager.currentPage != target) pager.animateScrollToPage(target)
	}
	// settledPage, not currentPage: the latter flips halfway through a drag, and the switch would
	// then jump back and forth under a finger that has not let go yet.
	LaunchedEffect(pager) {
		snapshotFlow { pager.settledPage }.collect { currentOnSide(it == 1) }
	}
	HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
		Column(Modifier.fillMaxSize()) {
			if (page == 1) watched() else installed()
		}
	}
}

/**
 * Installed | Watched (build 193). Not drawn at all until something is watched, so for everyone who
 * never uses the watchlist the tab looks exactly as it did. Each side carries its own count of what
 * is new; the badge on the bottom bar counts the installed side alone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchedSwitch(viewModel: UpdatesViewModel) {
	val watched = viewModel.watched.collectAsStateWithLifecycle().value
	val cards = viewModel.state().collectAsStateWithLifecycle().value.updates()
	val showWatched = viewModel.showWatched.collectAsStateWithLifecycle().value
	val watchedCards = cards.filter { it.watched }
	if (watched.isEmpty() && watchedCards.isEmpty()) {
		// The last watched app went from somewhere else (Search): back to the only side there is.
		if (showWatched) LaunchedEffect(Unit) { viewModel.setShowWatched(false) }
		return
	}
	val installedNew = cards.count { !it.watched && !it.isInstalled }
	val watchedNew = watchedCards.filter { !it.isInstalled }.distinctBy { it.packageName }.size
	SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
		SwitchSide(
			stringResource(R.string.updates_side_installed), installedNew,
			selected = !showWatched, index = 0
		) { viewModel.setShowWatched(false) }
		SwitchSide(
			stringResource(R.string.updates_side_watched), watchedNew,
			selected = showWatched, index = 1
		) { viewModel.setShowWatched(true) }
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun androidx.compose.material3.SingleChoiceSegmentedButtonRowScope.SwitchSide(
	label: String,
	count: Int,
	selected: Boolean,
	index: Int,
	onClick: () -> Unit
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = SegmentedButtonDefaults.itemShape(index, 2)
	SegmentedButton(
		selected = selected,
		onClick = onClick,
		shape = shape,
		// The app's own focus frame: the segment's built-in focus layer is too faint on a TV.
		modifier = Modifier.tvFocusFrame(focused, shape),
		interactionSource = interaction,
		// No tick: the filled side already says which is chosen, and on a narrow phone the tick
		// costs the room "Отслеживаемые · 2" needs.
		icon = {}
	) {
		Text(
			if (count > 0) "$label · $count" else label,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
	}
}

/** A section header on the Watched side: a row of its own, not a card, and no focus stop. */
private data class WatchedHeader(val text: String)

/**
 * The Watched side (build 193): the new versions of watched apps as cards, with Seen where an
 * update has Skip, then every other watched app as a row — what is followed, and where to stop.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.WatchedScreen(
	viewModel: UpdatesViewModel,
	cards: List<AppUpdate>,
	onRefresh: () -> Unit,
	isTv: Boolean,
	notificationPermission: ManagedActivityResultLauncher<String, Boolean>?,
	refreshFocus: FocusRequester
) {
	val handler = LocalUriHandler.current
	val context = LocalContext.current
	val watched = viewModel.watched.collectAsStateWithLifecycle().value
	val lastCheck = viewModel.lastCheck.collectAsStateWithLifecycle().value
	val withNews = cards.mapTo(HashSet()) { it.packageName }
	// The rows without news, in two groups under a header each, so a row reads as settled rather
	// than as something waiting (Dmitry, on the first build): checked with nothing newer than the
	// version seen, or not looked at by any check yet — no check since the app started, or added
	// after the last one.
	val (unchecked, settled) = watched
		.filter { it.packageName !in withNews }
		.sortedBy { it.name.lowercase() }
		.partition { lastCheck == null || it.addedAt > lastCheck.at }
	val nothingNew = lastCheck?.only?.let { stringResource(R.string.watched_nothing_new_on, it.name) }
		?: stringResource(R.string.watched_nothing_new)
	val notChecked = stringResource(R.string.watched_not_checked)
	val entries: List<Any> = buildList {
		addAll(cards.sortedBy { it.name.lowercase() })
		if (settled.isNotEmpty()) {
			add(WatchedHeader(nothingNew))
			addAll(settled)
		}
		if (unchecked.isNotEmpty()) {
			add(WatchedHeader(notChecked))
			addAll(unchecked)
		}
	}
	val pullState = rememberPullRefreshState(refreshing = false, onRefresh = onRefresh)
	Box(Modifier.weight(1f).fillMaxWidth().pullRefresh(pullState, enabled = !isTv)) {
		TvEqualRows(entries, itemKey = { entry ->
			when (entry) {
				is AppUpdate -> entry.id
				is WatchedApp -> "watched:${entry.packageName}"
				is WatchedHeader -> "header:${entry.text}"
				else -> entry.hashCode()
			}
		}, fullRow = { it is WatchedHeader }) { entry, cardModifier ->
			when (entry) {
				is AppUpdate -> TvUpdateItem(
					entry,
					modifier = cardModifier,
					{ viewModel.install(entry, handler, notificationPermission) },
					{
						// The card leaves the list, and a focused button that is disposed drops the
						// D-pad to the bottom bar (build 137). The top bar is always there.
						if (isTv) runCatching { refreshFocus.requestFocus() }
						viewModel.markSeen(entry)
					},
					onOpen = { packageName ->
						context.launchIntentFor(packageName)?.let { context.startActivity(it) }
					},
					onHide = { viewModel.hideUpdate(it) },
					onSourceClick = if (entry.sourceUrl.isNotEmpty()) {{ handler.openUri(entry.sourceUrl) }} else null,
					onDownload = { viewModel.downloadToFolder(it) },
					onCancel = { viewModel.userCancelInstall(it) },
					onUnwatch = {
						if (isTv) runCatching { refreshFocus.requestFocus() }
						viewModel.unwatch(entry.packageName)
					}
				)
				is WatchedApp -> TvWatchedItem(entry, cardModifier) {
					if (isTv) runCatching { refreshFocus.requestFocus() }
					viewModel.unwatch(it)
				}
				is WatchedHeader -> Text(
					entry.text,
					style = MaterialTheme.typography.labelLarge,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					modifier = cardModifier.padding(start = 8.dp, top = 8.dp)
				)
				else -> {}
			}
		}
		if (!isTv) PullRefreshIndicator(
			false, pullState,
			Modifier.align(Alignment.TopCenter),
			contentColor = MaterialTheme.colorScheme.primary
		)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesTopBar(
	viewModel: UpdatesViewModel,
	refreshFocus: FocusRequester
) = TopAppBar(
	// One line, ellipsised: with the cache chip, Refresh and ⋮ all showing, a narrow phone has
	// little room left, and a two-line title in a one-line bar is cut off mid-word.
	title = { Text(stringResource(R.string.tab_updates), maxLines = 1, overflow = TextOverflow.Ellipsis) },
	colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.statusBarColor()),
	actions = {
		// Recount on entering the tab. The figure used to be refreshed only by an update
		// check, so downloads started from Search left it stale at zero — the chip stayed
		// hidden while there really were tens of megabytes sitting in the cache.
		androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refreshCacheSize() }
		val isTv = LocalContext.current.isAndroidTv()
		val cache = viewModel.cacheSize.collectAsStateWithLifecycle().value
		if (cache > 0L) {
			// Also a D-pad stop, and the one that had no focus indication at all.
			val chipInteraction = remember { MutableInteractionSource() }
			val chipFocused by chipInteraction.collectIsFocusedAsState()
			val chipContent = if (chipFocused) MaterialTheme.colorScheme.onSurface
				else MaterialTheme.colorScheme.onSecondaryContainer
			Row(
				Modifier
					.padding(end = 4.dp)
					.clip(RoundedCornerShape(50))
					.background(MaterialTheme.colorScheme.secondaryContainer)
					.tvFocusFrame(chipFocused, RoundedCornerShape(50))
					.clickable(interactionSource = chipInteraction, indication = null) {
						// Clearing zeroes the size and the chip leaves the composition while it holds
						// the D-pad, which drops focus to the bottom bar (the disposed-node trap of
						// build 137). Its right-hand neighbour is the natural place to land.
						if (isTv) runCatching { refreshFocus.requestFocus() }
						viewModel.clearCache()
					}
					.padding(horizontal = 12.dp, vertical = 6.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				Icon(
					painterResource(R.drawable.ic_cleanup),
					stringResource(R.string.clear_cache_cd),
					Modifier.size(16.dp),
					tint = chipContent
				)
				Spacer(Modifier.width(4.dp))
				Text(
					formatBytes(cache),
					style = MaterialTheme.typography.labelMedium,
					color = chipContent
				)
			}
		}
		// The button IS the progress indicator now. It used to sit idle in the corner while a
		// separate spinner turned in the middle of the screen, and there was no way at all to
		// stop a check — which matters, because one slow source holds up the whole list long
		// after the others have answered.
		val checking = viewModel.isChecking.collectAsStateWithLifecycle().value
		val checkProgress = viewModel.checkProgress.collectAsStateWithLifecycle().value
		TvIconButton(
			onClick = { if (checking) viewModel.cancelRefresh() else viewModel.refresh() },
			modifier = Modifier.focusRequester(refreshFocus)
		) {
			if (checking) {
				StopCheckingIcon(stringResource(R.string.stop_checking), checkProgress)
			} else {
				RefreshIcon(stringResource(R.string.refresh_updates))
			}
		}
		UpdatesMoreAction(viewModel, checking)
	},
	navigationIcon = {
		Box(Modifier.minimumInteractiveComponentSize().size(40.dp), Alignment.Center) {
			Icon(Icons.Filled.Sync, null)
		}
	}
)

/**
 * The ⋮ menu: check one source by itself, Play's and RuStore's own actions, and the skipped
 * versions. The order of the sources and the way to Settings › Sources are on Home's ⋮ (3.10.0).
 *
 * During a check the source items are disabled, never the button. Disabling the button would remove a
 * D-pad stop the moment a check began, and after picking a source from this very menu the focus
 * is on this button — so it would drop to the bottom bar, the disposed-node trap of build 137.
 * Only one check runs at a time, so a source picked mid-check would silently do nothing; greyed
 * out, the item says so instead.
 */
@Composable
fun UpdatesMoreAction(
	viewModel: UpdatesViewModel,
	checking: Boolean
) {
	var open by remember { mutableStateOf(false) }
	val switching by viewModel.switchingPlayAccount.collectAsStateWithLifecycle()
	val state = viewModel.state().collectAsStateWithLifecycle().value
	val skippedCount = state.skipped().size
	val showSkipped by viewModel.showSkipped.collectAsStateWithLifecycle()
	val sourceOrder by viewModel.sourceOrder.collectAsStateWithLifecycle()
	Box {
		TvIconButton(onClick = { open = true }) {
			Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options_cd))
		}
		DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
			// Read each time the menu opens, so a source switched on or off in Settings a moment
			// ago is already right. Only the enabled ones: a source is off for a reason.
			val sources = viewModel.enabledSources(sourceOrder)
			Text(
				stringResource(R.string.check_only),
				Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
				style = MaterialTheme.typography.labelMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
			sources.forEach { source ->
				DropdownMenuItem(
					text = { Text(source.name) },
					onClick = {
						open = false
						// Through the shimmer, like the Refresh button. Keeping the list live during
						// the check was tried first and was worse: the result re-sorts the list,
						// and TvEqualRows keys each row by its first card, so one card more or less
						// rebuilds every row below it — disposing whichever card held the D-pad and
						// dropping focus to the bottom bar. And taps on a live card during a check
						// queue behind the check's lock, so Skip or Hide seemed to do nothing.
						viewModel.refresh(only = source)
					},
					leadingIcon = {
						Icon(painterResource(source.resourceId), null, Modifier.size(20.dp))
					},
					enabled = !checking
				)
			}
			// Play's and RuStore's own actions; on Home they sit under the tiles.
			if (PlaySource in sources || RuStoreSource in sources) {
				HorizontalDivider(Modifier.padding(vertical = 4.dp))
			}
			if (RuStoreSource in sources) {
				DropdownMenuItem(
					text = { Text(stringResource(R.string.rustore_switch_device)) },
					onClick = {
						open = false
						viewModel.switchRuStoreDevice()
					},
					leadingIcon = {
						Icon(painterResource(R.drawable.ic_rustore), null, Modifier.size(20.dp))
					},
					// Nothing disables it: there is no network call and no limit behind it, and
					// the new device is only introduced on the NEXT check anyway.
				)
			}
			if (PlaySource in sources) {
				DropdownMenuItem(
					text = { Text(stringResource(R.string.play_switch_account)) },
					onClick = {
						open = false
						viewModel.switchPlayAccount()
					},
					leadingIcon = {
						Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
					},
					// Allowed during a check. Sign-ins and session reads share one lock in
					// PlayRepository, so a running check finishes on the session it started with
					// and the next check gets the new account.
					enabled = !switching
				)
			}
			// Only when the last check found something skipped: the skip list itself holds
			// hashes, not names, so there is nothing to show before a check has met the cards.
			if (skippedCount > 0) {
				HorizontalDivider(Modifier.padding(vertical = 4.dp))
				DropdownMenuItem(
					text = {
						Text(
							if (showSkipped) stringResource(R.string.hide_skipped)
							else stringResource(R.string.show_skipped, skippedCount)
						)
					},
					onClick = {
						open = false
						viewModel.toggleShowSkipped()
					},
					leadingIcon = {
						Icon(
							if (showSkipped) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
							null,
							Modifier.size(20.dp)
						)
					}
				)
			}
		}
	}
}

/**
 * The Updates tab before anything has been checked — checking at launch is off. The big button
 * checks every source; one source at a time is Home's job, and the hint says so.
 *
 * Pull-to-refresh works here too on a phone, for the same reason it does on an empty list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.UpdatesScreenIdle(
	onRefresh: () -> Unit,
	onCheck: () -> Unit,
	isTv: Boolean
) {
	val pullState = rememberPullRefreshState(refreshing = false, onRefresh = onRefresh)
	val pullEnabled = !isTv
	Box(Modifier.weight(1f).fillMaxWidth().pullRefresh(pullState, enabled = pullEnabled)) {
		UpdatesEmpty(
			stringResource(R.string.updates_not_checked),
			stringResource(R.string.updates_not_checked_hint),
			onCheck
		)
		if (pullEnabled) PullRefreshIndicator(
			false, pullState,
			Modifier.align(Alignment.TopCenter),
			contentColor = MaterialTheme.colorScheme.primary
		)
	}
}

/**
 * An Updates tab with nothing to list: the big button, a title saying why there is nothing, and a
 * hint saying what the button does. Centred when it fits, scrolling when it does not — the scroll
 * also gives pull-to-refresh something to pull.
 */
@Composable
fun UpdatesEmpty(title: String, hint: String, onCheck: () -> Unit) =
	BoxWithConstraints(Modifier.fillMaxSize()) {
		val screenHeight = maxHeight
		Column(
			Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
		) {
			Column(
				Modifier
					.fillMaxWidth()
					.heightIn(min = screenHeight)
					.padding(horizontal = 32.dp, vertical = Design.ScreenPadding),
				verticalArrangement = Arrangement.Center,
				horizontalAlignment = Alignment.CenterHorizontally
			) {
				// Named for what it does, not by the title: the title is a result.
				BigCheckButton(stringResource(R.string.refresh_updates), onCheck)
				Spacer(Modifier.height(20.dp))
				Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
				Spacer(Modifier.height(6.dp))
				Text(
					hint,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.Center
				)
			}
		}
	}

/**
 * The big round Check button in the middle of Home's [StartScreen] and of an empty Updates tab.
 *
 * It duplicates the top-bar button on purpose. With checking at launch off by default, the
 * Updates tab opens empty, and a small icon in a corner is not an answer to "why is there
 * nothing here?" — this is. On a TV it takes the D-pad as soon as it appears, so a single OK
 * starts the check.
 *
 * Focus keeps the button's own colour and adds the app's TvFocus frame, on Surface's own border
 * so it follows the circle. Surface's own onClick draws the press ripple and the focus layer
 * clipped to the circle, where a clickable on an outer modifier would draw them in a square
 * around it.
 */
@Composable
fun BigCheckButton(
	contentDescription: String,
	onCheck: () -> Unit,
	pullProgress: Float = 0f,
	pullReady: Boolean = pullProgress >= 1f,
	modifier: Modifier = Modifier
) {
	val focus = remember { FocusRequester() }
	RequestInitialTvFocus(focus)
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val clampedPull = pullProgress.coerceIn(0f, 1f)
	val scale by animateFloatAsState(
		targetValue = if (pullReady) 1.08f else 1f + clampedPull * 0.04f,
		animationSpec = spring(
			dampingRatio = Spring.DampingRatioMediumBouncy,
			stiffness = Spring.StiffnessMedium
		),
		label = "bigCheckScale"
	)
	val containerColor by animateColorAsState(
		targetValue = if (pullReady) MaterialTheme.colorScheme.primary
			else MaterialTheme.colorScheme.primaryContainer,
		animationSpec = tween(durationMillis = 150),
		label = "bigCheckContainerColor"
	)
	val iconColor by animateColorAsState(
		targetValue = if (pullReady) MaterialTheme.colorScheme.onPrimary
			else MaterialTheme.colorScheme.onPrimaryContainer,
		animationSpec = tween(durationMillis = 150),
		label = "bigCheckIconColor"
	)
	val ringTrackColor = MaterialTheme.colorScheme.outlineVariant
	val ringProgressColor = MaterialTheme.colorScheme.primary
	Box(
		modifier = modifier.size(96.dp),
		contentAlignment = Alignment.Center
	) {
		if (clampedPull > 0.01f) {
			val ringAlpha = (clampedPull * 3f).coerceIn(0f, 1f)
			Canvas(
				modifier = Modifier
					.requiredSize(114.dp)
					.graphicsLayer {
						scaleX = scale
						scaleY = scale
					}
			) {
				val strokeWidth = 4.dp.toPx()
				val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
				drawArc(
					color = ringTrackColor.copy(alpha = ringAlpha * 0.45f),
					startAngle = -90f,
					sweepAngle = 360f,
					useCenter = false,
					style = stroke
				)
				drawArc(
					color = ringProgressColor.copy(alpha = ringAlpha),
					startAngle = -90f,
					sweepAngle = clampedPull * 360f,
					useCenter = false,
					style = stroke
				)
			}
		}
		Surface(
			onClick = onCheck,
			modifier = Modifier
				.size(96.dp)
				.graphicsLayer {
					scaleX = scale
					scaleY = scale
				}
				.focusRequester(focus),
			shape = CircleShape,
			color = containerColor,
			contentColor = iconColor,
			// Thicker than the usual frame: it goes round a 96 dp circle, alone on the screen.
			border = if (focused) BorderStroke(3.dp, TvFocus.frame) else null,
			interactionSource = interaction
		) {
			Box(contentAlignment = Alignment.Center) {
				Icon(
					painterResource(R.drawable.ic_refresh),
					contentDescription = contentDescription,
					modifier = Modifier
						.size(44.dp)
						.graphicsLayer {
							rotationZ = pullProgress.coerceIn(0f, 1.25f) * 360f
						}
				)
			}
		}
	}
}

@Composable
fun ProgressBanner(text: String?) {
	if (text != null) {
		Text(
			text,
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = TextAlign.Center,
			modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
		)
	}
}

@Composable
fun ColumnScope.UpdatesScreenLoading() {
	// No pull-to-refresh at all on this branch, indicator or gesture.
	//
	// The indicator used to reflect a running check, so it sat spinning in the middle of the
	// screen for the whole check — a second indicator on top of the shimmer, while the Refresh
	// button that could have been showing it sat idle in the corner. The button spins now.
	// Keeping the gesture without its indicator was worse than either: a check is already
	// running, so a pull starts nothing the user can see, and each one queued another whole
	// check behind the mutex. The Success branches below keep both, where a pull is the only
	// way to start a check and its indicator is direct feedback for the drag.
	Box(Modifier.weight(1f).fillMaxWidth()) {
		LoadingGrid()
	}
}

@Composable
fun UpdatesScreenError() = DefaultErrorScreen()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScope.UpdatesScreenSuccess(
	viewModel: UpdatesViewModel,
	updates: List<AppUpdate>,
	onRefresh: () -> Unit = {},
	firstItemFocus: FocusRequester? = null,
	isTv: Boolean = false,
	notificationPermission: ManagedActivityResultLauncher<String, Boolean>? = null,
	only: Source? = null,
	onCheck: () -> Unit = {},
	refreshFocus: FocusRequester? = null,
	/** Drawn after [updates], dimmed, with Unskip as their one button. Empty unless ⋮ → "Show skipped". */
	skipped: List<AppUpdate> = emptyList()
) {
	val handler = LocalUriHandler.current
	val context = LocalContext.current
	// Gesture feedback ONLY: this never reflects that a check is running.
	//
	// Driven by it, this indicator hung in the middle of the screen for the entire check: the
	// very duplicate that was taken off the shimmer branch, just reached by pulling instead of
	// tapping. Pulling keeps working and the indicator still follows the finger; what shows
	// that a check is RUNNING is the button in the corner, and only that.
	val pullState = rememberPullRefreshState(refreshing = false, onRefresh = onRefresh)
	// Off on a television, where there is no finger to pull. Left on, the D-pad pulled it: a
	// focus move that has to bring a card into view scrolls the grid, foundation dispatches
	// that scroll as NestedScrollSource.UserInput — the same value the deprecated Drag names,
	// and the only one our nested-scroll connection lets through — and once the grid can go no
	// further the unconsumed remainder lands in onPull. Nothing ever releases it, because a
	// programmatic scroll has no fling and onRelease only runs from onPreFling, so the
	// indicator stayed parked between the cards and twitched with every focus move. Reported
	// by Dmitry from his own TV, in compact mode, where the whole list fits and so EVERY
	// focus move is such a remainder.
	val pullEnabled = !isTv
	if (updates.isEmpty() && skipped.isEmpty()) {
		Box(Modifier.weight(1f).fillMaxWidth().pullRefresh(pullState, enabled = pullEnabled)) {
			// "All up to date" only when every source was asked. After a check of one source it
			// would be a claim about all the sources that were not checked, so the title names
			// the one that was, and the button offers the full check.
			UpdatesEmpty(
				title = if (only != null) stringResource(R.string.source_no_updates, only.name)
					else stringResource(R.string.all_up_to_date),
				hint = stringResource(R.string.check_all_prompt),
				onCheck = onCheck
			)
			if (pullEnabled) PullRefreshIndicator(
				false, pullState,
				Modifier.align(Alignment.TopCenter),
				contentColor = MaterialTheme.colorScheme.primary
			)
		}
	} else {
		val firstId = updates.firstOrNull()?.id
		// Same exclusion as installAll: an ApkMirror update cannot be batch-installed unless the
		// user switched on in-app downloads, so otherwise it must not make the button appear.
		val pendingUpdates = updates.filter { !it.isInstalled && viewModel.isBatchInstallable(it) }
		val showFab = pendingUpdates.size > 1 && !pendingUpdates.any { it.isInstalling }
		val gridPadding = if (showFab) PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 80.dp)
			else PaddingValues(horizontal = 8.dp, vertical = 8.dp)

		Box(Modifier.weight(1f).fillMaxWidth().pullRefresh(pullState, enabled = pullEnabled)) {
			// The skipped cards last, so the ones that need doing keep their places at the top.
			val skippedIds = skipped.mapTo(HashSet()) { it.id }
			TvEqualRows(updates + skipped, itemKey = { it.id }, contentPadding = gridPadding) { update, cardModifier ->
					val isSkipped = update.id in skippedIds
					TvUpdateItem(
						update,
						modifier = cardModifier,
						{ viewModel.install(update, handler, notificationPermission) },
						{
							// Skip and Unskip both move the card to the other pile, which TvEqualRows
							// builds as another row: the focused button is disposed and the D-pad
							// falls to the bottom bar (build 137). The top bar is always there.
							if (isTv) refreshFocus?.let { runCatching { it.requestFocus() } }
							viewModel.ignoreVersion(update.id, skip = !isSkipped)
						},
						onOpen = { packageName ->
							context.launchIntentFor(packageName)?.let {
								context.startActivity(it)
							}
						},
						onHide = { viewModel.hideUpdate(it) },
						onSourceClick = if (update.sourceUrl.isNotEmpty()) {{ handler.openUri(update.sourceUrl) }} else null,
						onDownload = { viewModel.downloadToFolder(it) },
						onCancel = { viewModel.userCancelInstall(it) },
						onOpenAppInfo = { context.openAppInfo(update.packageName) },
						onUninstall = { context.uninstallApp(update.packageName) },
						firstItemFocus = if (isTv && update.id == firstId) firstItemFocus else null,
						skipped = isSkipped
					)
			}
			if (showFab) {
				Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
					TooltipBox(
						positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
						tooltip = { PlainTooltip { Text(stringResource(R.string.install_all)) } },
						state = rememberTooltipState()
					) {
						FloatingActionButton(
							onClick = {
								// The button hides itself once an install is running, and a focused node
								// that leaves the composition drops the D-pad to the bottom bar. The
								// top-bar button is always there.
								if (isTv) refreshFocus?.let { runCatching { it.requestFocus() } }
								viewModel.installAll(handler, notificationPermission)
							},
							containerColor = MaterialTheme.colorScheme.primaryContainer,
							contentColor = MaterialTheme.colorScheme.onPrimaryContainer
						) {
							// ic_install (a phone taking an arrow), not ic_update_all. Those two
							// drawables were the SAME glyph — an arrow into a tray, Material's
							// download mark — written as two different paths, so "Update all"
							// wore the icon the Download button on every card already wears.
							// Reported on 4PDA by kuwahara, who read the button as a second
							// Download and could not find the update-all action at all.
							Icon(painterResource(R.drawable.ic_install), contentDescription = stringResource(R.string.install_all))
						}
					}
				}
			}
			if (pullEnabled) PullRefreshIndicator(
				false, pullState,
				Modifier.align(Alignment.TopCenter),
				contentColor = MaterialTheme.colorScheme.primary
			)
		}
	}
}
