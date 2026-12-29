package com.apkupdater.ui.screen

import android.os.Build
import com.apkupdater.ui.component.TvFocus
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import com.apkupdater.data.github.formatRepoSubtitle
import com.apkupdater.ui.theme.AccentPresets
import com.apkupdater.ui.theme.parseHexColor
import com.apkupdater.ui.theme.resolveAccentColor
import com.apkupdater.util.isHybrid64BitDevice
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterHorizontally
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apkupdater.BuildConfig
import com.apkupdater.R
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.apkupdater.ui.component.TvTextField
import androidx.compose.ui.window.PopupProperties
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.annotation.StringRes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import com.apkupdater.ui.component.tvFocusFrame
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import com.apkupdater.data.github.GitProvider
import com.apkupdater.data.ui.GitHubSource
import android.widget.Toast
import com.apkupdater.data.ui.SettingsUiState
import com.apkupdater.ui.component.ButtonSetting
import com.apkupdater.ui.component.DropDownSetting
import com.apkupdater.ui.component.LargeTitle
import com.apkupdater.ui.component.LoadingImageApp
import com.apkupdater.ui.component.SectionHeader
import com.apkupdater.ui.component.SettingsCategory
import com.apkupdater.ui.component.SettingsContentRow
import com.apkupdater.ui.component.SettingsGroup
import com.apkupdater.ui.component.SettingsRow
import androidx.compose.foundation.layout.PaddingValues
import com.apkupdater.ui.component.RequestInitialTvFocus
import com.apkupdater.ui.component.MediumText
import com.apkupdater.ui.component.MediumTitle
import com.apkupdater.ui.component.SegmentedButtonSetting
import com.apkupdater.ui.component.SliderSetting
import com.apkupdater.ui.component.SourceIcon
import com.apkupdater.ui.component.SwitchSetting
import com.apkupdater.ui.component.TvIconButton
import com.apkupdater.ui.theme.statusBarColor
import com.apkupdater.util.isAndroidTv
import com.apkupdater.viewmodel.SettingsViewModel
import org.koin.androidx.compose.koinViewModel
import java.util.Calendar


@Composable
fun SettingsScreen(viewModel: SettingsViewModel = koinViewModel()) = Column {
	val state = viewModel.state.collectAsStateWithLifecycle().value
	// In a sub-screen (About / Custom repos), the system back gesture should
	// return to the main settings list, not pop the whole tab.
	BackHandler(enabled = state != SettingsUiState.Settings) {
		viewModel.setSettings()
	}
	when (state) {
		SettingsUiState.Settings -> {
			SettingsTopBar(viewModel)
			Settings(viewModel)
		}
		SettingsUiState.Sources -> {
			SubSettingsTopBar(stringResource(R.string.settings_sources), viewModel)
			SourcesSettings(viewModel)
		}
		SettingsUiState.Updates -> {
			SubSettingsTopBar(stringResource(R.string.settings_updates), viewModel)
			UpdatesSettings(viewModel)
		}
		SettingsUiState.Install -> {
			SubSettingsTopBar(stringResource(R.string.settings_install), viewModel)
			InstallSettings(viewModel)
		}
		SettingsUiState.Appearance -> {
			SubSettingsTopBar(stringResource(R.string.settings_ui), viewModel)
			AppearanceSettings(viewModel)
		}
		SettingsUiState.Tools -> {
			SubSettingsTopBar(stringResource(R.string.settings_utils), viewModel)
			ToolsSettings(viewModel)
		}
		SettingsUiState.CustomRepos -> {
			CustomReposTopBar(viewModel)
			CustomRepos(viewModel)
		}
		else -> {
			AboutTopBar(viewModel)
			About()
		}
	}
}

@Composable
fun About() = LazyColumn(Modifier.fillMaxSize()) {
	item {
		Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
			LoadingImageApp(BuildConfig.APPLICATION_ID)
			LargeTitle(stringResource(R.string.app_name), Modifier.align(CenterHorizontally))
			MediumText("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Modifier.align(CenterHorizontally))
			MediumText("Based on APKUpdater by rumboalla", Modifier.align(CenterHorizontally))
			MediumText("Forked by Dmitry_N", Modifier.align(CenterHorizontally))
		}
	}
	item {
		// The one thing on this page that takes the D-pad, so it takes it at once.
		val handler = LocalUriHandler.current
		val linkFocus = remember { FocusRequester() }
		RequestInitialTvFocus(linkFocus)
		SettingsGroup {
			row("github") {
				SettingsCategory(
					"GitHub - APKUpdater",
					stringResource(R.string.about_github),
					R.drawable.ic_github,
					modifier = Modifier.focusRequester(linkFocus),
					trailingArrow = false
				) { handler.openUri("https://github.com/DmitryN71/apkupdater") }
			}
		}
	}
}

/**
 * The Settings front page (build 179, redesign stage 3, variant A): the categories in four
 * groups — what is checked, how it is installed, how the app looks and what it keeps, and About.
 */
