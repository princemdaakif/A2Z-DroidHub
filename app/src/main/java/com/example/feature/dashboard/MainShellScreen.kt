package com.example.feature.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.store.StoreScreen
import com.example.feature.store.StoreViewModel
import com.example.feature.tools.ToolCategory

private enum class MainShellTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_tab_home"),
    TOOLS("Tools", Icons.Rounded.Build, Icons.Outlined.Build, "nav_tab_tools"),
    STORE("App Store", Icons.Rounded.Apps, Icons.Outlined.Apps, "nav_tab_store"),
    DEVICE("Device", Icons.Rounded.Devices, Icons.Outlined.Devices, "nav_tab_device")
}

/**
 * Clean 4-Tab Material 3 dark shell (Home, Tools, App Store, Device).
 * Uses NavigationBar respecting WindowInsets.navigationBars on phones and adapts to
 * NavigationRail on wide tablets/foldables.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainShellScreen(
    dashboardViewModel: DashboardViewModel,
    onOpenDeviceInfo: () -> Unit,
    onOpenApps: (updateAllNow: Boolean) -> Unit,
    onOpenAppDetail: (String) -> Unit,
    onOpenUpdateLog: () -> Unit,
    onOpenChargeGuard: () -> Unit,
    onOpenAccuracyCheck: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenClone: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCategory: (ToolCategory) -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onOpenRoute: (String) -> Unit,
    showFirstRunRestore: Boolean = false,
    onRestoreBackupClick: () -> Unit = {},
    onDismissRestorePrompt: () -> Unit = {},
    selfUpdateCandidate: com.example.feature.selfupdate.SelfUpdateCandidate? = null,
    selfUpdateStage: com.example.feature.selfupdate.SelfUpdateStage = com.example.feature.selfupdate.SelfUpdateStage.IDLE,
    selfUpdateSnoozed: Boolean = false,
    onOpenSelfUpdate: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val dashState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    val activeTab = MainShellTab.entries[selectedTabIndex.coerceIn(0, MainShellTab.entries.lastIndex)]

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
    ) {
        val useNavigationRail = maxWidth >= 720.dp

        if (useNavigationRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = ObsidianPalette.NavBarBg,
                    contentColor = ObsidianPalette.TextPrimary,
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
                        )
                        .statusBarsPadding()
                ) {
                    MainShellTab.entries.forEachIndexed { index, tab ->
                        val selected = index == selectedTabIndex
                        NavigationRailItem(
                            selected = selected,
                            onClick = { selectedTabIndex = index },
                            icon = {
                                NavTabIcon(
                                    tab = tab,
                                    selected = selected,
                                    updatesCount = if (tab == MainShellTab.STORE) dashState.updatesCount else 0
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = ObsidianPalette.NavSelected,
                                selectedTextColor = ObsidianPalette.NavSelected,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = ObsidianPalette.TextSecondary,
                                unselectedTextColor = ObsidianPalette.TextSecondary
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
                        .imePadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    ShellTabContent(
                        activeTab = activeTab,
                        dashboardViewModel = dashboardViewModel,
                        onSwitchTab = { selectedTabIndex = it.ordinal },
                        onOpenApps = onOpenApps,
                        onOpenAppDetail = onOpenAppDetail,
                        onOpenUpdateLog = onOpenUpdateLog,
                        onOpenChargeGuard = onOpenChargeGuard,
                        onOpenAccuracyCheck = onOpenAccuracyCheck,
                        onOpenTransfer = onOpenTransfer,
                        onOpenClone = onOpenClone,
                        onOpenAutomation = onOpenAutomation,
                        onOpenWidgets = onOpenWidgets,
                        onOpenSettings = onOpenSettings,
                        onOpenCategory = onOpenCategory,
                        onOpenTool = onOpenTool,
                        onOpenRoute = onOpenRoute,
                        showFirstRunRestore = showFirstRunRestore,
                        onRestoreBackupClick = onRestoreBackupClick,
                        onDismissRestorePrompt = onDismissRestorePrompt,
                        selfUpdateCandidate = selfUpdateCandidate,
                        selfUpdateStage = selfUpdateStage,
                        selfUpdateSnoozed = selfUpdateSnoozed,
                        onOpenSelfUpdate = onOpenSelfUpdate,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    )
                }
            }
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = ObsidianPalette.Background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(thickness = 0.5.dp, color = ObsidianPalette.InsetDivider)
                        NavigationBar(
                            containerColor = ObsidianPalette.NavBarBg,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars,
                            modifier = Modifier.testTag("main_bottom_nav_bar")
                        ) {
                            MainShellTab.entries.forEachIndexed { index, tab ->
                                val selected = index == selectedTabIndex
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTabIndex = index },
                                    icon = {
                                        NavTabIcon(
                                            tab = tab,
                                            selected = selected,
                                            updatesCount = if (tab == MainShellTab.STORE) dashState.updatesCount else 0
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                fontSize = 11.5.sp
                                            ),
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = ObsidianPalette.NavSelected,
                                        selectedTextColor = ObsidianPalette.NavSelected,
                                        indicatorColor = Color.Transparent,
                                        unselectedIconColor = ObsidianPalette.TextSecondary,
                                        unselectedTextColor = ObsidianPalette.TextSecondary
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    ShellTabContent(
                        activeTab = activeTab,
                        dashboardViewModel = dashboardViewModel,
                        onSwitchTab = { selectedTabIndex = it.ordinal },
                        onOpenApps = onOpenApps,
                        onOpenAppDetail = onOpenAppDetail,
                        onOpenUpdateLog = onOpenUpdateLog,
                        onOpenChargeGuard = onOpenChargeGuard,
                        onOpenAccuracyCheck = onOpenAccuracyCheck,
                        onOpenTransfer = onOpenTransfer,
                        onOpenClone = onOpenClone,
                        onOpenAutomation = onOpenAutomation,
                        onOpenWidgets = onOpenWidgets,
                        onOpenSettings = onOpenSettings,
                        onOpenCategory = onOpenCategory,
                        onOpenTool = onOpenTool,
                        onOpenRoute = onOpenRoute,
                        showFirstRunRestore = showFirstRunRestore,
                        onRestoreBackupClick = onRestoreBackupClick,
                        onDismissRestorePrompt = onDismissRestorePrompt,
                        selfUpdateCandidate = selfUpdateCandidate,
                        selfUpdateStage = selfUpdateStage,
                        selfUpdateSnoozed = selfUpdateSnoozed,
                        onOpenSelfUpdate = onOpenSelfUpdate,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun NavTabIcon(
    tab: MainShellTab,
    selected: Boolean,
    updatesCount: Int
) {
    val iconVec = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (updatesCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = ObsidianPalette.CatApps,
                    contentColor = ObsidianPalette.Background
                ) {
                    Text(
                        text = if (updatesCount > 9) "9+" else updatesCount.toString(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        ) {
            Icon(
                imageVector = iconVec,
                contentDescription = tab.label,
                modifier = Modifier.size(22.dp)
            )
        }
    } else {
        Icon(
            imageVector = iconVec,
            contentDescription = tab.label,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ShellTabContent(
    activeTab: MainShellTab,
    dashboardViewModel: DashboardViewModel,
    onSwitchTab: (MainShellTab) -> Unit,
    onOpenApps: (updateAllNow: Boolean) -> Unit,
    onOpenAppDetail: (String) -> Unit,
    onOpenUpdateLog: () -> Unit,
    onOpenChargeGuard: () -> Unit,
    onOpenAccuracyCheck: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenClone: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCategory: (ToolCategory) -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onOpenRoute: (String) -> Unit,
    showFirstRunRestore: Boolean,
    onRestoreBackupClick: () -> Unit,
    onDismissRestorePrompt: () -> Unit,
    selfUpdateCandidate: com.example.feature.selfupdate.SelfUpdateCandidate?,
    selfUpdateStage: com.example.feature.selfupdate.SelfUpdateStage,
    selfUpdateSnoozed: Boolean,
    onOpenSelfUpdate: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier
) {
    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    saveableStateHolder.SaveableStateProvider(key = activeTab.name) {
        when (activeTab) {
            MainShellTab.HOME -> {
                DashboardScreen(
                    viewModel = dashboardViewModel,
                    onOpenDeviceInfo = { onSwitchTab(MainShellTab.DEVICE) },
                    onOpenApps = { updateAll ->
                        if (updateAll) onOpenApps(true) else onSwitchTab(MainShellTab.STORE)
                    },
                    onOpenTransfer = onOpenTransfer,
                    onOpenClone = onOpenClone,
                    onOpenAutomation = onOpenAutomation,
                    onOpenWidgets = onOpenWidgets,
                    onOpenSettings = onOpenSettings,
                    onOpenCategory = onOpenCategory,
                    onOpenTool = onOpenTool,
                    onOpenRoute = onOpenRoute,
                    onOpenAllToolsTab = { onSwitchTab(MainShellTab.TOOLS) },
                    inBottomNavShell = true,
                    isTabActive = activeTab == MainShellTab.HOME,
                    showFirstRunRestore = showFirstRunRestore,
                    onRestoreBackupClick = onRestoreBackupClick,
                    onDismissRestorePrompt = onDismissRestorePrompt,
                    selfUpdateCandidate = selfUpdateCandidate,
                    selfUpdateStage = selfUpdateStage,
                    selfUpdateSnoozed = selfUpdateSnoozed,
                    onOpenSelfUpdate = onOpenSelfUpdate,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = modifier
                )
            }

            MainShellTab.TOOLS -> {
                ToolsDirectoryScreen(
                    viewModel = dashboardViewModel,
                    onOpenTool = onOpenTool,
                    modifier = modifier
                )
            }

            MainShellTab.STORE -> {
                val storeViewModel: StoreViewModel = hiltViewModel()
                StoreScreen(
                    viewModel = storeViewModel,
                    showBackButton = false,
                    onBack = { onSwitchTab(MainShellTab.HOME) },
                    onOpenAppDetail = onOpenAppDetail,
                    onOpenUpdateLog = onOpenUpdateLog,
                    modifier = modifier
                )
            }

            MainShellTab.DEVICE -> {
                val homeViewModel: HomeViewModel = hiltViewModel()
                HomeScreen(
                    viewModel = homeViewModel,
                    onOpenChargeGuard = onOpenChargeGuard,
                    onOpenAccuracyCheck = onOpenAccuracyCheck,
                    onOpenSettings = onOpenSettings,
                    showCompactHeader = true,
                    isTabActive = activeTab == MainShellTab.DEVICE,
                    modifier = modifier
                        .fillMaxSize()
                        .background(ObsidianPalette.Background)
                        .statusBarsPadding()
                )
            }
        }
    }
}
