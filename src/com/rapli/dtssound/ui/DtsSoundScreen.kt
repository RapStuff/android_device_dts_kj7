/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.rapli.dtssound.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rapli.dtssound.R
import com.rapli.dtssound.backend.DtsContentMode
import com.rapli.dtssound.backend.DtsEqPreset
import com.rapli.dtssound.backend.DtsRoute
import com.rapli.dtssound.backend.DtsRuntimeReadback
import com.rapli.dtssound.backend.DtsStereoMode
import com.rapli.dtssound.controller.DtsEffectiveState
import com.rapli.dtssound.controller.DtsUiState
import com.rapli.dtssound.controller.DtsUserPreset
import com.rapli.dtssound.ui.components.DtsBottomBar
import com.rapli.dtssound.ui.components.DtsHeaderBanner
import com.rapli.dtssound.ui.components.DtsPresetScreen
import com.rapli.dtssound.ui.components.DtsTab
import com.rapli.dtssound.ui.components.ExpressiveDropdownItem
import com.rapli.dtssound.ui.components.ExpressiveList
import com.rapli.dtssound.ui.components.ExpressiveListItem
import com.rapli.dtssound.ui.components.ExpressiveSwitchItem
import com.rapli.dtssound.ui.components.NewPresetInputDialog
import com.rapli.dtssound.ui.components.TonalCard
import com.rapli.dtssound.ui.theme.AppSettings
import com.rapli.dtssound.ui.theme.ColorMode
import com.rapli.dtssound.ui.theme.ThemeController
import com.rapli.dtssound.ui.util.NavbarScrollState