@Composable
fun Settings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
	item {
		// Otherwise opening this tab leaves focus on the bottom bar: DOWN does nothing and UP
		// jumps to the LAST row. Same fix Updates got in 130.
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		SettingsGroup {
			row("sources") {
				SettingsCategory(
					stringResource(R.string.settings_sources),
					stringResource(
						R.string.settings_sources_summary,
						viewModel.getEnabledSourceCount(),
						viewModel.getSourceCount()
					),
					R.drawable.ic_appstore,
					modifier = Modifier.focusRequester(firstRowFocus)
				) { viewModel.setSources() }
			}
			row("repos") {
				SettingsCategory(
					stringResource(R.string.settings_custom_repos),
					stringResource(R.string.settings_repos_summary, viewModel.getCustomGitRepos().size),
					R.drawable.ic_github
				) { viewModel.setCustomRepos() }
			}
		}
		SettingsGroup {
			row("updates") {
				SettingsCategory(
					stringResource(R.string.settings_updates),
					if (viewModel.getEnableAlarm()) stringResource(
						when (viewModel.getAlarmFrequency()) {
							1 -> R.string.settings_alarm_3day
							2 -> R.string.settings_alarm_weekly
							else -> R.string.settings_alarm_daily
						}
					) else stringResource(R.string.settings_alarm_off),
					R.drawable.ic_alarm
				) { viewModel.setUpdates() }
			}
			row("install") {
				SettingsCategory(
					stringResource(R.string.settings_install),
					// The first thing we ask a reporter whenever an install misbehaves — the three
					// install paths fail in completely different ways. So it is on the front page.
					stringResource(
						when {
							viewModel.getRootInstall() -> R.string.root_install
							viewModel.getShizukuInstall() -> R.string.shizuku_install
							else -> R.string.install_standard
						}
					),
					R.drawable.ic_install
				) { viewModel.setInstall() }
			}
		}
		SettingsGroup {
			row("appearance") {
				SettingsCategory(
					stringResource(R.string.settings_ui),
					stringResource(
						when (viewModel.getTheme()) {
							1 -> R.string.theme_dark
							2 -> R.string.theme_light
							else -> R.string.theme_system
						}
					),
					R.drawable.ic_theme
				) { viewModel.setAppearance() }
			}
			row("tools") {
				SettingsCategory(
					stringResource(R.string.settings_utils),
					stringResource(R.string.settings_utils_summary),
					R.drawable.ic_export
				) { viewModel.setTools() }
			}
		}
		SettingsGroup {
			row("about") {
				// The version on the row itself: "which build are you on?" is the first question
				// on the forum, and now it is answered without opening anything.
				SettingsCategory(
					stringResource(R.string.about),
					"${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
					R.drawable.ic_info
				) { viewModel.setAbout() }
			}
		}
	}
}

@Composable
fun SourcesSettings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
	item {
		// Every sub-screen puts the D-pad on its first row as it opens. Until build 179 only the
		// front page did, so on a TV focus stayed on the bottom bar and DOWN did nothing.
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		// Held here so the download switch below can follow it: with the source off there is
		// nothing for it to act on, and going through its warning would change nothing visible.
		var useApkMirror by remember { mutableStateOf(viewModel.getUseApkMirror()) }
		var usePlay by remember { mutableStateOf(viewModel.getUsePlay()) }
		var useRuStore by remember { mutableStateOf(viewModel.getUseRuStore()) }
		SectionHeader(stringResource(R.string.settings_code_hosting))
		SettingsGroup {
			row("github") {
				SwitchSetting(
					{ viewModel.getUseGitHub() },
					{ viewModel.setUseGitHub(it) },
					stringResource(R.string.source_github),
					R.drawable.ic_github,
					modifier = Modifier.focusRequester(firstRowFocus)
				)
			}
			row("github_token") {
				SettingsContentRow {
					var githubToken by remember { mutableStateOf(viewModel.getGitHubToken()) }
					TvTextField(
						value = githubToken,
						onValueChange = { githubToken = it; viewModel.setGitHubToken(it) },
						label = { Text(stringResource(R.string.github_token)) },
						placeholder = { Text(stringResource(R.string.github_token_hint)) },
						supportingText = { Text(stringResource(R.string.github_token_help)) },
						leadingIcon = Icons.Outlined.Key,
						modifier = Modifier.fillMaxWidth()
					)
				}
			}
			row("gitlab") {
				SwitchSetting(
					{ viewModel.getUseGitLab() },
					{ viewModel.setUseGitLab(it) },
					stringResource(R.string.source_gitlab),
					R.drawable.ic_gitlab
				)
			}
		}
		SectionHeader(stringResource(R.string.settings_stores))
		SettingsGroup {
			row("apkmirror") {
				SwitchSetting(
					checked = useApkMirror,
					onCheckedChange = {
						viewModel.setUseApkMirror(it)
						useApkMirror = viewModel.getUseApkMirror()
					},
					text = stringResource(R.string.source_apkmirror),
					icon = R.drawable.ic_apkmirror
				)
			}
			if (useApkMirror) row("apkmirror_direct") { ApkMirrorDirectSetting(viewModel) }
			row("fdroid") {
				SwitchSetting(
					{ viewModel.getUseFdroid() },
					{ viewModel.setUseFdroid(it) },
					stringResource(R.string.source_fdroid),
					R.drawable.ic_fdroid
				)
			}
			row("izzy") {
				SwitchSetting(
					{ viewModel.getUseIzzy() },
					{ viewModel.setUseIzzy(it) },
					stringResource(R.string.source_izzy),
					R.drawable.ic_izzy
				)
			}
			row("aptoide") {
				SwitchSetting(
					{ viewModel.getUseAptoide() },
					{ viewModel.setUseAptoide(it) },
					stringResource(R.string.source_aptoide),
					R.drawable.ic_aptoide
				)
			}
			// Right under Aptoide, which it belongs to: it limits Aptoide to its vetted stores.
			row("safe_stores") {
				SwitchSetting(
					{ viewModel.getUseSafeStores() },
					{ viewModel.setUseSafeStores(it) },
					stringResource(R.string.use_safe_stores),
					R.drawable.ic_safe
				)
			}
			row("apkpure") {
				SwitchSetting(
					{ viewModel.getUseApkPure() },
					{ viewModel.setUseApkPure(it) },
					stringResource(R.string.source_apkpure),
					R.drawable.ic_apkpure
				)
			}
			row("play") {
				SwitchSetting(
					checked = usePlay,
					onCheckedChange = {
						viewModel.setUsePlay(it)
						usePlay = viewModel.getUsePlay()
					},
					text = stringResource(R.string.source_play),
					icon = R.drawable.ic_play
				)
			}
			if (usePlay) row("play_direct") { PlayDirectCheckInSetting(viewModel) }
			row("rustore") {
				SwitchSetting(
					checked = useRuStore,
					onCheckedChange = {
						viewModel.setUseRuStore(it)
						useRuStore = viewModel.getUseRuStore()
					},
					text = stringResource(R.string.source_rustore),
					icon = R.drawable.ic_rustore
				)
			}
			// Under RuStore and only while it is on, like APKMirror's own row (build 186).
			if (useRuStore) row("rustore_devices") {
				SwitchSetting(
					{ viewModel.getRuStoreDevicePool() },
					{ viewModel.setRuStoreDevicePool(it) },
					stringResource(R.string.rustore_device_pool),
					R.drawable.ic_rustore
				)
			}
			row("appgallery") {
				SwitchSetting(
					{ viewModel.getUseAppGallery() },
					{ viewModel.setUseAppGallery(it) },
					stringResource(R.string.source_appgallery),
					R.drawable.ic_appgallery
				)
			}
		}
	}
}

