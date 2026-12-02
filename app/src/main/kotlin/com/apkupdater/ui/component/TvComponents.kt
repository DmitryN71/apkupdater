package com.apkupdater.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.ui.graphics.Shape
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import com.apkupdater.R
import com.apkupdater.data.ui.AppInstalled
import com.apkupdater.data.ui.AppUpdate
import com.apkupdater.data.ui.ApkMirrorSource
import com.apkupdater.data.ui.Link
import com.apkupdater.data.ui.ReleaseType
import com.apkupdater.data.ui.Source
import com.apkupdater.data.ui.WatchedApp
import com.apkupdater.util.ApkMirrorDownload
import com.apkupdater.util.getAppName
import kotlinx.coroutines.delay
import com.apkupdater.util.installerLabel
import com.apkupdater.util.isAndroidTv
import com.apkupdater.util.isPackageUninstallable
import com.apkupdater.util.packageApplicationFlags
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import com.apkupdater.util.toAnnotatedString
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.Color
import com.apkupdater.prefs.Prefs
import org.koin.compose.koinInject

/** Used only by `@Preview` scenes to render specific D-pad focus states on frame 0. */
internal val LocalPreviewFocusTarget = compositionLocalOf<String?> { null }
internal val LocalPreviewCompactCards = compositionLocalOf { false }


@Composable
fun VersionChip(
	version: String,
	isNew: Boolean = false,
	modifier: Modifier = Modifier
) {
	val bgColor = if (isNew) MaterialTheme.colorScheme.primaryContainer
		else MaterialTheme.colorScheme.surfaceVariant
	val textColor = if (isNew) MaterialTheme.colorScheme.onPrimaryContainer
		else MaterialTheme.colorScheme.onSurfaceVariant
	Text(
		version,
		color = textColor,
		style = MaterialTheme.typography.labelSmall,
		maxLines = 1,
		modifier = modifier
			.background(bgColor, RoundedCornerShape(12.dp))
			.padding(horizontal = 8.dp, vertical = 2.dp)
	)
}

/**
 * Warns that this version is not a finished release. Deliberately the only coloured chip in the
 * row — size and date are neutral surfaceVariant, so the eye goes to this one and only when
 * there is something to say. Stable draws nothing at all.
 */
@Composable
fun ReleaseTypeChip(releaseType: ReleaseType, modifier: Modifier = Modifier) {
	val label = releaseType.labelRes ?: return
	Text(
		stringResource(label),
		color = MaterialTheme.colorScheme.onTertiaryContainer,
		style = MaterialTheme.typography.labelSmall,
		maxLines = 1,
		modifier = modifier
			.background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(12.dp))
			.padding(horizontal = 8.dp, vertical = 2.dp)
	)
}

/**
 * Where the user last installed this app from, through this app. Says "installed from here" on
 * the card whose source matches — the one to pick again when the same app is listed from several
 * — and "last time: X" on the others. Draws nothing when there is no record. Informs, decides
 * nothing: no card is hidden or reordered by it.
 */
@Composable
fun ProvenanceChip(installedFrom: String, source: Source?, modifier: Modifier = Modifier) {
	if (installedFrom.isEmpty()) return
	val fromHere = source != null && source.name == installedFrom
	val text = if (fromHere) stringResource(R.string.installed_from_here)
		else stringResource(R.string.installed_last_from, installedFrom)
	val background = if (fromHere) MaterialTheme.colorScheme.secondaryContainer
		else MaterialTheme.colorScheme.surfaceVariant
	val content = if (fromHere) MaterialTheme.colorScheme.onSecondaryContainer
		else MaterialTheme.colorScheme.onSurfaceVariant
	Text(
		text,
		color = content,
		style = MaterialTheme.typography.labelSmall,
		maxLines = 1,
		// Belt and braces: wherever it still runs out of room, it must end in an ellipsis rather
		// than be cut mid-word, so it reads as shortened rather than as the whole message.
		overflow = TextOverflow.Ellipsis,
		modifier = modifier
			.background(background, RoundedCornerShape(12.dp))
			.padding(horizontal = 8.dp, vertical = 2.dp)
	)
}

/**
 * Which store put this app on the device. Quiet on purpose — it is context, not a warning, and
 * the eye should still go to the release-type chip when there is one.
 */