@Composable
fun DtsSoundScreen(
    state: DtsUiState,
    presets: List<DtsUserPreset>,
    startupPresetName: String,
    uiError: String?,
    appSettings: AppSettings,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    onUpdateAppSettings: (AppSettings) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectContentMode: (DtsContentMode) -> Unit,
    onSelectStereoMode: (DtsStereoMode) -> Unit,
    onToggleBassBoost: (Boolean) -> Unit,
    onToggleTrebleBoost: (Boolean) -> Unit,
    onToggleDialogBoost: (Boolean) -> Unit,
    onToggleGeq: (Boolean) -> Unit,
    onChangeGeqBand: (Int, Int) -> Unit,
    onSelectEqPreset: (DtsEqPreset) -> Unit,
    onResetEq: () -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyUserPreset: (DtsUserPreset) -> Unit,
    onDeleteUserPresets: (List<DtsUserPreset>) -> Unit,
    onImportPresetUri: (android.content.Context, android.net.Uri) -> Unit,
    onPrepareExport: (DtsUserPreset?) -> Boolean,
    onExportPreparedPreset: (android.content.Context, android.net.Uri?) -> Unit,
    onUpdateStartupPreset: (String) -> Unit,
    onRefreshEngine: () -> Unit,
    onClearError: () -> Unit,
    onReportError: (String) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeController.PREFS_NAME, android.content.Context.MODE_PRIVATE) }
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val effectsSpec = motion.fastEffectsSpec<Float>()
    val spatialSizeSpec = motion.defaultSpatialSpec<IntSize>()
    val tabOffsetSpec = motion.slowSpatialSpec<IntOffset>()
    val tabEffectsSpec = motion.slowEffectsSpec<Float>()
    val density = LocalDensity.current
    val tabOffset = with(density) { 16.dp.roundToPx() }
    val layoutDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1

    var currentTab by rememberSaveable { mutableStateOf(DtsTab.HOME) }
    var isScrollingDown by remember(currentTab, appSettings.isFloatingNavbar, density.density) { mutableStateOf(false) }
    var activeTabCanScroll by remember(currentTab) { mutableStateOf(false) }
    var activeTabIsAtTop by remember(currentTab) { mutableStateOf(true) }
    var showNewPresetDialog by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val canHideNavbar = appSettings.isFloatingNavbar &&
        activeTabCanScroll &&
        !(currentTab == DtsTab.PRESETS && presets.isEmpty())

    val scrollState = remember(currentTab, density.density, appSettings.isFloatingNavbar) {
        with(density) { NavbarScrollState(showThreshold = 8.dp.toPx(), hideThreshold = 32.dp.toPx()) }
    }

    LaunchedEffect(canHideNavbar, activeTabIsAtTop, currentTab) {
        if (!canHideNavbar || activeTabIsAtTop) {
            isScrollingDown = scrollState.forceShow()
        }
    }

    val activeError = uiError ?: state.lastError
    var lastErrorMessage by remember { mutableStateOf(activeError) }
    if (activeError != null) {
        lastErrorMessage = activeError
    }

    BackHandler(enabled = currentTab != DtsTab.HOME) {
        currentTab = DtsTab.HOME
    }

    val latestCanHideNavbar by rememberUpdatedState(canHideNavbar)
    val nestedScrollConnection = remember(scrollState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!latestCanHideNavbar) {
                    isScrollingDown = scrollState.forceShow()
                    return Offset.Zero
                }
                if (available.y > 0f) {
                    isScrollingDown = scrollState.onScroll(available.y, canHide = true)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!latestCanHideNavbar) {
                    isScrollingDown = scrollState.forceShow()
                    return Offset.Zero
                }
                if (consumed.y < 0f && available.y == 0f) {
                    isScrollingDown = scrollState.onScroll(consumed.y, canHide = true)
                } else if (consumed.y > 0f) {
                    isScrollingDown = scrollState.onScroll(consumed.y, canHide = true)
                }
                return Offset.Zero
            }
        }
    }

    val onTabScrollabilityChanged: (DtsTab, Boolean, Boolean) -> Unit = { tab, canScroll, isAtTop ->
        if (tab == currentTab) {
            activeTabCanScroll = canScroll
            activeTabIsAtTop = isAtTop
            if (!canScroll || isAtTop) {
                isScrollingDown = scrollState.forceShow()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { onImportPresetUri(context, it) } },
    )

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri -> onExportPreparedPreset(context, uri) },
    )

    if (showNewPresetDialog) {
        NewPresetInputDialog(
            onDismiss = { showNewPresetDialog = false },
            onSave = { name ->
                onSavePreset(name)
                showNewPresetDialog = false
            },
        )
    }

    val routeLabel = when (state.activeRoute) {
        DtsRoute.SPEAKER -> stringResource(R.string.dts_route_speaker)
        DtsRoute.LINE_OUT -> stringResource(R.string.dts_route_wired)
        DtsRoute.BLUETOOTH -> stringResource(R.string.dts_route_bluetooth)
        DtsRoute.USB -> stringResource(R.string.dts_route_usb)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.background(cs.surface),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    navigationIconContentColor = cs.onSurface,
                    titleContentColor = cs.onSurface,
                    actionIconContentColor = cs.onSurfaceVariant,
                ),
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.dts_back),
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = when (currentTab) {
                            DtsTab.HOME -> stringResource(R.string.dts_app_name)
                            DtsTab.EQUALIZER -> stringResource(R.string.dts_geq_title)
                            DtsTab.PRESETS -> stringResource(R.string.dts_tab_presets)
                            DtsTab.SETTINGS -> stringResource(R.string.dts_tab_settings)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    IconButton(onClick = { showDiagnostics = true }) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = stringResource(R.string.dts_diagnostics_title),
                        )
                    }
                    IconButton(onClick = onRefreshEngine) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.dts_refresh),
                        )
                    }
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !appSettings.isFloatingNavbar,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
            ) {
                DtsBottomBar(
                    currentTab = currentTab,
                    onTabSelected = { currentTab = it },
                    isFloating = false,
                    isFloatingGestureEnabled = appSettings.isFloatingNavbarGesture,
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(nestedScrollConnection),
        ) {
            val bottomPadding by animateDpAsState(
                targetValue = if (appSettings.isFloatingNavbar) 96.dp else 16.dp,
                animationSpec = motion.defaultSpatialSpec(),
                label = "navigationContentPadding",
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                AnimatedVisibility(
                    visible = activeError != null,
                    enter = expandVertically(spatialSizeSpec) + fadeIn(effectsSpec),
                    exit = shrinkVertically(spatialSizeSpec) + fadeOut(effectsSpec),
                ) {
                    (activeError ?: lastErrorMessage)?.let { errMsg ->
                        ErrorStatusBanner(
                            message = errMsg,
                            onRetry = onRefreshEngine,
                            onDismiss = onClearError,
                        )
                    }
                }

                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        val direction = (if (targetState.ordinal > initialState.ordinal) 1 else -1) * layoutDirection
                        (fadeIn(tabEffectsSpec) + slideInHorizontally(tabOffsetSpec) { direction * tabOffset }) togetherWith
                            (fadeOut(effectsSpec) + slideOutHorizontally(tabOffsetSpec) { -direction * tabOffset })
                    },
                    label = "dtsTabContent",
                    modifier = Modifier.weight(1f),
                ) { tab ->
                    when (tab) {
                        DtsTab.HOME -> {
                            DtsHomeScreen(
                                uiState = state,
                                appSettings = appSettings,
                                routeLabel = routeLabel,
                                bottomInnerPadding = bottomPadding,
                                onToggleEnabled = onToggleEnabled,
                                onSelectContentMode = onSelectContentMode,
                                onSelectStereoMode = onSelectStereoMode,
                                onToggleBassBoost = onToggleBassBoost,
                                onToggleTrebleBoost = onToggleTrebleBoost,
                                onToggleDialogBoost = onToggleDialogBoost,
                                onOpenPresetsTab = { currentTab = DtsTab.PRESETS },
                                onScrollabilityChanged = { canScroll, isAtTop ->
                                    onTabScrollabilityChanged(tab, canScroll, isAtTop)
                                },
                            )
                        }
                        DtsTab.EQUALIZER -> {
                            DtsEqualizerScreen(
                                controlsEnabled = state.isInteractiveOn,
                                geqEnabled = state.config.geqEnabled,
                                bandsDb = state.config.geqBandsDb,
                                activePreset = state.eqPreset,
                                bottomInnerPadding = bottomPadding,
                                onToggleGeq = onToggleGeq,
                                onSelectPreset = onSelectEqPreset,
                                onChangeBand = onChangeGeqBand,
                                onResetEq = onResetEq,
                                onQuickSavePreset = { showNewPresetDialog = true },
                                onScrollabilityChanged = { canScroll, isAtTop ->
                                    onTabScrollabilityChanged(tab, canScroll, isAtTop)
                                },
                            )
                        }
                        DtsTab.PRESETS -> {
                            DtsPresetScreen(
                                uiState = state,
                                presetList = presets,
                                startupPresetName = startupPresetName,
                                bottomInnerPadding = bottomPadding,
                                onPresetSelected = onApplyUserPreset,
                                onNewClicked = { showNewPresetDialog = true },
                                onImportClicked = {
                                    importLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onExportClicked = { preset ->
                                    if (onPrepareExport(preset)) {
                                        val fileName = preset?.let { "${it.name}.json" } ?: "DTS_Custom.json"
                                        exportLauncher.launch(fileName)
                                    }
                                },
                                onDeleteClicked = onDeleteUserPresets,
                                onScrollabilityChanged = { canScroll, isAtTop ->
                                    onTabScrollabilityChanged(tab, canScroll, isAtTop)
                                },
                            )
                        }
                        DtsTab.SETTINGS -> {
                            DtsSettingsScreen(
                                appSettings = appSettings,
                                presets = presets,
                                startupPresetName = startupPresetName,
                                bottomInnerPadding = bottomPadding,
                                onUpdateThemeMode = { mode: ColorMode ->
                                    prefs.edit().putInt("color_mode", mode.value).apply()
                                    onUpdateAppSettings(appSettings.copy(colorMode = mode))
                                },
                                onUpdateKeyColor = { colorInt ->
                                    prefs.edit().putInt("key_color", colorInt).apply()
                                    onUpdateAppSettings(appSettings.copy(keyColor = colorInt))
                                },
                                onUpdateDpiScale = { scale ->
                                    prefs.edit().putFloat("app_dpi", scale).apply()
                                    onUpdateAppSettings(appSettings.copy(dpiScale = scale))
                                },
                                onUpdateFloatingNavbar = { floating ->
                                    prefs.edit().putBoolean("floating_navbar", floating).apply()
                                    onUpdateAppSettings(appSettings.copy(isFloatingNavbar = floating))
                                },
                                onUpdateFloatingGesture = { gesture ->
                                    prefs.edit().putBoolean("floating_navbar_gesture", gesture).apply()
                                    onUpdateAppSettings(appSettings.copy(isFloatingNavbarGesture = gesture))
                                },
                                onUpdateClassicBanner = { classic ->
                                    prefs.edit().putBoolean("classic_banner", classic).apply()
                                    onUpdateAppSettings(appSettings.copy(isClassicBanner = classic))
                                },
                                onUpdateCustomHeaderUri = { uri ->
                                    onUpdateAppSettings(appSettings.copy(customHeaderUri = uri))
                                },
                                onUpdateStartupPreset = onUpdateStartupPreset,
                                onOpenDiagnostics = { showDiagnostics = true },
                                onReportError = onReportError,
                                onScrollabilityChanged = { canScroll, isAtTop ->
                                    onTabScrollabilityChanged(tab, canScroll, isAtTop)
                                },
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                AnimatedVisibility(
                    visible = appSettings.isFloatingNavbar && (!isScrollingDown || !canHideNavbar),
                    enter = slideInVertically(
                        initialOffsetY = { it * 2 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    ) + fadeIn(tween(400)),
                    exit = slideOutVertically(
                        targetOffsetY = { it * 2 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    ) + fadeOut(tween(400)),
                ) {
                    DtsBottomBar(
                        currentTab = currentTab,
                        onTabSelected = { currentTab = it },
                        isFloating = true,
                        isFloatingGestureEnabled = appSettings.isFloatingNavbarGesture,
                    )
                }
            }
        }
    }

    if (showDiagnostics) {
        ModalBottomSheet(onDismissRequest = { showDiagnostics = false }) {
            DiagnosticsSheetContent(state = state)
        }
    }
}

@Composable
private fun ErrorStatusBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(
                    text = "Retry",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Dismiss",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun DtsHomeScreen(
    uiState: DtsUiState,
    appSettings: AppSettings,
    routeLabel: String,
    bottomInnerPadding: Dp,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectContentMode: (DtsContentMode) -> Unit,
    onSelectStereoMode: (DtsStereoMode) -> Unit,
    onToggleBassBoost: (Boolean) -> Unit,
    onToggleTrebleBoost: (Boolean) -> Unit,
    onToggleDialogBoost: (Boolean) -> Unit,
    onOpenPresetsTab: () -> Unit,
    onScrollabilityChanged: (Boolean, Boolean) -> Unit,
) {
    val listScrollState = rememberScrollState()
    val minOverflowPx = with(LocalDensity.current) { 96.dp.roundToPx() }
    val canScroll by remember(listScrollState, minOverflowPx) {
        derivedStateOf { listScrollState.maxValue > minOverflowPx }
    }
    val isAtTop by remember(listScrollState) {
        derivedStateOf { listScrollState.value == 0 }
    }
    LaunchedEffect(canScroll, isAtTop) {
        onScrollabilityChanged(canScroll, isAtTop)
    }

    val controlsEnabled = uiState.isInteractiveOn
    val caps = uiState.capabilities

    val profileTitles = listOf(
        stringResource(R.string.dts_mode_music),
        stringResource(R.string.dts_mode_movie),
        stringResource(R.string.dts_mode_game),
    )
    val profileDescriptions = listOf(
        stringResource(R.string.dts_mode_music_desc),
        stringResource(R.string.dts_mode_movie_desc),
        stringResource(R.string.dts_mode_game_desc),
    )
    val profileModes = listOf(DtsContentMode.MUSIC, DtsContentMode.MOVIE, DtsContentMode.GAME)

    val stereoTitles = listOf(
        stringResource(R.string.dts_stereo_front),
        stringResource(R.string.dts_stereo_wide),
        stringResource(R.string.dts_stereo_traditional),
    )
    val stereoDescriptions = listOf(
        stringResource(R.string.dts_stereo_front_desc),
        stringResource(R.string.dts_stereo_wide_desc),
        stringResource(R.string.dts_stereo_traditional_desc),
    )
    val stereoModes = listOf(DtsStereoMode.FRONT, DtsStereoMode.WIDE, DtsStereoMode.TRADITIONAL)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(listScrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomInnerPadding + 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DtsStatusBanner(
            uiState = uiState,
            appSettings = appSettings,
            routeLabel = routeLabel,
            onToggleEnabled = {
                if (uiState.effectiveState != DtsEffectiveState.UNSUPPORTED) {
                    onToggleEnabled(!uiState.userEnabled)
                }
            },
            onOpenPresetsTab = onOpenPresetsTab,
        )

        ExpressiveList(
            title = stringResource(R.string.dts_section_processing),
            content = listOf(
                {
                    ExpressiveSwitchItem(
                        icon = Icons.Filled.PowerSettingsNew,
                        title = stringResource(R.string.dts_master_title),
                        summary = when (uiState.effectiveState) {
                            DtsEffectiveState.ON -> stringResource(R.string.dts_summary_on_format, routeLabel)
                            DtsEffectiveState.BYPASSED_ROUTE -> stringResource(R.string.dts_status_bypassed_detail)
                            DtsEffectiveState.UNSUPPORTED -> stringResource(R.string.dts_status_unavailable_detail)
                            DtsEffectiveState.ERROR -> uiState.lastError ?: stringResource(R.string.dts_status_error)
                            else -> stringResource(R.string.dts_status_off_detail)
                        },
                        checked = uiState.userEnabled,
                        enabled = uiState.effectiveState != DtsEffectiveState.UNSUPPORTED,
                        onCheckedChange = onToggleEnabled,
                    )
                },
                {
                    val selectedIdx = profileModes.indexOf(uiState.config.contentMode).coerceAtLeast(0)
                    ExpressiveDropdownItem(
                        icon = Icons.Filled.GraphicEq,
                        title = stringResource(R.string.dts_section_profile),
                        summary = profileDescriptions.getOrElse(selectedIdx) { "" },
                        items = profileTitles,
                        itemDescriptions = profileDescriptions,
                        enabled = controlsEnabled,
                        selectedIndex = selectedIdx,
                        onItemSelected = { idx -> profileModes.getOrNull(idx)?.let(onSelectContentMode) },
                    )
                },
                {
                    val selectedIdx = stereoModes.indexOf(uiState.config.stereoMode).coerceAtLeast(0)
                    ExpressiveDropdownItem(
                        icon = Icons.Filled.SurroundSound,
                        title = stringResource(R.string.dts_section_stereo),
                        summary = stereoDescriptions.getOrElse(selectedIdx) { "" },
                        items = stereoTitles,
                        itemDescriptions = stereoDescriptions,
                        enabled = controlsEnabled,
                        selectedIndex = selectedIdx,
                        onItemSelected = { idx -> stereoModes.getOrNull(idx)?.let(onSelectStereoMode) },
                    )
                },
            ),
        )

        val enhancementItems = buildList<@Composable () -> Unit> {
            if (caps == null || caps.bassBoostSupported) {
                add {
                    ExpressiveSwitchItem(
                        icon = Icons.Filled.Bolt,
                        title = stringResource(R.string.dts_bass_title),
                        summary = stringResource(R.string.dts_bass_subtitle),
                        checked = uiState.config.bassBoost,
                        enabled = controlsEnabled,
                        onCheckedChange = onToggleBassBoost,
                    )
                }
            }
            if (caps == null || caps.trebleBoostSupported) {
                add {
                    ExpressiveSwitchItem(
                        icon = Icons.Filled.Tune,
                        title = stringResource(R.string.dts_treble_title),
                        summary = stringResource(R.string.dts_treble_subtitle),
                        checked = uiState.config.trebleBoost,
                        enabled = controlsEnabled,
                        onCheckedChange = onToggleTrebleBoost,
                    )
                }
            }
            if (caps == null || caps.dialogBoostSupported) {
                add {
                    ExpressiveSwitchItem(
                        icon = Icons.Filled.RecordVoiceOver,
                        title = stringResource(R.string.dts_dialog_title),
                        summary = stringResource(R.string.dts_dialog_subtitle),
                        checked = uiState.config.dialogBoost,
                        enabled = controlsEnabled,
                        onCheckedChange = onToggleDialogBoost,
                    )
                }
            }
        }
        if (enhancementItems.isNotEmpty()) {
            ExpressiveList(
                title = stringResource(R.string.dts_section_enhancements),
                content = enhancementItems,
            )
        }
    }
}

@Composable
private fun DtsStatusBanner(
    uiState: DtsUiState,
    appSettings: AppSettings,
    routeLabel: String,
    onToggleEnabled: () -> Unit,
    onOpenPresetsTab: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isActive = uiState.effectiveState == DtsEffectiveState.ON
    val statusContainerColor = when (uiState.effectiveState) {
        DtsEffectiveState.ON -> cs.secondaryContainer
        DtsEffectiveState.ERROR, DtsEffectiveState.UNSUPPORTED -> cs.errorContainer
        else -> cs.surfaceContainerHigh
    }
    val statusContentColor = when (uiState.effectiveState) {
        DtsEffectiveState.ON -> cs.onSecondaryContainer
        DtsEffectiveState.ERROR, DtsEffectiveState.UNSUPPORTED -> cs.onErrorContainer
        else -> cs.onSurface
    }
    val telemetryContainerColor = cs.surfaceColorAtElevation(2.dp)

    val statusTitle = when (uiState.effectiveState) {
        DtsEffectiveState.ON -> stringResource(R.string.dts_status_on)
        DtsEffectiveState.BYPASSED_ROUTE -> stringResource(R.string.dts_status_bypassed)
        DtsEffectiveState.UNSUPPORTED -> stringResource(R.string.dts_status_unavailable)
        DtsEffectiveState.ERROR -> stringResource(R.string.dts_status_error)
        else -> stringResource(R.string.dts_status_off)
    }
    val licenseBadge = if (uiState.capabilities?.licenseValid == true) "License Valid" else "Eagle V2"
    val modeName = when (uiState.config.contentMode) {
        DtsContentMode.MUSIC -> stringResource(R.string.dts_mode_music)
        DtsContentMode.MOVIE -> stringResource(R.string.dts_mode_movie)
        DtsContentMode.GAME -> stringResource(R.string.dts_mode_game)
    }
    val stereoName = when (uiState.config.stereoMode) {
        DtsStereoMode.FRONT -> stringResource(R.string.dts_stereo_front)
        DtsStereoMode.WIDE -> stringResource(R.string.dts_stereo_wide)
        DtsStereoMode.TRADITIONAL -> stringResource(R.string.dts_stereo_traditional)
    }

    if (appSettings.isClassicBanner) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                shape = RoundedCornerShape(20.dp),
            ) {
                DtsHeaderBanner(
                    customHeaderUri = appSettings.customHeaderUri,
                    isEngineActive = isActive,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusTileCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    containerColor = statusContainerColor,
                    contentColor = statusContentColor,
                    isActive = isActive,
                    title = statusTitle,
                    subtitle = routeLabel,
                    caption = licenseBadge,
                    onClick = onToggleEnabled,
                )
                TelemetryTileCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    containerColor = telemetryContainerColor,
                    title = modeName,
                    subtitle = "Stereo: $stereoName",
                    caption = if (uiState.activePresetName.isNotEmpty()) {
                        "Preset: ${uiState.activePresetName}"
                    } else if (uiState.config.geqEnabled) {
                        "5-Band EQ Active"
                    } else {
                        "Tap for Presets"
                    },
                    onClick = onOpenPresetsTab,
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TonalCard(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(20.dp),
            ) {
                DtsHeaderBanner(
                    customHeaderUri = appSettings.customHeaderUri,
                    isEngineActive = isActive,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusTileCard(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    containerColor = statusContainerColor,
                    contentColor = statusContentColor,
                    isActive = isActive,
                    title = statusTitle,
                    subtitle = routeLabel,
                    caption = licenseBadge,
                    onClick = onToggleEnabled,
                )
                TelemetryTileCard(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    containerColor = telemetryContainerColor,
                    title = modeName,
                    subtitle = stereoName,
                    caption = if (uiState.activePresetName.isNotEmpty()) {
                        uiState.activePresetName
                    } else if (uiState.config.geqEnabled) {
                        "GEQ On"
                    } else {
                        "Presets"
                    },
                    onClick = onOpenPresetsTab,
                )
            }
        }
    }
}

@Composable
private fun StatusTileCard(
    modifier: Modifier,
    containerColor: Color,
    contentColor: Color,
    isActive: Boolean,
    title: String,
    subtitle: String,
    caption: String,
    onClick: () -> Unit,
) {
    TonalCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        containerColor = containerColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick),
        ) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.12f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(56.dp)
                    .offset(x = 6.dp, y = 6.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Filled.CheckCircle else Icons.Filled.PowerSettingsNew,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TelemetryTileCard(
    modifier: Modifier,
    containerColor: Color,
    title: String,
    subtitle: String,
    caption: String,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    TonalCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        containerColor = containerColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = cs.primary.copy(alpha = 0.10f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(56.dp)
                    .offset(x = 6.dp, y = 6.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsSheetContent(state: DtsUiState) {
    val caps = state.capabilities
    val cs = MaterialTheme.colorScheme
    val isActive = state.effectiveState == DtsEffectiveState.ON
    val statusContainer = when (state.effectiveState) {
        DtsEffectiveState.ON -> cs.secondaryContainer
        DtsEffectiveState.ERROR, DtsEffectiveState.UNSUPPORTED -> cs.errorContainer
        else -> cs.surfaceContainerHigh
    }
    val statusContent = when (state.effectiveState) {
        DtsEffectiveState.ON -> cs.onSecondaryContainer
        DtsEffectiveState.ERROR, DtsEffectiveState.UNSUPPORTED -> cs.onErrorContainer
        else -> cs.onSurface
    }
    val statusTitle = when (state.effectiveState) {
        DtsEffectiveState.ON -> stringResource(R.string.dts_status_on)
        DtsEffectiveState.BYPASSED_ROUTE -> stringResource(R.string.dts_status_bypassed)
        DtsEffectiveState.UNSUPPORTED -> stringResource(R.string.dts_status_unavailable)
        DtsEffectiveState.ERROR -> stringResource(R.string.dts_status_error)
        else -> stringResource(R.string.dts_status_off)
    }
    val routeLabel = when (state.activeRoute) {
        DtsRoute.SPEAKER -> stringResource(R.string.dts_route_speaker)
        DtsRoute.LINE_OUT -> stringResource(R.string.dts_route_wired)
        DtsRoute.BLUETOOTH -> stringResource(R.string.dts_route_bluetooth)
        DtsRoute.USB -> stringResource(R.string.dts_route_usb)
    }
    val licenseValue = when {
        caps == null -> stringResource(R.string.dts_diag_unavailable)
        caps.licenseValid -> stringResource(R.string.dts_diag_valid)
        else -> stringResource(R.string.dts_diag_invalid)
    }
    val onOff = listOf(
        stringResource(R.string.dts_diag_off),
        stringResource(R.string.dts_diag_on),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Troubleshoot,
                contentDescription = null,
                tint = cs.primary,
            )
            Text(
                text = stringResource(R.string.dts_diagnostics_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }

        TonalCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            containerColor = statusContainer,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Filled.CheckCircle else Icons.Filled.PowerSettingsNew,
                    contentDescription = null,
                    tint = statusContent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusContent,
                    )
                    Text(
                        text = "$routeLabel · 0x${state.activeDeviceMask.toString(16)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = statusContent.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .background(
                            color = statusContent.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(50),
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = state.effectiveState.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusContent,
                    )
                }
            }
        }

        ExpressiveList(
            title = stringResource(R.string.dts_diag_section_engine),
            content = listOf(
                {
                    DiagnosticItem(
                        icon = Icons.Filled.DeveloperBoard,
                        label = stringResource(R.string.dts_diag_engine),
                        value = caps?.descriptor?.name ?: stringResource(R.string.dts_diag_none),
                    )
                },
                {
                    DiagnosticItem(
                        icon = Icons.Filled.Fingerprint,
                        label = stringResource(R.string.dts_diag_uuid),
                        value = caps?.descriptor?.implUuid?.toString() ?: "—",
                    )
                },
                {
                    DiagnosticItem(
                        icon = Icons.Filled.Widgets,
                        label = stringResource(R.string.dts_diag_versions),
                        value = caps?.versionsSummary?.ifBlank { "—" } ?: "—",
                    )
                },
                {
                    DiagnosticItem(
                        icon = Icons.Filled.GppGood,
                        label = stringResource(R.string.dts_diag_license),
                        value = licenseValue,
                        valueTint = when {
                            caps == null -> null
                            caps.licenseValid -> cs.primary
                            else -> cs.error
                        },
                    )
                },
            ),
        )

        ExpressiveList(
            title = stringResource(R.string.dts_diag_section_path),
            content = listOf(
                {
                    DiagnosticItem(
                        icon = Icons.Filled.Route,
                        label = stringResource(R.string.dts_diag_route),
                        value = "$routeLabel (0x${state.activeDeviceMask.toString(16)})",
                    )
                },
                {
                    DiagnosticItem(
                        icon = Icons.Filled.Info,
                        label = stringResource(R.string.dts_diag_state),
                        value = state.effectiveState.name,
                    )
                },
            ),
        )

        val rb = state.readback
        ExpressiveList(
            title = stringResource(R.string.dts_diag_section_readback),
            content = if (rb == null) {
                listOf(
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.Tune,
                            label = stringResource(R.string.dts_diag_readback),
                            value = stringResource(R.string.dts_diag_unavailable),
                        )
                    },
                )
            } else {
                listOf(
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.PowerSettingsNew,
                            label = stringResource(R.string.dts_diag_hpx),
                            value = onOff[if (rb.hpxEnabled) 1 else 0],
                        )
                    },
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.RecordVoiceOver,
                            label = stringResource(R.string.dts_diag_bypass),
                            value = onOff[if (rb.bypassEnabled) 1 else 0],
                        )
                    },
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.GraphicEq,
                            label = stringResource(R.string.dts_diag_geq),
                            value = onOff[if (rb.geqEnabled) 1 else 0],
                        )
                    },
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.SurroundSound,
                            label = stringResource(R.string.dts_diag_mode),
                            value = contentModeLabel(rb),
                        )
                    },
                    {
                        DiagnosticItem(
                            icon = Icons.Filled.Tune,
                            label = stringResource(R.string.dts_diag_stereo),
                            value = stereoModeLabel(rb),
                        )
                    },
                )
            },
        )
    }
}