@Composable
fun UpdatesSettings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
	item {
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
		var alarmEnabled by remember { mutableStateOf(viewModel.getEnableAlarm()) }
		val isTv = LocalContext.current.isAndroidTv()
		SectionHeader(stringResource(R.string.settings_alarm))
		SettingsGroup {
			// First, because it is the check most people will meet first: the one when the app opens.
			row("on_launch") {
				SwitchSetting(
					{ viewModel.getCheckOnLaunch() },
					{ viewModel.setCheckOnLaunch(it) },
					stringResource(R.string.check_on_launch),
					R.drawable.ic_refresh,
					modifier = Modifier.focusRequester(firstRowFocus)
				)
			}
			row("alarm") {
				SwitchSetting(
					getValue = { alarmEnabled },
					setValue = { viewModel.setEnableAlarm(it, launcher); alarmEnabled = it },
					text = stringResource(R.string.settings_alarm),
					icon = R.drawable.ic_alarm
				)
			}
			if (alarmEnabled) {
				row("hour") {
					if (isTv) {
						DropDownSetting(
							text = stringResource(R.string.settings_hour),
							options = (0..23).map { it.toString() },
							getValue = { viewModel.getAlarmHour() },
							setValue = { viewModel.setAlarmHour(it) },
							icon = R.drawable.ic_hour
						)
					} else {
						SliderSetting(
							getValue = { viewModel.getAlarmHour().toFloat() },
							setValue = { viewModel.setAlarmHour(it.toInt()) },
							text = stringResource(R.string.settings_hour),
							valueRange = 0f..23f,
							// 24 hours = 22 stops between the two ends. 23 made 25 stops, with 0 twice.
							steps = 22,
							R.drawable.ic_hour
						)
					}
				}
				row("frequency") {
					DropDownSetting(
						text = stringResource(R.string.frequency),
						options = listOf(
							stringResource(R.string.settings_alarm_daily),
							stringResource(R.string.settings_alarm_3day),
							stringResource(R.string.settings_alarm_weekly)
						),
						getValue = { viewModel.getAlarmFrequency() },
						setValue = { viewModel.setAlarmFrequency(it) },
						icon = R.drawable.ic_frequency
					)
				}
			}
		}
		SectionHeader(stringResource(R.string.settings_versions))
		SettingsGroup {
			row("alpha") {
				SwitchSetting(
					{ viewModel.getIgnoreAlpha() },
					{ viewModel.setIgnoreAlpha(it) },
					stringResource(R.string.ignore_alpha),
					R.drawable.ic_alpha
				)
			}
			row("beta") {
				SwitchSetting(
					{ viewModel.getIgnoreBeta() },
					{ viewModel.setIgnoreBeta(it) },
					stringResource(R.string.ignore_beta),
					R.drawable.ic_beta
				)
			}
			row("prerelease") {
				SwitchSetting(
					{ viewModel.getIgnorePreRelease() },
					{ viewModel.setIgnorePreRelease(it) },
					stringResource(R.string.ignore_preRelease),
					R.drawable.ic_pre_release
				)
			}
			if (isHybrid64BitDevice()) {
				row("only64bit") {
					SwitchSetting(
						getValue = { viewModel.getOnly64Bit() },
						setValue = { viewModel.setOnly64Bit(it) },
						text = stringResource(R.string.only_64_bit),
						icon = R.drawable.ic_system,
						subtitle = stringResource(R.string.only_64_bit_summary)
					)
				}
			}
		}
	}
}

@Composable
fun InstallSettings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
	item {
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		SettingsGroup {
			row("root") {
				SwitchSetting(
					{ viewModel.getRootInstall() },
					{ viewModel.setRootInstall(it) },
					stringResource(R.string.root_install),
					R.drawable.ic_root,
					modifier = Modifier.focusRequester(firstRowFocus)
				)
			}
			row("shizuku") {
				SwitchSetting(
					{ viewModel.getShizukuInstall() },
					{ viewModel.setShizukuInstall(it) },
					stringResource(R.string.shizuku_install),
					R.drawable.ic_shizuku
				)
			}
			row("fake_play") {
				SwitchSetting(
					{ viewModel.getFakePlayStore() },
					{ viewModel.setFakePlayStore(it) },
					stringResource(R.string.fake_play_store),
					R.drawable.ic_play
				)
			}
			row("cleanup") {
				SwitchSetting(
					{ viewModel.getCleanUpAfterInstall() },
					{ viewModel.setCleanUpAfterInstall(it) },
					stringResource(R.string.clean_up_after_install),
					R.drawable.ic_cleanup
				)
			}
			row("notify") {
				SwitchSetting(
					{ viewModel.getNotifyOnInstall() },
					{ viewModel.setNotifyOnInstall(it) },
					stringResource(R.string.notify_on_install),
					R.drawable.ic_notification
				)
			}
			row("notifyWatched") {
				SwitchSetting(
					{ viewModel.getNotifyWatched() },
					{ viewModel.setNotifyWatched(it) },
					stringResource(R.string.notify_watched),
					R.drawable.ic_notification
				)
			}
		}

		// A group of its own, and last on purpose: the installer switches above are why people
		// open this screen, and the reset row below appears and disappears — at the bottom that
		// shifts nothing. The picker returns a tree Uri; the ViewModel takes the grant on it
		// before storing it, so a folder we cannot actually write to never becomes the setting.
		val folderPicker = rememberLauncherForActivityResult(
			ActivityResultContracts.OpenDocumentTree()
		) { uri -> if (uri != null) viewModel.setDownloadFolder(uri) }
		val folder = viewModel.downloadFolder.collectAsStateWithLifecycle().value
		val folderRowFocus = remember { FocusRequester() }
		val isTv = LocalContext.current.isAndroidTv()
		SettingsGroup {
			row("folder") {
				SettingsCategory(
					stringResource(R.string.download_folder),
					folder ?: stringResource(R.string.download_folder_default),
					R.drawable.ic_folder,
					modifier = Modifier.focusRequester(folderRowFocus),
					trailingArrow = false
				) {
					// Plenty of TV boxes ship without a documents provider, and launch() throws
					// ActivityNotFoundException there rather than returning a null result.
					runCatching { folderPicker.launch(null) }
						.onFailure { viewModel.downloadFolderUnavailable() }
				}
			}
			if (folder != null) {
				row("folder_reset") {
					SettingsCategory(
						stringResource(R.string.download_folder_reset),
						null,
						R.drawable.ic_cleanup,
						trailingArrow = false
					) {
						// This row removes itself on OK. Move focus off it FIRST, or the D-pad falls
						// to the bottom bar — the very fault 137 fixed on Updates and Settings. TV
						// only: on a phone a programmatic focus would paint the row's focus fill.
						if (isTv) runCatching { folderRowFocus.requestFocus() }
						viewModel.resetDownloadFolder()
					}
				}
			}
		}
	}
}