@Composable
fun InstallerChip(installer: String, modifier: Modifier = Modifier) {
	Row(
		modifier = modifier
			.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
			.padding(horizontal = 8.dp, vertical = 2.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(4.dp)
	) {
		Icon(
			Icons.Outlined.Inventory2,
			contentDescription = null,
			tint = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.size(13.dp)
		)
		Text(
			installer,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			style = MaterialTheme.typography.labelSmall,
			maxLines = 1
		)
	}
}

@Composable
fun SourceChip(source: Source, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
	val shape = RoundedCornerShape(50)
	val clickable = onClick != null
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current == "source" else rawFocused
	// Clickable chips read as a link (primary tonal + open-in-new icon). On TV,
	// D-pad focus fills the pill solid primary — the same clean highlight the
	// action buttons use, instead of a rectangular focus box.
	val background = when {
		focused -> MaterialTheme.colorScheme.primary
		clickable -> MaterialTheme.colorScheme.primaryContainer
		else -> MaterialTheme.colorScheme.secondaryContainer
	}
	val foreground = when {
		focused -> MaterialTheme.colorScheme.onPrimary
		clickable -> MaterialTheme.colorScheme.onPrimaryContainer
		else -> MaterialTheme.colorScheme.onSecondaryContainer
	}
	Row(
		modifier = modifier
			.background(background, shape)
			.then(if (clickable) Modifier.clickable(interactionSource = interaction, indication = null) { onClick() } else Modifier)
			.padding(horizontal = 10.dp, vertical = 5.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(5.dp)
	) {
		SourceIcon(source, Modifier.size(16.dp))
		Text(
			source.name,
			style = MaterialTheme.typography.labelMedium,
			fontWeight = FontWeight.Bold,
			color = foreground
		)
		if (clickable) {
			Icon(
				Icons.AutoMirrored.Filled.OpenInNew,
				contentDescription = null,
				tint = foreground,
				modifier = Modifier.size(12.dp)
			)
		}
	}
}

/**
 * A horizontal-scroll modifier that walks its content to the end and back whenever the content
 * is wider than the space it was given.
 *
 * The version row has behaved this way for a long time; the compact card needs the same for the
 * app name, which is the one thing there that cannot be shortened without losing the point. The
 * walk itself is opt-in through the text-animations setting — text that never stops moving is
 * hard to read, and worse on a screen you glance at.
 */
@Composable
internal fun bounceScroll(animate: Boolean): Modifier {
	val scrollState = rememberScrollState()
	val overflow = scrollState.maxValue
	if (overflow > 0 && animate) {
		val transition = rememberInfiniteTransition(label = "bounce")
		val fraction by transition.animateFloat(
			initialValue = 0f, targetValue = 1f,
			animationSpec = infiniteRepeatable(
				animation = tween(durationMillis = 3000, delayMillis = 1500),
				repeatMode = RepeatMode.Reverse
			), label = "scroll"
		)
		androidx.compose.runtime.LaunchedEffect(fraction) {
			scrollState.scrollTo((overflow * fraction).toInt())
		}
	}
	return Modifier.horizontalScroll(scrollState)
}

/**
 * The Apps tab's card body: two lines and a 48 dp icon — the name, then the installed version,
 * the store that put the app here and the package name in one row that scrolls.
 *
 * It used to be the compact half of a layout shared with the Updates and Search cards. Those have
 * their own header since build 178 (UpdateCardHeader), and this kept only what the Apps tab draws.
 * The package name stays on the face here, unlike there: nothing on this tab expands, and its own
 * search box matches on the package (AppsScreen), so hiding it would leave people searching for
 * text they cannot see.
 */
@Composable
fun TvCommonItem(
	packageName: String,
	name: String,
	version: String,
	/** Already-readable name of the installing store, "" to draw nothing. See installerLabel. */
	installer: String = ""
) {
	// Read once, unconditionally — koinInject<Prefs>() is @Composable and must not be
	// called behind a short-circuit (overflow flips 0→N after layout measures).
	val animateText = if (LocalInspectionMode.current) false else koinInject<Prefs>().playTextAnimations.get()
	Row(
		Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		// 52 dp of box with a 2 dp inset leaves 48 dp of icon — a launcher-sized icon. The default
		// 10 dp inset is written for a 100 dp image.
		LoadingImageApp(packageName, Modifier.size(52.dp), padding = 2.dp)
		// weight(1f), or this column takes the whole row: a Row measures its unweighted children
		// first, each against everything that is left, and only then divides the remainder among
		// the weighted ones. Unweighted here, the column would leave nothing for the buttons
		// beside it.
		Column(Modifier.padding(start = 10.dp).weight(1f)) {
			// Scrolls rather than ending in an ellipsis: "1Password: Password Ma…" is the real
			// case. titleLarge would eat the height the smaller icon saves.
			Text(
				name.ifEmpty { LocalContext.current.getAppName(packageName) }.ifEmpty { packageName },
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.Bold,
				maxLines = 1,
				softWrap = false,
				modifier = Modifier.fillMaxWidth().then(bounceScroll(animateText))
			)
			// Scrollable rather than wrapping: a second line here would undo the whole point, and
			// a long version name is exactly what would cause one.
			Row(
				Modifier.padding(top = 3.dp).then(bounceScroll(animateText)),
				horizontalArrangement = Arrangement.spacedBy(4.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				VersionChip(version, isNew = true)
				if (installer.isNotEmpty()) InstallerChip(installer)
				MediumText(packageName, Modifier.alpha(0.6f))
			}
		}
	}
}

@Composable
fun TvInstallButton(
	app: AppUpdate,
	onInstall: (String) -> Unit,
	onOpen: (String) -> Unit = {},
	onCancel: (Int) -> Unit = {},
	isSearch: Boolean = false,
	modifier: Modifier = Modifier,
	/** A watched app's card (build 193): nothing is installed, so the button says Install. */
	notInstalled: Boolean = false
) {
	// For search: oldVersionCode > 0 means app is installed
	val isInstalledElsewhere = isSearch && app.oldVersionCode > 0L && !app.isInstalled
	val isUpToDate = isInstalledElsewhere && app.oldVersionCode >= app.versionCode
	val isUpdate = isInstalledElsewhere && app.oldVersionCode < app.versionCode

	// D-pad focus cue per Material TV guidance: the button itself switches to a
	// solid fill. Drawn by the component — it matches the pill shape exactly and
	// never paints outside the button's bounds (unlike a border modifier, which
	// hugged the invisible 48dp touch-target box and stuck out vertically).
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current == "install" else rawFocused
	// Filled with primary at rest on a phone (build 178): the one strong colour on the card, so
	// the eye finds the button that matters first. Not on a TV, where a solid primary fill IS
	// the focus cue of every button inside a card — an Update button filled at rest would look
	// focused on every card at once. There it stays tonal until it holds the D-pad.
	val isTv = LocalContext.current.isAndroidTv()
	val filled = !isTv

	val container = when {
		// Outlined, not red: stopping a download is an ordinary choice, and the progress bar
		// above already says what is going on.
		app.isInstalling -> if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
		// On TV, resting Open uses calm secondaryContainer (matching ProvenanceChip instead of
		// clashing pink/maroon tertiaryContainer) and unified primary fill on D-pad focus.
		// Phone keeps its existing wallpaper-driven tertiaryContainer untouched.
		app.isInstalled -> when {
			focused -> MaterialTheme.colorScheme.primary
			isTv -> MaterialTheme.colorScheme.secondaryContainer
			else -> MaterialTheme.colorScheme.tertiaryContainer
		}
		focused || filled -> MaterialTheme.colorScheme.primary
		else -> MaterialTheme.colorScheme.primaryContainer
	}
	val content = when {
		app.isInstalling -> if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
		app.isInstalled -> when {
			focused -> MaterialTheme.colorScheme.onPrimary
			isTv -> MaterialTheme.colorScheme.onSecondaryContainer
			else -> MaterialTheme.colorScheme.onTertiaryContainer
		}
		focused || filled -> MaterialTheme.colorScheme.onPrimary
		else -> MaterialTheme.colorScheme.onPrimaryContainer
	}

	FilledTonalButton(
		modifier = modifier,
		onClick = {
			when {
				app.isInstalling -> onCancel(app.id)
				app.isInstalled -> onOpen(app.packageName)
				!isUpToDate -> onInstall(app.packageName)
			}
		},
		// Cancel stays pressable whatever the version says. A search result for the version already
		// installed shows a disabled "Installed" — nothing to install — but its Download button
		// still saves the file; while that ran, the button turned into Cancel and stayed disabled,
		// so the download could not be stopped (arhitr0n on 4PDA, 3.9.1; the condition dates
		// from build 76).
		enabled = app.isInstalling || !isUpToDate,
		interactionSource = interaction,
		colors = ButtonDefaults.filledTonalButtonColors(
			containerColor = container,
			contentColor = content
		),
		border = if (app.isInstalling && !focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
	) {
		if (app.isInstalling) {
			// Just "Cancel": the percentage moved to DownloadProgress above the buttons. As the
			// label it made the button a different width on most ticks, and the End-aligned row
			// of buttons jittered for the whole download.
			Icon(Icons.Filled.Close, contentDescription = null, Modifier.size(16.dp))
			Spacer(Modifier.width(4.dp))
			Text(stringResource(R.string.cancel_cd))
		} else if (app.isInstalled) {
			Text(stringResource(R.string.open_cd))
		} else if (isUpToDate) {
			Text(stringResource(R.string.installed_cd))
		} else if (isUpdate || (!isSearch && !notInstalled)) {
			Text(stringResource(R.string.update_cd))
		} else {
			Text(stringResource(R.string.install_cd))
		}
	}
}

/**
 * A card that outlines itself while ANY control inside it holds D-pad focus.
 *
 * Until now only the control itself lit up, and on a couch-distance screen a 40dp pill changing
 * colour inside a half-screen-wide card is genuinely hard to find — reported on 4PDA as "фокус
 * подсвечивается блекло". The complaint is not about the colour being pale; it is about the lit
 * area being tiny relative to the card.
 *
 * This is NOT the focus ring that was rejected in build 107. That one wrapped a *button*, whose
 * invisible 48dp touch target is taller than the visible 40dp pill, so the rectangle stuck out.
 * A Card's layout bounds are exactly the card you see, and the border is given the card's own
 * shape, so the outline traces it precisely. The inner control keeps its solid fill, which gives
 * two levels of feedback at once: which card, and which button within it.
 *
 * `hasFocus` — not `isFocused` — is what lets a parent react to a focused descendant.
 */
@Composable
fun TvFocusCard(
	modifier: Modifier = Modifier,
	content: @Composable ColumnScope.() -> Unit
) {
	var rawFocused by remember { mutableStateOf(false) }
	val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current != null else rawFocused
	val shape = RoundedCornerShape(20.dp)
	val glow = MaterialTheme.colorScheme.inverseSurface
	Card(
		modifier = modifier
			.fillMaxWidth()
			// The build-134 glow, restored. Four variants were tried on an actual TV: a 3dp
			// outline (130) read as excessive, this one, a faint halo of concentric strokes
			// (135) was invisible, and a stronger halo (136) banded into a visible stack of
			// outlines. This is the one that looked right on the screen, so it wins.
			//
			// It IS slightly lopsided — heavier below and toward the screen edge — and that is
			// unavoidable: an elevation shadow models a light source above the display, so it
			// falls away from that light and cannot be centred. Noticed on 4PDA and judged not
			// critical there either. clip = false so the glow falls outside the card, which is
			// the whole point; colored shadows need API 28+, older Android draws plain black.
			.then(
				if (focused) Modifier.shadow(
					elevation = 16.dp,
					shape = shape,
					clip = false,
					ambientColor = glow,
					spotColor = glow
				) else Modifier
			)
			.onFocusChanged { rawFocused = it.hasFocus },
		shape = shape,
		colors = CardDefaults.cardColors(
			containerColor = if (focused) MaterialTheme.colorScheme.surfaceContainerHighest
			else MaterialTheme.colorScheme.surfaceContainerHigh
		),
		content = content
	)
}

@Composable
fun TvInstalledItem(
	app: AppInstalled,
	onIgnore: (String) -> Unit = {},
	onOpenInfo: (String) -> Unit = {},
	onFindUpdates: (AppInstalled) -> Unit = {}
) = TvFocusCard(
	Modifier.alpha(if (app.ignored) 0.5f else 1f)
) {
	// Always compact, whatever the setting says, and the button shares the row rather than
	// claiming one of its own — that row costs about 50 dp, which on this tab is most of the
	// card. Nothing is lost by it: this list has one action and no changelog, and TvCommonItem
	// keeps the package name in its scrolling row, so the name, the package and the version all fit.
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
		// Touch only, for the same reason as the update cards: clickable is focusable on a
		// D-pad but not on a finger, and on a television it would add a stop with no highlight.
		val tappable = !LocalContext.current.isAndroidTv()
		Box(
			Modifier
				.weight(1f)
				.then(if (tappable) Modifier.clickable { onOpenInfo(app.packageName) } else Modifier)
		) {
			TvCommonItem(
				app.packageName, app.name, app.version,
				// Our own record outranks the system's installer field: for anything this app
				// installed, that field says only "APKUpdater".
				installer = app.installedFrom.ifEmpty { installerLabel(app.installer) }
			)
		}
		FindUpdatesButton(app, onFindUpdates)
		IgnoreAppButton(app, onIgnore, Modifier.padding(end = 4.dp))
	}
}

@Composable
fun TvIgnoreVersionButton(
	app: AppUpdate,
	onIgnoreVersion: (Int) -> Unit,
	/** The card is a skipped one: the button brings it back and says so. */
	skipped: Boolean = false,
	/** A watched app's card (build 193): the version is marked as seen instead of skipped. */
	seen: Boolean = false
) {
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current == "skip" else rawFocused
	TextButton(
		onClick = { onIgnoreVersion(app.id) },
		enabled = !app.isInstalling,
		interactionSource = interaction,
		colors = ButtonDefaults.textButtonColors(
			containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
			contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
		)
	) {
		Text(stringResource(when {
			seen -> R.string.seen_cd
			skipped -> R.string.unskip_cd
			else -> R.string.skip_cd
		}))
	}
}

@Composable
fun TvHideButton(
	onHide: () -> Unit
) {
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current == "hide" else rawFocused
	TextButton(
		onClick = onHide,
		interactionSource = interaction,
		colors = ButtonDefaults.textButtonColors(
			containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
			contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
		)
	) {
		Text(stringResource(R.string.hide_cd))
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvDownloadButton(
	app: AppUpdate,
	onDownload: (AppUpdate) -> Unit
) {
	// Read unconditionally — koinInject<Prefs>() is @Composable (see playTextAnimations above).
	val apkMirrorDirect = if (LocalInspectionMode.current) false else koinInject<Prefs>().apkMirrorDirect.get()
	// An APKMirror link is a web page, which is why this button was hidden for it from build 61
	// on. With the opt-in download switched on, a VARIANT page (what the update check gives)
	// becomes a file through ApkMirrorDownload; a release page (what a search result gives) does
	// not, and saving it would save HTML.
	val apkMirrorFile = app.source == ApkMirrorSource && apkMirrorDirect &&
		(app.link as? Link.Url)?.link?.let { ApkMirrorDownload.isVariantPage(it) } == true
	val hasLink = (app.link is Link.Url || app.link is Link.Xapk || app.link is Link.Play || app.link is Link.Splits) &&
		(app.source != ApkMirrorSource || apkMirrorFile)
	if (hasLink) {
		// Single focusable node: the button itself. The old extra combinedClickable
		// wrapper was a second focus stop with a rectangular highlight — the cause
		// of the square ring around this round button on TV.
		val interaction = remember { MutableInteractionSource() }
		val rawFocused by interaction.collectIsFocusedAsState()
		val focused = if (LocalInspectionMode.current) LocalPreviewFocusTarget.current == "download" else rawFocused
		TooltipBox(
			positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
			tooltip = { PlainTooltip { Text(stringResource(R.string.download_cd)) } },
			state = rememberTooltipState()
		) {
			IconButton(
				onClick = { if (!app.isInstalling) onDownload(app) },
				enabled = !app.isInstalling,
				interactionSource = interaction,
				colors = IconButtonDefaults.iconButtonColors(
					containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
					contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
				)
			) {
				Icon(painterResource(R.drawable.ic_save), contentDescription = stringResource(R.string.download_cd))
			}
		}
	}
}

/**
 * Opens and closes a compact card.
 *
 * It lives in the action row rather than beside the app name, where the first attempt put it.
 * Up there it had to compete for width with a name that can be any length and with the source
 * chip, and a long name simply pushed it off the card — reported straight away. Down here the
 * row is right-aligned with nothing at its left end, so the control has a fixed home, the same
 * shape as the download button next to it, and it can say BOTH things: chevron down to open,
 * chevron up to close, which is what the first version could not do at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvExpandButton(expanded: Boolean, onToggle: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = rawFocused || LocalPreviewFocusTarget.current == "expand"
	val label = stringResource(if (expanded) R.string.collapse_card_cd else R.string.expand_card_cd)
	TooltipBox(
		positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
		tooltip = { PlainTooltip { Text(label) } },
		state = rememberTooltipState()
	) {
		IconButton(
			onClick = onToggle,
			interactionSource = interaction,
			colors = IconButtonDefaults.iconButtonColors(
				containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
				contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
			)
		) {
			Icon(
				if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
				contentDescription = label
			)
		}
	}
}

/**
 * An icon, not the labelled button this used to be, and the label lives in its tooltip.
 *
 * A Row measures its UNWEIGHTED children first, each against the whole remaining width, and
 * only then divides what is left among the weighted ones. A text button is unweighted and never
 * wraps, so it took as much as its label wanted — and in Russian that label is "Перестать
 * игнорировать приложение". On a 360 dp phone it claimed about 270 dp of 344, leaving roughly
 * five for the name, the version and the package: an ignored app rendered as an icon and a
 * card-wide button with nothing else on it. English hid this; the forum is Russian.
 *
 * The old layout gave the button a row of its own, where its width cost nothing. The compact
 * row cannot, so the control has to be one that is the same size in every language.
 */
/**
 * Sends one app to the Search tab, already typed in.
 *
 * "Why does this one never update?" is the question the forum asks most, and answering it meant
 * running a nine-source check and reading the whole list. A package name — dotted, no spaces —
 * takes a different path through search entirely: it bypasses ranking and asks each source for
 * that exact package, which is precisely the diagnostic wanted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FindUpdatesButton(app: AppInstalled, onFindUpdates: (AppInstalled) -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val label = stringResource(R.string.find_updates_cd)
	TooltipBox(
		positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
		tooltip = { PlainTooltip { Text(label) } },
		state = rememberTooltipState()
	) {
		IconButton(
			onClick = { onFindUpdates(app) },
			interactionSource = interaction,
			colors = IconButtonDefaults.iconButtonColors(
				containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
				contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
			)
		) {
			Icon(Icons.Outlined.Search, contentDescription = label)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IgnoreAppButton(
	app: AppInstalled,
	onIgnore: (String) -> Unit,
	modifier: Modifier = Modifier
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val label = stringResource(if (app.ignored) R.string.unignore_cd else R.string.ignore_cd)
	TooltipBox(
		positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
		tooltip = { PlainTooltip { Text(label) } },
		state = rememberTooltipState()
	) {
		IconButton(
			onClick = { onIgnore(app.packageName) },
			interactionSource = interaction,
			modifier = modifier,
			colors = IconButtonDefaults.iconButtonColors(
				containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
				contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
			)
		) {
			Icon(
				if (app.ignored) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
				contentDescription = label
			)
		}
	}
}

@Composable
fun TvUpdateItem(
	app: AppUpdate,
	modifier: Modifier = Modifier,
	onInstall: (String) -> Unit = {},
	onIgnoreVersion: (Int) -> Unit,
	onOpen: (String) -> Unit = {},
	onHide: (Int) -> Unit = {},
	onSourceClick: (() -> Unit)? = null,
	onDownload: (AppUpdate) -> Unit = {},
	onCancel: (Int) -> Unit = {},
	onUnwatch: (() -> Unit)? = null,
	onOpenAppInfo: (() -> Unit)? = null,
	onUninstall: (() -> Unit)? = null,
	// Set on the FIRST card only, so the screen can put D-pad focus there instead of leaving
	// it on the bottom navigation bar — see UpdatesScreenSuccess.
	firstItemFocus: FocusRequester? = null,
	// A skipped version, shown because the user asked to see them (⋮ → "Show skipped"). Dimmed
	// like an ignored app on the Apps tab, and with one button, Unskip: downloading or installing
	// a version you said to skip is one tap away once it is back among the others.
	skipped: Boolean = false
) = TvFocusCard(modifier) {
	// A watched app's card (build 193) says Seen where an update says Skip, and Install where it
	// says Update: the app is not on the device.
	val watched = app.watched
	// The content is dimmed, not the card: alpha on the card's modifier is an offscreen layer
	// the card's size, which would cut off the glow that shows a focused card on a TV.
	Column(if (skipped) Modifier.alpha(0.6f) else Modifier) {
		// Route D-pad RIGHT from the source chip to this card's action buttons instead of
		// letting geometric/grid focus search leak to the next column or the bottom nav bar.
		val actionFocus = remember { FocusRequester() }
		val trailingFocus = remember { FocusRequester() }
		val headerTrailing: (@Composable RowScope.() -> Unit)? = when {
			onUnwatch != null -> {
				{
					TvUnwatchButton(
						onClick = onUnwatch,
						enabled = !app.isInstalling,
						modifier = Modifier.align(Alignment.Top).focusRequester(trailingFocus)
					)
				}
			}
			onOpenAppInfo != null || onUninstall != null -> {
				{
					TvCardMoreButton(
						packageName = app.packageName,
						onOpenAppInfo = onOpenAppInfo,
						onUninstall = onUninstall,
						enabled = !app.isInstalling,
						modifier = Modifier.align(Alignment.Top),
						focusRequester = trailingFocus
					)
				}
			}
			else -> null
		}
		// A compact card opens on a tap anywhere that is not a button, and shows exactly what
		// the full layout shows — which is the point: compact hides the changelog, and the
		// changelog is often the reason to update at all.
		//
		// rememberSaveable, keyed by nothing of ours: the lazy grid stores each item's saveable
		// state under the item key it was given, so a card left open is still open after
		// scrolling away and back. The tap is on the header only, so the buttons underneath keep
		// their own clicks and their own D-pad focus; in the full layout there is nothing to
		// reveal, so no click is attached at all and that path is untouched.
		var expanded by rememberSaveable { mutableStateOf(false) }
		val compact = if (LocalInspectionMode.current) LocalPreviewCompactCards.current else koinInject<Prefs>().compactCards.get()
		val showFull = !compact || expanded
		// fillMaxWidth so the whole width of the header takes the tap, whatever the name's
		// length — "this card collapses, that one doesn't" was exactly that difference once.
		// Touch only. Modifier.clickable delegates a FocusableInNonTouchMode node, which is
		// focusable on a D-pad and not on a finger — so on a television every compact card
		// would gain a focus stop over its header with no highlight of its own, while the
		// chevron in the action row is already the proper, styled control there.
		val tapToExpand = compact && !LocalContext.current.isAndroidTv()
		Box(Modifier.fillMaxWidth().then(if (tapToExpand) Modifier.clickable { expanded = !expanded } else Modifier)) {
			UpdateCardHeader(
				app.packageName, app.name, app.version, app.oldVersion,
				uri = app.iconUri.takeIf { it != Uri.EMPTY },
				source = app.source,
				onSourceClick = onSourceClick,
				fileSize = app.link.fileSize,
				updateDate = app.updateDate,
				releaseType = app.releaseType,
				installedFrom = app.installedFrom,
				chipRightFocus = if (headerTrailing != null && !app.isInstalling) trailingFocus else actionFocus,
				trailing = headerTrailing
			)
		}
		if (showFull) CardDetails(app.whatsNew, app.packageName, app.versionCode, app.oldVersionCode, app.arch)
		// Takes up whatever height the card was given beyond its content — which happens only
		// when a neighbour in the same row is taller (TvEqualRows) — so the action row sits at
		// the bottom and lines up with the neighbour's. Zero in portrait, where a row is one card.
		Spacer(Modifier.weight(1f))
		if (app.isInstalling) DownloadProgress(app.progress, app.total, Modifier.padding(top = 10.dp))
		Row(
			modifier = Modifier.fillMaxWidth().focusRequester(actionFocus).focusGroup().padding(horizontal = 8.dp, vertical = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
		) {
			// Pinned to the far left by the spacer, away from the three that act on the app.
			// It does something different from them — it changes what you are looking at, not
			// what happens to the app — and the gap says so.
			if (compact) {
				TvExpandButton(expanded) { expanded = !expanded }
				Spacer(Modifier.weight(1f))
			}
			if (skipped) {
				TvIgnoreVersionButton(app, onIgnoreVersion, skipped = true)
			} else {
				if (!app.isInstalled) {
					TvIgnoreVersionButton(app, onIgnoreVersion, seen = watched)
				} else {
					TvHideButton { onHide(app.id) }
				}
				TvDownloadButton(app, onDownload)
				TvInstallButton(
					app, onInstall, onOpen, onCancel,
					modifier = if (firstItemFocus != null) Modifier.focusRequester(firstItemFocus) else Modifier,
					notInstalled = watched
				)
			}
		}
	}
}

@Composable
fun TvSearchItem(
	app: AppUpdate,
	modifier: Modifier = Modifier,
	onInstall: (String) -> Unit = {},
	onOpen: (String) -> Unit = {},
	onSourceClick: (() -> Unit)? = null,
	onDownload: (AppUpdate) -> Unit = {},
	onCancel: (Int) -> Unit = {},
	/** Whether the app is watched (build 193); null hides the button, as for an installed app. */
	watched: Boolean? = null,
	onWatch: () -> Unit = {}
) = TvFocusCard(modifier) {
	Column {
		// Route D-pad RIGHT from the source chip to this card's action buttons instead of
		// letting geometric/grid focus search leak to the next column or the bottom nav bar.
		val actionFocus = remember { FocusRequester() }
		// Tap to open, exactly as on the Updates card — see TvUpdateItem for why.
		var expanded by rememberSaveable { mutableStateOf(false) }
		val compact = if (LocalInspectionMode.current) LocalPreviewCompactCards.current else koinInject<Prefs>().compactCards.get()
		val showFull = !compact || expanded
		val tapToExpand = compact && !LocalContext.current.isAndroidTv()
		Box(Modifier.fillMaxWidth().then(if (tapToExpand) Modifier.clickable { expanded = !expanded } else Modifier)) {
			// The new version alone: a search result is not an update of anything in particular,
			// and the button below already says Install, Update or Installed.
			UpdateCardHeader(
				app.packageName, app.name, app.version, oldVersion = null,
				uri = app.iconUri,
				source = app.source,
				onSourceClick = onSourceClick,
				fileSize = app.link.fileSize,
				updateDate = app.updateDate,
				releaseType = app.releaseType,
				installedFrom = app.installedFrom,
				chipRightFocus = actionFocus
			)
		}
		if (showFull) CardDetails(app.whatsNew, app.packageName, app.versionCode, oldVersionCode = null, arch = app.arch)
		// Takes up whatever height the card was given beyond its content — which happens only
		// when a neighbour in the same row is taller (TvEqualRows) — so the action row sits at
		// the bottom and lines up with the neighbour's. Zero in portrait, where a row is one card.
		Spacer(Modifier.weight(1f))
		if (app.isInstalling) DownloadProgress(app.progress, app.total, Modifier.padding(top = 10.dp))
		Row(
			modifier = Modifier.fillMaxWidth().focusRequester(actionFocus).focusGroup().padding(horizontal = 8.dp, vertical = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
		) {
			// Pinned to the far left by the spacer, away from the two that act on the app.
			if (compact) {
				TvExpandButton(expanded) { expanded = !expanded }
				Spacer(Modifier.weight(1f))
			}
			if (watched != null) TvWatchButton(watched, onWatch)
			TvDownloadButton(app, onDownload)
			TvInstallButton(app, onInstall, onOpen, onCancel, isSearch = true)
		}
	}
}

/**
 * Follow or stop following an app that is not installed (build 193), on a search result. An icon,
 * like the other round buttons in the row, with its label in the tooltip: a word would not fit
 * beside Download and Install on a phone in Russian.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvWatchButton(watched: Boolean, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = rawFocused || LocalPreviewFocusTarget.current == "watch"
	val label = stringResource(if (watched) R.string.unwatch_cd else R.string.watch_cd)
	TooltipBox(
		positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
		tooltip = { PlainTooltip { Text(label) } },
		state = rememberTooltipState()
	) {
		IconButton(
			onClick = onClick,
			interactionSource = interaction,
			colors = IconButtonDefaults.iconButtonColors(
				containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
				contentColor = when {
					focused -> MaterialTheme.colorScheme.onPrimary
					// Lit while watched, so a glance down the results shows which are followed.
					watched -> MaterialTheme.colorScheme.primary
					else -> MaterialTheme.colorScheme.onSurfaceVariant
				}
			)
		) {
			Icon(
				if (watched) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationAdd,
				contentDescription = label
			)
		}
	}
}

/**
 * Stops following a watched app (build 193 / 198): shared by [TvWatchedItem] in the "Nothing new"
 * section and the top-right header corner of active watched update cards in [TvUpdateItem].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvUnwatchButton(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true
) {
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = rawFocused || LocalPreviewFocusTarget.current == "unwatch"
	val label = stringResource(R.string.unwatch_cd)
	TooltipBox(
		positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
		tooltip = { PlainTooltip { Text(label) } },
		state = rememberTooltipState()
	) {
		IconButton(
			onClick = onClick,
			enabled = enabled,
			modifier = modifier,
			interactionSource = interaction,
			colors = IconButtonDefaults.iconButtonColors(
				containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
				contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
			)
		) {
			Icon(Icons.Outlined.NotificationsOff, contentDescription = label)
		}
	}
}

/**
 * Overflow menu (⋮) in the top-right corner of an installed app's update card (build 204):
 * opens Android's App info screen or Android's native uninstall confirmation dialog without
 * crowding the bottom action row. Queries PackageManager only when tapped so scrolling stays free.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvCardMoreButton(
	packageName: String,
	onOpenAppInfo: (() -> Unit)?,
	onUninstall: (() -> Unit)?,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	focusRequester: FocusRequester? = null
) {
	val context = LocalContext.current
	val inPreview = LocalInspectionMode.current
	var open by remember { mutableStateOf(false) }
	var canUninstall by remember(packageName) { mutableStateOf(true) }
	val interaction = remember { MutableInteractionSource() }
	val rawFocused by interaction.collectIsFocusedAsState()
	val focused = rawFocused || LocalPreviewFocusTarget.current == "more"
	val label = stringResource(R.string.more_options_cd)
	Box(modifier) {
		TooltipBox(
			positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
			tooltip = { PlainTooltip { Text(label) } },
			state = rememberTooltipState()
		) {
			IconButton(
				onClick = {
					val flags = if (inPreview) 0 else context.packageApplicationFlags(packageName)
					if (flags != null) {
						canUninstall = inPreview || isPackageUninstallable(packageName, context.packageName, flags)
						open = true
					}
				},
				enabled = enabled,
				modifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
				interactionSource = interaction,
				colors = IconButtonDefaults.iconButtonColors(
					containerColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
					contentColor = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
				)
			) {
				Icon(Icons.Filled.MoreVert, contentDescription = label)
			}
		}
		DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
			if (onOpenAppInfo != null) {
				DropdownMenuItem(
					text = { Text(stringResource(R.string.app_info_cd)) },
					leadingIcon = {
						Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp))
					},
					onClick = {
						open = false
						onOpenAppInfo()
					}
				)
			}
			if (onUninstall != null && canUninstall) {
				DropdownMenuItem(
					text = {
						Text(
							stringResource(R.string.uninstall_cd),
							color = MaterialTheme.colorScheme.error
						)
					},
					leadingIcon = {
						Icon(
							Icons.Outlined.Delete,
							contentDescription = null,
							modifier = Modifier.size(20.dp),
							tint = MaterialTheme.colorScheme.error
						)
					},
					onClick = {
						open = false
						onUninstall()
					}
				)
			}
		}
	}
}

/**
 * A watched app with nothing new since it was last seen (build 193). The Watched side lists these
 * after the cards with news, so it also shows what is followed — and is where following stops.
 */
@Composable
fun TvWatchedItem(
	app: WatchedApp,
	modifier: Modifier = Modifier,
	onUnwatch: (String) -> Unit
) = TvFocusCard(modifier) {
	// Dimmed, the content and not the card (see TvUpdateItem): nothing here waits for the user.
	Row(
		Modifier.fillMaxWidth().alpha(0.7f).padding(horizontal = 12.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		if (app.iconUri == Uri.EMPTY) {
			LoadingImageApp(app.packageName, Modifier.size(52.dp), padding = 2.dp)
		} else {
			LoadingImage(app.iconUri, Modifier.size(52.dp), padding = 2.dp)
		}
		Column(Modifier.padding(start = 12.dp).weight(1f)) {
			Text(
				app.name.ifEmpty { app.packageName },
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.Bold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis
			)
			val date = remember(app.seenAt) {
				if (app.seenAt > 0L) java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT)
					.format(java.util.Date(app.seenAt)) else ""
			}
			Text(
				if (app.seenVersion.isEmpty()) app.packageName
				else stringResource(R.string.watched_seen, app.seenVersion, date),
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.padding(top = 2.dp)
			)
		}
		TvUnwatchButton(onClick = { onUnwatch(app.packageName) })
	}
}

/**
 * A changelog as styled text: Markdown or HTML, cut at 1 500 characters, trailing blank lines
 * dropped. Empty when there is none. Drawn by CardDetails.
 */
@Composable
internal fun rememberChangelog(whatsNew: String): AnnotatedString = remember(whatsNew) {
	if (whatsNew.isBlank()) return@remember AnnotatedString("")
	val text = runCatching {
		val truncated = if (whatsNew.length > 1500) whatsNew.take(1500) + "…" else whatsNew
		val html = markdownToHtml(truncated.trim())
		HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toAnnotatedString()
	}.getOrElse { AnnotatedString(whatsNew.take(1500)) }
	// fromHtml ends a paragraph with a newline, which would hold an empty last line open.
	text.subSequence(0, text.text.trimEnd().length)
}

/** Simple Markdown to HTML converter for changelogs. */
private fun markdownToHtml(md: String): String {
	// If it already looks like HTML, return as-is
	if (md.trimStart().startsWith("<")) return md

	val sb = StringBuilder()
	var inList = false

	for (line in md.lines()) {
		val trimmed = line.trim()
		when {
			trimmed.isEmpty() -> {
				if (inList) { sb.append("</ul>"); inList = false }
				sb.append("<br>")
			}
			trimmed.startsWith("### ") -> {
				if (inList) { sb.append("</ul>"); inList = false }
				sb.append("<b>").append(inlineMd(trimmed.removePrefix("### "))).append("</b><br>")
			}
			trimmed.startsWith("## ") -> {
				if (inList) { sb.append("</ul>"); inList = false }
				sb.append("<b>").append(inlineMd(trimmed.removePrefix("## "))).append("</b><br>")
			}
			trimmed.startsWith("# ") -> {
				if (inList) { sb.append("</ul>"); inList = false }
				sb.append("<b>").append(inlineMd(trimmed.removePrefix("# "))).append("</b><br>")
			}
			trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
				if (!inList) { sb.append("<ul>"); inList = true }
				sb.append("<li>").append(inlineMd(trimmed.drop(2))).append("</li>")
			}
			else -> {
				if (inList) { sb.append("</ul>"); inList = false }
				sb.append(inlineMd(trimmed)).append("<br>")
			}
		}
	}
	if (inList) sb.append("</ul>")
	return sb.toString()
}

/** Convert inline markdown: **bold**, *italic*, `code` */
private fun inlineMd(text: String): String = text
	.replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
	.replace(Regex("\\*(.+?)\\*"), "<i>$1</i>")
	.replace(Regex("`(.+?)`"), "<tt>$1</tt>")

/**
 * An icon button that fills solid on D-pad focus.
 *
 * Material's own focus indication on an IconButton is a faint state layer — reported from 4PDA
 * as "с расстояния 1-2 метра сливается с общим фоном", and worse still on a light background.
 * Google's TV focus guide offers four indications — scale, outline, glow, colour — and colour is
 * the one that suits a 40dp icon: scale on a button was rejected in build 107 for drawing beyond
 * its bounds, and an outline hugs the invisible 48dp touch target rather than the visible shape.
 *
 * Since build 157 it wears [TvFocus] like every other focusable outside the cards. The frame is
 * drawn by OutlinedIconButton's own border, which follows the visible 40dp circle — not the
 * 48dp touch target that made a hand-drawn ring look lopsided in 107.
 */
@Composable
fun TvIconButton(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	content: @Composable () -> Unit
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	OutlinedIconButton(
		onClick = onClick,
		modifier = modifier,
		interactionSource = interaction,
		colors = IconButtonDefaults.outlinedIconButtonColors(
			containerColor = if (focused) TvFocus.fill else Color.Transparent,
			contentColor = LocalContentColor.current
		),
		border = if (focused) TvFocus.stroke else null,
		content = content
	)
}

/**
 * How D-pad focus looks everywhere outside the update cards: a slightly lighter fill with a thin
 * frame in the text colour, the text itself left alone.
 *
 * Builds 112–156 inverted the whole control instead — a solid inverseSurface block with dark text
 * on a dark theme. It was chosen because Material's own indication, a faint state layer, could
 * not be found from the sofa, and it did solve that; but on a settings screen a full-width white
 * row was the loudest thing on the TV. Dmitry picked this from four mockups, 2026-09-24. The
 * frame carries the visibility the white block had, and a frame in onSurface still inverts with
 * the theme: light on dark, dark on light.
 *
 * The update cards keep their own language — the glow, and primary fills on the buttons inside
 * them — and so does the bottom bar's pill, which NavigationBarItem draws itself and gives no
 * border to.
 */
object TvFocus {
	val FrameWidth = 2.dp
	val fill: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest
	val frame: Color @Composable get() = MaterialTheme.colorScheme.onSurface
	val stroke: BorderStroke @Composable get() = BorderStroke(FrameWidth, frame)
}

/** [TvFocus] on a hand-built control: fill and frame while focused, nothing otherwise. */
@Composable
fun Modifier.tvFocusFrame(focused: Boolean, shape: Shape): Modifier =
	if (focused) background(TvFocus.fill, shape).border(TvFocus.stroke, shape) else this

/**
 * Puts D-pad focus on a screen's first item when that screen appears. TV only.
 *
 * Without it nothing on a freshly opened tab claims focus, so it stays on the bottom navigation:
 * DOWN then does nothing — the bar is already the bottom — and UP runs a geometric search that
 * lands on the LAST visible row and drags the list with it. Reported from a TV for Settings,
 * after the same thing was fixed for Updates in build 130.
 *
 * Always waits a frame first: a lazy list subcomposes its items during layout, which happens
 * after this effect starts, so an immediate request would either throw or bind to a stale node
 * from the previous frame and then lose focus when that node is recycled.
 */
@Composable
fun RequestInitialTvFocus(focusRequester: FocusRequester, enabled: Boolean = true) {
	val isTv = LocalContext.current.isAndroidTv()
	LaunchedEffect(isTv, enabled) {
		if (!isTv || !enabled) return@LaunchedEffect
		repeat(3) {
			delay(150)
			if (runCatching { focusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
		}
	}
}

