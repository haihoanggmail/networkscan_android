package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.AppInfo
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AssetsScreen
import com.example.ui.screens.CamerasScreen
import com.example.ui.screens.CompareScreen
import com.example.ui.screens.DeviceInspectionSheet
import com.example.ui.screens.LanScanScreen
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SavedWifiScreen
import com.example.ui.screens.SecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.TopologyScreen
import com.example.ui.screens.WanScanScreen
import com.example.ui.screens.WifiProScreen
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.HachihiTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.NavTab
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HachihiTheme {
                HachihiApp()
            }
        }
    }
}

private fun tabIcon(tab: NavTab) = when (tab) {
    NavTab.Overview -> Icons.Filled.Dashboard
    NavTab.LanScan -> Icons.Filled.Radar
    NavTab.Topology -> Icons.Filled.AccountTree
    NavTab.Cameras -> Icons.Filled.CameraAlt
    NavTab.Assets -> Icons.Filled.Inventory2
    NavTab.Security -> Icons.Filled.Security
    NavTab.Compare -> Icons.Filled.CompareArrows
    NavTab.WanScan -> Icons.Filled.Public
    NavTab.Monitor -> Icons.Filled.NetworkPing
    NavTab.WifiPro -> Icons.Filled.Wifi
    NavTab.SpeedTest -> Icons.Filled.Speed
    NavTab.SavedWifi -> Icons.Filled.Key
    NavTab.Settings -> Icons.Filled.Settings
    NavTab.About -> Icons.Filled.Info
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HachihiApp(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: NavTab.Overview.route
    val currentTab = NavTab.entries.firstOrNull { it.route == currentRoute } ?: NavTab.Overview
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCommandPalette by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.dismissNotificationRationaleAndProceed(grantedOrSkipped = true)
    }

    LaunchedEffect(Unit) {
        vm.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun navigateTo(tab: NavTab) {
        navController.navigate(tab.route) {
            popUpTo(NavTab.Overview.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        scope.launch { drawerState.close() }
    }

    val lang = state.settings.language
    val primaryMobileTabs = listOf(NavTab.Overview, NavTab.LanScan, NavTab.Topology, NavTab.WifiPro, NavTab.SpeedTest)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(HachihiColors.Bg)) {
        val isExpanded = maxWidth >= 840.dp

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !isExpanded,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = HachihiColors.Deep) {
                    DrawerMenuContent(
                        currentTab = currentTab,
                        onSelect = ::navigateTo
                    )
                }
            }
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = HachihiColors.Deep,
                        contentColor = HachihiColors.TextSub,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        val scroll = rememberScrollState()
                        Column(
                            modifier = Modifier.verticalScroll(scroll),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            NavTab.entries.forEach { tab ->
                                val title = stringResource(tab.titleRes)
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { navigateTo(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = title) },
                                    label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                Scaffold(
                    containerColor = HachihiColors.Bg,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = HachihiColors.Deep,
                                titleContentColor = HachihiColors.TextMain
                            ),
                            navigationIcon = {
                                if (!isExpanded) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_drawer_button")
                                    ) {
                                        Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                                    }
                                }
                            },
                            title = {
                                val tabTitle = stringResource(currentTab.titleRes)
                                val statusIp = state.netContext.localIp.ifBlank { stringResource(R.string.status_offline) }
                                Column {
                                    Text(tabTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(R.string.app_subtitle_fmt, AppInfo.VERSION, statusIp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HachihiColors.Accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                LanguageTogglePill(
                                    lang = lang,
                                    onToggle = { vm.setLanguage(if (lang == "en") "vi" else "en") }
                                )
                                IconButton(
                                    onClick = { showCommandPalette = true },
                                    modifier = Modifier.testTag("command_palette_button")
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cd_quick_commands))
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (!isExpanded) {
                            NavigationBar(containerColor = HachihiColors.Deep) {
                                primaryMobileTabs.forEach { tab ->
                                    val tabTitle = stringResource(tab.titleRes)
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = { navigateTo(tab) },
                                        icon = { Icon(tabIcon(tab), contentDescription = tabTitle) },
                                        label = {
                                            Text(
                                                tabTitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        NavHost(
                            navController = navController,
                            startDestination = NavTab.Overview.route
                        ) {
                            composable(NavTab.Overview.route) {
                                OverviewScreen(
                                    state = state,
                                    onNavigate = ::navigateTo,
                                    onQuickScanLan = { vm.startLanScan() },
                                    onQuickSpeedTest = { vm.toggleSpeedTest() },
                                    onExportSurvey = { vm.exportSurveyHtml(context) },
                                    onCopyText = vm::copyToClipboard,
                                    onClearAlerts = vm::clearAlerts
                                )
                            }
                            composable(NavTab.LanScan.route) {
                                LanScanScreen(
                                    state = state,
                                    onRangeChange = vm::setScanRange,
                                    onModeChange = vm::setScanMode,
                                    onIncludeArpChange = vm::setIncludeArpOffline,
                                    onStartOrStopScan = { vm.startLanScan() },
                                    onExportCsv = { vm.exportLanCsv(context) },
                                    onSetBaseline = vm::setCurrentAsBaseline,
                                    onDeviceClick = vm::inspectDevice,
                                    onWakeOnLan = vm::sendWakeOnLan,
                                    onSaveNote = vm::updateDeviceNote,
                                    onApproveBaseline = vm::approveDeviceToBaseline,
                                    onOpenWeb = vm::openUrl,
                                    onPingHost = vm::pingInspectedHost,
                                    onCopyText = vm::copyToClipboard
                                )
                            }
                            composable(NavTab.Topology.route) {
                                TopologyScreen(
                                    state = state,
                                    onDeviceClick = vm::inspectDevice,
                                    onRefreshHops = { vm.refreshUpstreamHops(force = true) },
                                    onSelectPrimaryRouter = vm::setManualPrimaryRouter
                                )
                            }
                            composable(NavTab.Cameras.route) {
                                CamerasScreen(state = state, onScanCameras = vm::scanCameras, onOpenWeb = vm::openUrl)
                            }
                            composable(NavTab.Assets.route) {
                                AssetsScreen(
                                    state = state,
                                    onSaveAsset = vm::updateAsset,
                                    onExportAssetsCsv = { vm.exportAssetsCsv(context) }
                                )
                            }
                            composable(NavTab.Security.route) {
                                SecurityScreen(
                                    state = state,
                                    onSetBaseline = vm::setCurrentAsBaseline,
                                    onClearBaseline = vm::clearCurrentBaseline,
                                    onApproveDevice = vm::approveDeviceToBaseline
                                )
                            }
                            composable(NavTab.Compare.route) {
                                CompareScreen(
                                    state = state,
                                    onCompare = vm::compareSnapshots,
                                    onExportCompareHtml = { vm.exportCompareHtml(context) }
                                )
                            }
                            composable(NavTab.WanScan.route) {
                                WanScanScreen(
                                    state = state,
                                    onTargetChange = vm::setWanTarget,
                                    onRangeModeChange = vm::setWanRangeMode,
                                    onCustomPortsChange = vm::setWanCustomPorts,
                                    onStartOrStopScan = vm::startWanScan,
                                    onExportCsv = { vm.exportWanCsv(context) }
                                )
                            }
                            composable(NavTab.Monitor.route) {
                                MonitorScreen(
                                    state = state,
                                    onTargetIpChange = vm::setMonitorTargetIp,
                                    onToggleMonitor = vm::toggleMonitor
                                )
                            }
                            composable(NavTab.WifiPro.route) {
                                WifiProScreen(
                                    state = state,
                                    onRefreshWifi = { vm.refreshNetworkAndWifi(true) },
                                    onLiveTick = { vm.refreshNetworkAndWifi(false) },
                                    onTogglePause = vm::setWifiPollingPaused,
                                    onCycleInterval = vm::setWifiPollingIntervalSec,
                                    onCycleWeakThreshold = vm::setWifiWeakThresholdDbm,
                                    onClearHistory = vm::clearWifiHistory,
                                    onExportWifiCsv = { vm.exportWifiCsv(context) },
                                    onQuickSaveAp = { ap ->
                                        vm.upsertWifiNote(
                                            ssid = ap.ssid,
                                            security = ap.security,
                                            band = ap.band,
                                            note = "${ap.bssid} · CH ${ap.channel}",
                                            encryption = ap.encryption.ifBlank { if (ap.security.equals("Open", true)) "None" else "AES (CCMP)" }
                                        )
                                    }
                                )
                            }
                            composable(NavTab.SpeedTest.route) {
                                SpeedTestScreen(
                                    state = state,
                                    onToggleSpeedTest = vm::toggleSpeedTest,
                                    onExportSpeedCsv = { vm.exportSpeedCsv(context) }
                                )
                            }
                            composable(NavTab.SavedWifi.route) {
                                SavedWifiScreen(
                                    state = state,
                                    onRefreshSavedWifi = { vm.refreshSavedWifi(showFeedback = true) },
                                    onUpsertNote = vm::upsertWifiNote,
                                    onDeleteNote = vm::deleteWifiNote,
                                    onCopyPassword = { ssid, pwd -> vm.copyToClipboard(ssid, pwd, isSensitive = true) },
                                    onExportSavedWifiCsv = { includePwd -> vm.exportSavedWifiCsv(context, includePwd) }
                                )
                            }
                            composable(NavTab.Settings.route) {
                                SettingsScreen(
                                    state = state,
                                    onLanguageSwitch = vm::setLanguage,
                                    onSaveSettings = vm::updateSettings,
                                    onTestAlerts = vm::testAlertChannels,
                                    onSendAdminReport = vm::sendAdminSummaryReport,
                                    onTriggerOuiUpdate = { vm.triggerOuiUpdate(allowMetered = false) },
                                    onCheckAppUpdate = { vm.checkAppUpdate(manual = true) }
                                )
                            }
                            composable(NavTab.About.route) {
                                AboutScreen(onOpenUrl = vm::openUrl)
                            }
                        }
                    }
                }
            }
        }
    }

    state.inspectedDevice?.let { dev ->
        DeviceInspectionSheet(
            device = dev,
            sslInfo = state.inspectedSsl,
            snmpInfo = state.inspectedSnmp,
            isLoading = state.isInspectingDevice,
            hasBaseline = state.baselineDiff.hasBaseline,
            onDismiss = vm::dismissInspectDevice,
            onWakeOnLan = vm::sendWakeOnLan,
            onSaveNote = vm::updateDeviceNote,
            onApproveBaseline = vm::approveDeviceToBaseline,
            onOpenWeb = vm::openUrl,
            pingSummary = state.inspectedPing,
            onPingHost = vm::pingInspectedHost,
            onCopyText = vm::copyToClipboard
        )
    }

    if (showCommandPalette) {
        BackHandler { showCommandPalette = false }
        CommandPaletteDialog(
            onDismiss = { showCommandPalette = false },
            onSelectTab = { tab ->
                showCommandPalette = false
                navigateTo(tab)
            },
            onRunLanScan = {
                showCommandPalette = false
                vm.startLanScan()
                navigateTo(NavTab.LanScan)
            },
            onRunSpeedTest = {
                showCommandPalette = false
                vm.toggleSpeedTest()
                navigateTo(NavTab.SpeedTest)
            },
            onSetBaseline = {
                showCommandPalette = false
                vm.setCurrentAsBaseline()
            },
            onExportSurvey = {
                showCommandPalette = false
                vm.exportSurveyHtml(context)
            }
        )
    }

    // 1. Authorized use first-launch disclaimer
    if (!state.settings.hasAcceptedDisclaimer) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.disclaimer_title)) },
            text = { Text(stringResource(R.string.disclaimer_body), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = vm::acceptDisclaimer, modifier = Modifier.testTag("accept_disclaimer_button")) {
                    Text(stringResource(R.string.action_understand))
                }
            }
        )
    }

    // 2. Android 13+ POST_NOTIFICATIONS rationale dialog
    if (state.showNotificationRationale) {
        AlertDialog(
            onDismissRequest = { vm.dismissNotificationRationaleAndProceed(true) },
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.notif_rationale_title)) },
            text = { Text(stringResource(R.string.notif_rationale_body), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.dismissNotificationRationaleAndProceed(true)
                    }
                }) {
                    Text(stringResource(R.string.action_grant_permission))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissNotificationRationaleAndProceed(true) }) {
                    Text(stringResource(R.string.action_skip))
                }
            }
        )
    }

    // 3. Large IP range (> /22) confirmation dialog
    state.pendingLargeRange?.let { prompt ->
        AlertDialog(
            onDismissRequest = vm::dismissLargeRangePrompt,
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.confirm_large_range_title)) },
            text = {
                Text(
                    stringResource(R.string.confirm_large_range_body, prompt.displayRange, prompt.hostCount, prompt.estimatedTime),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = vm::confirmLargeRangeScan, modifier = Modifier.testTag("confirm_large_range_button")) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissLargeRangePrompt) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // 4. Metered network OUI update confirmation
    if (state.showMeteredOuiConfirm) {
        AlertDialog(
            onDismissRequest = vm::dismissMeteredOuiDialog,
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.oui_metered_title)) },
            text = { Text(stringResource(R.string.oui_metered_body), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = { vm.triggerOuiUpdate(allowMetered = true) }) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissMeteredOuiDialog) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // 5. GitHub Release Update Found (opens release page in browser per Google Play Creator policy)
    state.appUpdateResult?.let { upd ->
        AlertDialog(
            onDismissRequest = vm::dismissAppUpdateDialog,
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.app_update_found_title, upd.latestVersion)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.app_update_found_body, AppInfo.VERSION, upd.latestVersion),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (upd.releaseNotes.isNotBlank()) {
                        Text(upd.releaseNotes.take(400), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.openUrl(upd.releaseUrl)
                        vm.dismissAppUpdateDialog()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Success, contentColor = HachihiColors.Deep)
                ) {
                    Text(stringResource(R.string.app_update_open_release))
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissAppUpdateDialog) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun LanguageTogglePill(
    lang: String,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(999.dp),
        color = HachihiColors.Panel,
        border = BorderStroke(1.dp, HachihiColors.BorderLight),
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(vertical = 4.dp)
            .testTag("lang_toggle_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "VI",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (lang != "en") FontWeight.Bold else FontWeight.Normal,
                color = if (lang != "en") HachihiColors.Accent else HachihiColors.TextMuted
            )
            Text("|", style = MaterialTheme.typography.labelSmall, color = HachihiColors.BorderLight)
            Text(
                "EN",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (lang == "en") FontWeight.Bold else FontWeight.Normal,
                color = if (lang == "en") HachihiColors.Accent else HachihiColors.TextMuted
            )
        }
    }
}