@Composable
fun AppearanceSettings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
	item {
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
		var useDynamicColor by remember { mutableStateOf(viewModel.getUseDynamicColor()) }
		var accentKey by remember { mutableStateOf(viewModel.getAccentColor()) }
		var paletteStyle by remember { mutableStateOf(viewModel.getPaletteStyle()) }
		var showAccentDialog by remember { mutableStateOf(false) }

		SettingsGroup {
			row("compact") {
				SwitchSetting(
					{ viewModel.getCompactCards() },
					{ viewModel.setCompactCards(it) },
					stringResource(R.string.compact_cards),
					R.drawable.ic_compact,
					modifier = Modifier.focusRequester(firstRowFocus)
				)
			}
			row("animations") {
				SwitchSetting(
					{ viewModel.getPlayTextAnimations() },
					{ viewModel.setPlayTextAnimations(it) },
					stringResource(R.string.play_text_animations),
					R.drawable.ic_animation
				)
			}
		}

		SettingsGroup {
			row("theme") {
				SegmentedButtonSetting(
					stringResource(R.string.theme),
					listOf(
						stringResource(R.string.theme_system),
						stringResource(R.string.theme_dark),
						stringResource(R.string.theme_light)
					),
					{ viewModel.getTheme() },
					{ viewModel.setTheme(it) },
					R.drawable.ic_theme
				)
			}
			if (supportsDynamicColor) {
				row("dynamic_color") {
					SwitchSetting(
						checked = useDynamicColor,
						onCheckedChange = {
							useDynamicColor = it
							viewModel.setUseDynamicColor(it)
						},
						text = stringResource(R.string.use_dynamic_color),
						icon = R.drawable.ic_theme,
						subtitle = stringResource(R.string.use_dynamic_color_summary)
					)
				}
			}
			if (!supportsDynamicColor || !useDynamicColor) {
				row("accent_color") {
					val preset = AccentPresets.find { it.id.equals(accentKey, ignoreCase = true) }
					val accentLabel = preset?.let { stringResource(it.labelRes) }
						?: accentKey.uppercase()
					val swatchColor = resolveAccentColor(accentKey)
					SettingsRow(
						text = stringResource(R.string.accent_color),
						subtitle = accentLabel,
						icon = R.drawable.ic_theme,
						onClick = { showAccentDialog = true }
					) {
						Box(
							Modifier
								.size(26.dp)
								.clip(CircleShape)
								.background(swatchColor)
								.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
						)
					}
				}
				row("palette_style") {
					DropDownSetting(
						text = stringResource(R.string.palette_style),
						options = listOf(
							stringResource(R.string.palette_tonal_spot),
							stringResource(R.string.palette_expressive),
							stringResource(R.string.palette_vibrant),
							stringResource(R.string.palette_neutral),
							stringResource(R.string.palette_monochrome)
						),
						getValue = { paletteStyle },
						setValue = {
							paletteStyle = it
							viewModel.setPaletteStyle(it)
						},
						icon = R.drawable.ic_theme
					)
				}
			}
			row("amoled_black") {
				SwitchSetting(
					getValue = { viewModel.getAmoledBlack() },
					setValue = { viewModel.setAmoledBlack(it) },
					text = stringResource(R.string.amoled_black),
					icon = R.drawable.ic_theme,
					subtitle = stringResource(R.string.amoled_black_summary)
				)
			}
			row("high_contrast") {
				SwitchSetting(
					getValue = { viewModel.getHighContrast() },
					setValue = { viewModel.setHighContrast(it) },
					text = stringResource(R.string.high_contrast),
					icon = R.drawable.ic_theme,
					subtitle = stringResource(R.string.high_contrast_summary)
				)
			}
		}

		if (showAccentDialog) {
			AccentColorDialog(
				currentKey = accentKey,
				onSelect = { newKey ->
					accentKey = newKey
					viewModel.setAccentColor(newKey)
					showAccentDialog = false
				},
				onDismiss = { showAccentDialog = false }
			)
		}
	}
}