@Composable
private fun DiagnosticItem(
    icon: ImageVector,
    label: String,
    value: String,
    valueTint: Color? = null,
) {
    val cs = MaterialTheme.colorScheme
    ExpressiveListItem(
        headlineContent = {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
        },
        supportingContent = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = valueTint ?: cs.onSurfaceVariant,
            )
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.primary,
            )
        },
    )
}

@Composable
private fun contentModeLabel(rb: DtsRuntimeReadback): String {
    val mode = DtsContentMode.fromNativeId(rb.contentModeId)
    val name = when (mode) {
        DtsContentMode.MUSIC -> stringResource(R.string.dts_mode_music)
        DtsContentMode.MOVIE -> stringResource(R.string.dts_mode_movie)
        DtsContentMode.GAME -> stringResource(R.string.dts_mode_game)
    }
    return "$name (${rb.contentModeId})"
}

@Composable
private fun stereoModeLabel(rb: DtsRuntimeReadback): String {
    val stereo = DtsStereoMode.fromNativeId(rb.stereoModeId)
    val name = when (stereo) {
        DtsStereoMode.FRONT -> stringResource(R.string.dts_stereo_front)
        DtsStereoMode.WIDE -> stringResource(R.string.dts_stereo_wide)
        DtsStereoMode.TRADITIONAL -> stringResource(R.string.dts_stereo_traditional)
    }
    return "$name (${rb.stereoModeId})"
}