@Composable
private fun DrawerMenuContent(
    currentTab: NavTab,
    onSelect: (NavTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp, horizontal = 12.dp)
    ) {
        Text(
            stringResource(R.string.app_brand_title),
            style = MaterialTheme.typography.titleLarge,
            color = HachihiColors.Accent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Text(
            AppInfo.FULL_LABEL,
            style = MaterialTheme.typography.labelSmall,
            color = HachihiColors.TextMuted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(10.dp))

        val groups = NavTab.entries.groupBy { it.groupRes }
        groups.forEach { (groupRes, tabs) ->
            Text(
                stringResource(groupRes),
                style = MaterialTheme.typography.labelSmall,
                color = HachihiColors.TextMuted,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            tabs.forEach { tab ->
                val title = stringResource(tab.titleRes)
                NavigationDrawerItem(
                    label = { Text(title) },
                    selected = currentTab == tab,
                    onClick = { onSelect(tab) },
                    icon = { Icon(tabIcon(tab), contentDescription = title) },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = HachihiColors.Primary.copy(alpha = 0.28f),
                        selectedIconColor = HachihiColors.Accent,
                        selectedTextColor = HachihiColors.TextMain,
                        unselectedIconColor = HachihiColors.TextMuted,
                        unselectedTextColor = HachihiColors.TextSub
                    ),
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun CommandPaletteDialog(
    onDismiss: () -> Unit,
    onSelectTab: (NavTab) -> Unit,
    onRunLanScan: () -> Unit,
    onRunSpeedTest: () -> Unit,
    onSetBaseline: () -> Unit,
    onExportSurvey: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    data class Cmd(val id: String, val label: String, val sub: String, val action: () -> Unit)

    val scanLabel = stringResource(R.string.cmd_scan_lan_now)
    val scanSub = stringResource(R.string.cmd_scan_lan_sub)
    val speedLabel = stringResource(R.string.cmd_speed_now)
    val speedSub = stringResource(R.string.cmd_speed_sub)
    val baseLabel = stringResource(R.string.cmd_set_baseline)
    val baseSub = stringResource(R.string.cmd_set_baseline_sub)
    val expLabel = stringResource(R.string.cmd_export_survey)
    val expSub = stringResource(R.string.cmd_export_survey_sub)

    val navCommands = NavTab.entries.map { tab ->
        val title = stringResource(tab.titleRes)
        val grp = stringResource(tab.groupRes)
        Cmd("nav_${tab.route}", stringResource(R.string.cmd_go_to, title), grp) { onSelectTab(tab) }
    }

    val commands = listOf(
        Cmd("run_lan", scanLabel, scanSub, onRunLanScan),
        Cmd("run_speed", speedLabel, speedSub, onRunSpeedTest),
        Cmd("set_base", baseLabel, baseSub, onSetBaseline),
        Cmd("exp_survey", expLabel, expSub, onExportSurvey)
    ) + navCommands

    val filtered = commands.filter { query.isBlank() || it.label.contains(query, true) || it.sub.contains(query, true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HachihiColors.Panel,
        title = { Text(stringResource(R.string.cmd_palette_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.cmd_palette_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.id }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(onClick = c.action)
                                .padding(vertical = 4.dp, horizontal = 4.dp)
                                .background(HachihiColors.Deep, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(c.label, style = MaterialTheme.typography.bodyMedium, color = HachihiColors.TextMain, fontWeight = FontWeight.Medium)
                                Text(c.sub, style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}