@Composable
private fun AccentColorDialog(
	currentKey: String,
	onSelect: (String) -> Unit,
	onDismiss: () -> Unit
) {
	val isCustom = AccentPresets.none { it.id.equals(currentKey, ignoreCase = true) }
	var hexInput by remember { mutableStateOf(if (isCustom) currentKey else "") }
	var hexError by remember { mutableStateOf(false) }
	val previewHex = parseHexColor(hexInput)

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(stringResource(R.string.accent_color)) },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(12.dp)
			) {
				AccentPresets.chunked(4).forEach { rowPresets ->
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceEvenly
					) {
						rowPresets.forEach { preset ->
							val selected = preset.id.equals(currentKey, ignoreCase = true)
							val interaction = remember { MutableInteractionSource() }
							val focused by interaction.collectIsFocusedAsState()
							Column(
								horizontalAlignment = CenterHorizontally,
								modifier = Modifier
									.width(64.dp)
									.clip(RoundedCornerShape(12.dp))
									.tvFocusFrame(focused, RoundedCornerShape(12.dp))
									.clickable(interactionSource = interaction, indication = null) {
										onSelect(preset.id)
									}
									.padding(vertical = 6.dp)
							) {
								Box(
									contentAlignment = Alignment.Center,
									modifier = Modifier
										.size(42.dp)
										.clip(CircleShape)
										.background(preset.seedColor)
										.border(
											width = if (selected) 2.5.dp else 1.dp,
											color = if (selected) MaterialTheme.colorScheme.onSurface
												else MaterialTheme.colorScheme.outlineVariant,
											shape = CircleShape
										)
								) {
									if (selected) {
										Icon(
											Icons.Default.Check,
											contentDescription = null,
											tint = if (preset.seedColor.luminance() > 0.45f) Color.Black else Color.White,
											modifier = Modifier.size(20.dp)
										)
									}
								}
								Spacer(Modifier.height(4.dp))
								Text(
									text = stringResource(preset.labelRes),
									style = MaterialTheme.typography.labelSmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									textAlign = TextAlign.Center
								)
							}
						}
					}
				}
				Row(
					verticalAlignment = CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
				) {
					Box(
						modifier = Modifier
							.size(32.dp)
							.clip(CircleShape)
							.background(previewHex ?: MaterialTheme.colorScheme.surfaceContainerHighest)
							.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
					)
					TvTextField(
						value = hexInput,
						onValueChange = {
							hexInput = it.take(9)
							hexError = false
						},
						label = { Text(stringResource(R.string.accent_custom_hex)) },
						placeholder = { Text(stringResource(R.string.accent_custom_hex_hint)) },
						isError = hexError,
						supportingText = if (hexError) {
							{ Text(stringResource(R.string.accent_custom_hex_invalid)) }
						} else null,
						modifier = Modifier.weight(1f)
					)
				}
			}
		},
		confirmButton = {
			if (hexInput.isNotBlank()) {
				TextButton(onClick = {
					val parsed = parseHexColor(hexInput)
					if (parsed != null) {
						val normalized = "#" + hexInput.trim().removePrefix("#").uppercase()
						onSelect(normalized)
					} else {
						hexError = true
					}
				}) {
					Text(stringResource(R.string.save_repo))
				}
			}
		},
		dismissButton = {
			TextButton(onClick = onDismiss) {
				Text(stringResource(R.string.cancel_cd))
			}
		}
	)
}

@Composable
fun ToolsSettings(viewModel: SettingsViewModel) = LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
	item {
		val context = LocalContext.current
		val firstRowFocus = remember { FocusRequester() }
		RequestInitialTvFocus(firstRowFocus)
		val exportLauncher = rememberLauncherForActivityResult(
			ActivityResultContracts.CreateDocument("application/json")
		) { uri ->
			if (uri != null) {
				val success = viewModel.exportConfigToUri(uri)
				Toast.makeText(
					context,
					context.getString(if (success) R.string.config_exported else R.string.config_import_failed),
					Toast.LENGTH_SHORT
				).show()
			}
		}
		val importLauncher = rememberLauncherForActivityResult(
			ActivityResultContracts.OpenDocument()
		) { uri ->
			if (uri != null) {
				val success = viewModel.importConfigFromUri(uri)
				Toast.makeText(
					context,
					context.getString(if (success) R.string.config_imported else R.string.config_import_failed),
					Toast.LENGTH_SHORT
				).show()
			}
		}
		// App Watcher's export (build 193): its list goes into the watchlist. Any file type, not
		// only JSON — file managers hand out a .json as octet-stream often enough.
		val appWatcherLauncher = rememberLauncherForActivityResult(
			ActivityResultContracts.OpenDocument()
		) { uri ->
			if (uri != null) {
				val result = viewModel.importAppWatcherFromUri(uri)
				Toast.makeText(
					context,
					if (result == null) context.getString(R.string.appwatcher_import_failed)
					else context.getString(R.string.appwatcher_imported, result.added, result.installed, result.known),
					Toast.LENGTH_LONG
				).show()
			}
		}
		val saveLogsLauncher = rememberLauncherForActivityResult(
			ActivityResultContracts.CreateDocument("text/plain")
		) { uri ->
			if (uri != null) viewModel.saveAppLogs(uri)
		}
		val ignoredCount = remember { mutableStateOf(viewModel.getIgnoredVersionsCount()) }

		// The settings backup: the two belong together and are what most people come here for.
		SettingsGroup {
			row("export") {
				ButtonSetting(
					stringResource(R.string.export_config),
					// Guarded like the folder picker: a TV box without a documents provider
					// throws ActivityNotFoundException from launch() (build 186).
					{ runCatching { exportLauncher.launch("apkupdater-config.json") }.onFailure { viewModel.filePickerUnavailable() } },
					R.drawable.ic_export,
					R.drawable.ic_export,
					modifier = Modifier.focusRequester(firstRowFocus)
				)
			}
			row("import") {
				ButtonSetting(
					stringResource(R.string.import_config),
					{ runCatching { importLauncher.launch(arrayOf("application/json")) }.onFailure { viewModel.filePickerUnavailable() } },
					R.drawable.ic_import,
					R.drawable.ic_import
				)
			}
			row("import_appwatcher") {
				ButtonSetting(
					stringResource(R.string.import_appwatcher),
					{ runCatching { appWatcherLauncher.launch(arrayOf("application/json", "*/*")) }.onFailure { viewModel.filePickerUnavailable() } },
					R.drawable.ic_import,
					R.drawable.ic_import
				)
			}
		}
		SettingsGroup {
			row("clear_skipped") {
				ButtonSetting(
					stringResource(R.string.clear_ignored_versions, ignoredCount.value),
					{
						if (ignoredCount.value > 0) {
							viewModel.clearIgnoredVersions()
							ignoredCount.value = 0
							Toast.makeText(context, context.getString(R.string.ignored_versions_cleared), Toast.LENGTH_SHORT).show()
						} else {
							Toast.makeText(context, context.getString(R.string.no_ignored_versions), Toast.LENGTH_SHORT).show()
						}
					},
					R.drawable.ic_cleanup,
					R.drawable.ic_cleanup
				)
			}
		}
		// What a bug report needs.
		SettingsGroup {
			row("app_list") {
				ButtonSetting(
					stringResource(R.string.copy_app_list),
					{ viewModel.copyAppList() },
					R.drawable.ic_root,
					R.drawable.ic_copy
				)
			}
			row("app_logs") {
				ButtonSetting(
					stringResource(R.string.copy_app_logs),
					{ viewModel.copyAppLogs() },
					R.drawable.ic_root,
					R.drawable.ic_copy
				)
			}
			// The whole log as a file (build 188): to a place the user picks, or to another app.
			row("save_logs") {
				ButtonSetting(
					stringResource(R.string.save_app_logs),
					{ runCatching { saveLogsLauncher.launch(viewModel.appLogsFileName()) }.onFailure { viewModel.filePickerUnavailable() } },
					R.drawable.ic_root,
					R.drawable.ic_save
				)
			}
			row("share_logs") {
				ButtonSetting(
					stringResource(R.string.share_app_logs),
					{ viewModel.shareAppLogs() },
					R.drawable.ic_root,
					R.drawable.ic_export
				)
			}
			// Only shown after a crash was captured on the previous run — lets the user hand over
			// the stack trace without logcat/adb or the ROM's (often broken) crash uploader.
			if (viewModel.hasCrashReport()) {
				row("crash_report") {
					ButtonSetting(
						stringResource(R.string.copy_crash_report),
						{ viewModel.copyCrashReport() },
						R.drawable.ic_system,
						R.drawable.ic_copy
					)
				}
			}
		}
	}
}

@Composable
fun CustomRepos(viewModel: SettingsViewModel) = LazyColumn(Modifier.fillMaxSize()) {
	item {
		var repoUrl by remember { mutableStateOf("") }
		var errorMsg by remember { mutableStateOf<String?>(null) }
		// Re-read after an import from the top bar (build 186), which changes the stored list.
		val reposRevision by viewModel.customReposRevision.collectAsStateWithLifecycle()
		val sortOrder by viewModel.customReposSortOrder.collectAsStateWithLifecycle()
		var repos by remember(reposRevision) { mutableStateOf(viewModel.getCustomGitRepos()) }
		val sortedRepos = remember(repos, sortOrder) { viewModel.sortCustomGitRepos(repos, sortOrder) }
		val invalidUrlMsg = stringResource(R.string.invalid_repo_url)
		// Non-null while editing an existing repo (its id); null in add mode.
		var editingId by remember { mutableStateOf<String?>(null) }

		// App picker state
		var appQuery by remember { mutableStateOf("") }
		var selectedPkgName by remember { mutableStateOf("") }
		var appDropdownExpanded by remember { mutableStateOf(false) }
		// Optional release title/tag keyword filters (comma-separated, case-insensitive).
		var releaseInclude by remember { mutableStateOf("") }
		var releaseExclude by remember { mutableStateOf("") }
		LaunchedEffect(Unit) { viewModel.loadInstalledApps() }
		val allApps = viewModel.installedApps.collectAsStateWithLifecycle().value

		val isTvRepo = LocalContext.current.isAndroidTv()
		// The address field takes the D-pad as the screen opens, like the first row of every
		// other sub-screen (build 179). OK on it starts typing; nothing opens a keyboard by itself.
		val urlFocus = remember { FocusRequester() }
		RequestInitialTvFocus(urlFocus)
		TvTextField(
			value = repoUrl,
			onValueChange = { repoUrl = it; errorMsg = null },
			label = { Text(stringResource(R.string.custom_repo_hint)) },
			isError = errorMsg != null,
			supportingText = errorMsg?.let { msg -> { Text(msg) } },
			leadingIcon = Icons.Outlined.Link,
			modifier = Modifier.focusRequester(urlFocus).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
		)

		// Installed app picker
		Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
			TvTextField(
				value = appQuery,
				onValueChange = {
					appQuery = it
					selectedPkgName = ""
					appDropdownExpanded = it.length >= 2
				},
				label = { Text(stringResource(R.string.link_installed_app)) },
				leadingIcon = Icons.Outlined.Apps,
				modifier = Modifier.fillMaxWidth()
			)
			val filtered = if (appQuery.length >= 2) {
				allApps.filter { it.name.contains(appQuery, ignoreCase = true) }.take(8)
			} else emptyList()
			DropdownMenu(
				expanded = appDropdownExpanded && filtered.isNotEmpty(),
				onDismissRequest = { appDropdownExpanded = false },
				modifier = Modifier.heightIn(max = 250.dp),
				// Focusable on a television and only there: without it the popup can never take
				// the D-pad, so the suggestions were visible and unreachable. On a phone a
				// focusable popup would close the keyboard the moment it appeared.
				properties = PopupProperties(focusable = isTvRepo)
			) {
				filtered.forEach { app ->
					DropdownMenuItem(
						text = { Text(app.name) },
						onClick = {
							appQuery = app.name
							selectedPkgName = app.packageName
							appDropdownExpanded = false
						}
					)
				}
			}
		}

		TvTextField(
			value = releaseInclude,
			onValueChange = { releaseInclude = it },
			label = { Text(stringResource(R.string.custom_repo_include)) },
			placeholder = { Text(stringResource(R.string.custom_repo_include_hint)) },
			leadingIcon = Icons.Outlined.FilterAlt,
			modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
		)

		TvTextField(
			value = releaseExclude,
			onValueChange = { releaseExclude = it },
			label = { Text(stringResource(R.string.custom_repo_exclude)) },
			placeholder = { Text(stringResource(R.string.custom_repo_exclude_hint)) },
			leadingIcon = Icons.Outlined.Block,
			modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
		)

		fun clearRepoForm() {
			repoUrl = ""; errorMsg = null; appQuery = ""; selectedPkgName = ""
			releaseInclude = ""; releaseExclude = ""; editingId = null
		}

		Row(
			Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
			verticalAlignment = CenterVertically
		) {
			if (editingId != null) {
				TextButton(onClick = { clearRepoForm() }) {
					Text(stringResource(R.string.cancel_cd))
				}
			}
			Spacer(Modifier.weight(1f))
			Button(
				enabled = repoUrl.isNotBlank(),
				onClick = {
					val id = editingId
					val success = if (id != null) {
						viewModel.updateCustomGitRepo(id, repoUrl, selectedPkgName, releaseInclude, releaseExclude)
					} else {
						viewModel.addCustomGitRepo(repoUrl, selectedPkgName, releaseInclude, releaseExclude)
					}
					if (success) {
						clearRepoForm()
						repos = viewModel.getCustomGitRepos()
					} else errorMsg = invalidUrlMsg
				}
			) {
				Icon(
					if (editingId != null) Icons.Default.Check else Icons.Default.Add,
					null,
					Modifier.size(18.dp)
				)
				Spacer(Modifier.width(8.dp))
				Text(stringResource(if (editingId != null) R.string.save_repo else R.string.add_repo))
			}
		}

		// One group of rows, each opening the repository in the form above for editing, with its
		// delete button at the end; the one being edited is marked.
		SettingsGroup {
			sortedRepos.forEach { repo ->
				row(repo.id) {
					val host = if (repo.platform == GitProvider.GITHUB) "github.com" else "gitlab.com"
					// The delete button sits inside the row's own focus target, where a D-pad move
					// never looks — on a TV it could not be reached at all. RIGHT goes to it, LEFT
					// comes back.
					val rowFocus = remember { FocusRequester() }
					val deleteFocus = remember { FocusRequester() }
					SettingsRow(
						text = "${repo.user}/${repo.repo}",
						subtitle = formatRepoSubtitle(repo.installedPackageName, repo.releaseInclude, repo.releaseExclude),
						icon = if (repo.platform == GitProvider.GITHUB) R.drawable.ic_github else R.drawable.ic_gitlab,
						selected = editingId == repo.id,
						modifier = Modifier.focusRequester(rowFocus).focusProperties { right = deleteFocus },
						onClick = {
							// Load this repo into the form for editing.
							repoUrl = "$host/${repo.user}/${repo.repo}"
							selectedPkgName = repo.installedPackageName
							appQuery = allApps.find { it.packageName == repo.installedPackageName }?.name
								?: repo.installedPackageName
							releaseInclude = repo.releaseInclude.orEmpty()
							releaseExclude = repo.releaseExclude.orEmpty()
							errorMsg = null
							editingId = repo.id
						}
					) {
						TvIconButton(
							onClick = {
								viewModel.removeCustomGitRepo(repo.id)
								repos = viewModel.getCustomGitRepos()
								if (editingId == repo.id) clearRepoForm()
							},
							modifier = Modifier.focusProperties { left = rowFocus }.focusRequester(deleteFocus)
						) {
							Icon(Icons.Default.Delete, stringResource(R.string.delete))
						}
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomReposTopBar(viewModel: SettingsViewModel) {
	val context = LocalContext.current
	// The list on its own, as plain text with one link per line (build 186): shareable, and an
	// import only ADDS what is missing — asked for on 4PDA. The settings export carries the list
	// too; this is for moving or sharing it without everything else.
	val exportLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.CreateDocument("text/plain")
	) { uri ->
		if (uri != null) {
			val count = viewModel.exportCustomReposToUri(uri)
			val text = if (count != null) context.getString(R.string.repos_exported, count)
				else context.getString(R.string.repos_export_failed)
			Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
		}
	}
	val importLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.OpenDocument()
	) { uri ->
		if (uri != null) {
			val result = viewModel.importCustomReposFromUri(uri)
			val text = if (result != null) context.getString(R.string.repos_imported, result.first, result.second)
				else context.getString(R.string.repos_import_failed)
			Toast.makeText(context, text, Toast.LENGTH_LONG).show()
			// The list on screen reads the stored one when this screen is composed afresh.
			if (result != null) viewModel.refreshCustomRepos()
		}
	}
	TopAppBar(
		title = { Text(stringResource(R.string.settings_custom_repos)) },
		colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.statusBarColor()),
		navigationIcon = {
			TvIconButton(onClick = { viewModel.setSettings() }) {
				Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.tab_settings))
			}
		},
		actions = {
			var sortMenuOpen by remember { mutableStateOf(false) }
			val currentSort by viewModel.customReposSortOrder.collectAsStateWithLifecycle()
			Box {
				TvIconButton(onClick = { sortMenuOpen = true }) {
					Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.repos_sort_cd))
				}
				DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
					listOf(
						0 to R.string.repos_sort_name,
						1 to R.string.repos_sort_owner,
						2 to R.string.repos_sort_added
					).forEach { (order, labelRes) ->
						DropdownMenuItem(
							text = { Text(stringResource(labelRes)) },
							leadingIcon = if (currentSort == order) {
								{ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
							} else null,
							onClick = {
								viewModel.setCustomReposSortOrder(order)
								sortMenuOpen = false
							}
						)
					}
				}
			}
			TvIconButton(onClick = { runCatching { importLauncher.launch(arrayOf("*/*")) }.onFailure { viewModel.filePickerUnavailable() } }) {
				Icon(painterResource(R.drawable.ic_import), stringResource(R.string.repos_import))
			}
			TvIconButton(onClick = { runCatching { exportLauncher.launch("apkupdater-repos.txt") }.onFailure { viewModel.filePickerUnavailable() } }) {
				Icon(painterResource(R.drawable.ic_export), stringResource(R.string.repos_export))
			}
		}
	)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTopBar(viewModel: SettingsViewModel) = TopAppBar(
	title = { Text(stringResource(R.string.tab_settings)) },
	colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.statusBarColor()),
	actions = {
		TvIconButton(onClick = { viewModel.setAbout() }) {
			Icon(painterResource(R.drawable.ic_info), stringResource(R.string.about))
		}
	},
	navigationIcon = {
		Box(Modifier.minimumInteractiveComponentSize().size(40.dp), Alignment.Center) {
			Icon(Icons.Filled.Settings, null)
		}
	}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutTopBar(viewModel: SettingsViewModel) = TopAppBar(
	title = { Text(stringResource(R.string.about)) },
	colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.statusBarColor()),
	actions = {
		TvIconButton(onClick = { viewModel.setSettings() }) {
			Icon(Icons.Default.Settings, stringResource(R.string.tab_settings))
		}
	},
	navigationIcon = {
		Box(Modifier.minimumInteractiveComponentSize().size(40.dp), Alignment.Center) {
			Icon(Icons.Filled.Info, null)
		}
	}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubSettingsTopBar(title: String, viewModel: SettingsViewModel) = TopAppBar(
	// One line: a two-line title in a one-line bar is cut off mid-word.
	title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
	colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.statusBarColor()),
	navigationIcon = {
		TvIconButton(onClick = { viewModel.setSettings() }) {
			Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.tab_settings))
		}
	}
)

/**
 * The switch for downloading from APKMirror inside the app. Turning it ON goes through a
 * warning first; turning it off is immediate. The value is held here rather than inside the
 * row, so a confirm or a cancel only changes what the row shows — the row itself stays, and so
 * does the D-pad focus on it.
 */
@Composable
private fun ApkMirrorDirectSetting(viewModel: SettingsViewModel) {
	var on by remember { mutableStateOf(viewModel.getApkMirrorDirect()) }
	var showWarning by remember { mutableStateOf(false) }
	SwitchSetting(
		checked = on,
		onCheckedChange = { wanted ->
			if (wanted) {
				showWarning = true
			} else {
				viewModel.setApkMirrorDirect(false)
				on = false
			}
		},
		text = stringResource(R.string.apkmirror_direct),
		icon = R.drawable.ic_apkmirror
	)
	if (showWarning) {
		RiskWarningDialog(
			titleRes = R.string.apkmirror_direct_warning_title,
			bodyRes = R.string.apkmirror_direct_warning,
			confirmRes = R.string.apkmirror_direct_confirm,
			onConfirm = {
				viewModel.setApkMirrorDirect(true)
				on = true
				showWarning = false
			},
			onDismiss = { showWarning = false }
		)
	}
}

/**
 * Fallback Play setting: bypasses Aurora's account dispenser in favor of direct device check-in.
 * Turning it ON goes through a warning dialog first; turning it OFF takes effect immediately.
 */
@Composable
private fun PlayDirectCheckInSetting(viewModel: SettingsViewModel) {
	var on by remember { mutableStateOf(viewModel.getPlayDirectCheckIn()) }
	var showWarning by remember { mutableStateOf(false) }
	SwitchSetting(
		checked = on,
		onCheckedChange = { wanted ->
			if (wanted) {
				showWarning = true
			} else {
				viewModel.setPlayDirectCheckIn(false)
				on = false
			}
		},
		text = stringResource(R.string.play_direct_checkin),
		subtitle = stringResource(R.string.play_direct_checkin_subtitle),
		icon = R.drawable.ic_play
	)
	if (showWarning) {
		RiskWarningDialog(
			titleRes = R.string.play_direct_checkin_warning_title,
			bodyRes = R.string.play_direct_checkin_warning,
			confirmRes = R.string.play_direct_checkin_confirm,
			onConfirm = {
				viewModel.setPlayDirectCheckIn(true)
				on = true
				showWarning = false
			},
			onDismiss = { showWarning = false }
		)
	}
}

/**
 * Deliberately plain consent dialog for risky/fallback toggles.
 *
 * On a TV the text is what takes the focus first, framed like any focused row: Down scrolls it,
 * and at its end Down moves to Cancel — never to the confirm button, which is reached only by
 * Right from Cancel. So an absent-minded OK does nothing, and the whole text can be read with
 * a remote: nothing inside a scrolling column is focusable, and without this it was cut off on
 * a 540dp-high TV screen with no way to scroll it.
 */
@Composable
private fun RiskWarningDialog(
	@StringRes titleRes: Int,
	@StringRes bodyRes: Int,
	@StringRes confirmRes: Int,
	onConfirm: () -> Unit,
	onDismiss: () -> Unit
) {
	val isTv = LocalContext.current.isAndroidTv()
	val textFocus = remember { FocusRequester() }
	val cancelFocus = remember { FocusRequester() }
	val textInteraction = remember { MutableInteractionSource() }
	val textFocused by textInteraction.collectIsFocusedAsState()
	val scroll = rememberScrollState()
	val scope = rememberCoroutineScope()
	val step = with(LocalDensity.current) { 96.dp.toPx() }
	AlertDialog(
		onDismissRequest = onDismiss,
		// The risk sign, in the colour the confirm button wears (build 179). With an icon,
		// Material centres the title under it.
		icon = { Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
		title = { Text(stringResource(titleRes)) },
		text = {
			val remote = if (isTv) Modifier
				.focusRequester(textFocus)
				.onPreviewKeyEvent { event ->
					if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
					when (event.key) {
						Key.DirectionDown -> {
							if (scroll.canScrollForward) scope.launch { scroll.animateScrollBy(step) }
							else runCatching { cancelFocus.requestFocus() }
							true
						}
						Key.DirectionUp -> if (scroll.canScrollBackward) {
							scope.launch { scroll.animateScrollBy(-step) }
							true
						} else false
						else -> false
					}
				}
				.tvFocusFrame(textFocused, RoundedCornerShape(8.dp))
				.focusable(interactionSource = textInteraction)
			else Modifier
			Column(
				Modifier
					.heightIn(max = 420.dp)
					.then(remote)
					.verticalScroll(scroll)
					.padding(if (isTv) 8.dp else 0.dp)
			) {
				Text(stringResource(bodyRes))
			}
			RequestInitialTvFocus(textFocus)
		},
		confirmButton = { DialogButton(confirmRes, onConfirm, risky = true) },
		dismissButton = { DialogButton(R.string.cancel_cd, onDismiss, Modifier.focusRequester(cancelFocus)) }
	)
}

/**
 * A dialog button a TV viewer can tell is focused: filled with the accent colour, as the card
 * buttons are. A plain TextButton marks focus with a faint 10% tint, invisible from a sofa — in
 * a consent dialog, where it matters which of the two OK will press.
 *
 * [risky] is for the button that accepts a risk (build 179): outlined in the error colour, and
 * filled with it on focus, so it cannot be taken for the safe choice beside it.
 */
@Composable
private fun DialogButton(
	@StringRes text: Int,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	risky: Boolean = false
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val accent = if (risky) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
	val onAccent = if (risky) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
	TextButton(
		onClick = onClick,
		modifier = modifier,
		interactionSource = interaction,
		colors = ButtonDefaults.textButtonColors(
			containerColor = if (focused) accent else Color.Transparent,
			contentColor = if (focused) onAccent else accent
		),
		border = if (risky && !focused) BorderStroke(1.dp, accent) else null
	) {
		Text(stringResource(text))
	}
}
