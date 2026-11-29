package com.chargescope.app.miuixui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chargescope.app.AppSettings
import com.chargescope.app.LocalIsEn
import com.chargescope.app.Prefs
import com.chargescope.app.RootScanner
import com.chargescope.app.Sampler
import com.chargescope.app.ShizukuBridge
import com.chargescope.app.hasLegacyStoragePermission
import com.chargescope.app.hasNotificationPermission
import com.chargescope.app.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun MiuixOnboardingScreen(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val appPrefs by AppSettings.prefs.collectAsState()
    val isEn = LocalIsEn.current

    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 4

    var notifGranted by remember { mutableStateOf(hasNotificationPermission(ctx)) }
    var storageGranted by remember { mutableStateOf(hasLegacyStoragePermission(ctx)) }
    var rootProvider by remember { mutableStateOf<RootScanner.Provider?>(null) }
    val shz by ShizukuBridge.stateFlow.collectAsState()
    val checking by Sampler.probing.collectAsState()
    val probeMsg by Sampler.probeMsg.collectAsState()

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted || hasNotificationPermission(ctx)
    }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        storageGranted = granted || hasLegacyStoragePermission(ctx)
    }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            AppSettings.setExportTreeUri(ctx, uri.toString())
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            rootProvider = RootScanner.detectProvider(ctx)
            ShizukuBridge.refreshState(ctx)
        }
    }
    DisposableEffect(ctx) {
        val lifecycle = (ctx as? ComponentActivity)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = hasNotificationPermission(ctx)
                storageGranted = hasLegacyStoragePermission(ctx)
                val st = ShizukuBridge.refreshState(ctx)
                if (AppSettings.prefs.value.privMode == 2 && st == ShizukuBridge.State.READY && Sampler.probeMsg.value == null) {
                    Sampler.onShizukuAuthorized(ctx)
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    val titles = listOf(
        tr("欢迎使用「充了个电」", "Welcome to ChargeScope"),
        tr("基础权限设置", "Basic Permissions"),
        tr("特权增强（可选）", "Privileged Mode (Optional)"),
        tr("电池模式与确认", "Battery Mode & Summary"),
    )

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "${titles[step]} (${step + 1}/$totalSteps)",
                actions = {
                    if (step > 0) {
                        TextButton(
                            text = tr("跳过", "Skip"),
                            onClick = onFinish,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (step > 0) {
                    TextButton(
                        text = tr("上一步", "Back"),
                        onClick = { step-- },
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(
                    text = when (step) {
                        0 -> tr("同意并继续", "Agree & Continue")
                        totalSteps - 1 -> tr("完成并进入", "Get Started")
                        else -> tr("下一步", "Next")
                    },
                    onClick = { if (step < totalSteps - 1) step++ else onFinish() },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(if (step > 0) 1.4f else 1f),
                )
            }
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (step) {
                0 -> {
                    item(key = "principles") {
                        SmallTitle(text = tr("使用须知", "Principles"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            BasicComponent(
                                title = tr("纯本地离线", "100% Offline"),
                                summary = tr("无联网权限，所有记录与日志仅存于本机，导出不含设备标识。", "No internet permission. All data stays locally."),
                            )
                            BasicComponent(
                                title = tr("只读不干预充电", "Read-Only Monitoring"),
                                summary = tr("仅读取充电参数；安全阈值只停止后台采样，绝不控制充电。", "Never alters charging. Safety limits only stop recording."),
                            )
                            BasicComponent(
                                title = tr("证据优先、缺失不伪装", "Evidence First"),
                                summary = tr("读不到的数值显示“—”；仅内核明确报告协议名时才标记“确认”。", "Missing values show '—'. Protocols confirm only via driver report."),
                            )
                        }
                    }
                    item(key = "style_pick") {
                        SmallTitle(text = tr("界面风格", "UI Style"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            OverlayDropdownPreference(
                                title = tr("界面风格", "UI Style"),
                                items = if (isEn) listOf("Material 3", "MIUIX Lite", "MIUIX Native")
                                else listOf("Material 3", "MIUIX 轻享（原风味）", "MIUIX 原生（官方组件）"),
                                selectedIndex = appPrefs.uiStyle.coerceIn(0, 2),
                                onSelectedIndexChange = { idx -> AppSettings.setUiStyle(ctx, idx) },
                            )
                            SwitchPreference(
                                checked = appPrefs.liquidGlassBar,
                                onCheckedChange = { AppSettings.setLiquidGlassBar(ctx, it) },
                                title = tr("悬浮底部导航栏", "Floating Navigation Bar"),
                                summary = tr("使用 Miuix 官方悬浮胶囊底栏", "Uses official Miuix FloatingNavigationBar"),
                            )
                        }
                    }
                }
                1 -> {
                    item(key = "perms") {
                        SmallTitle(text = tr("可选权限", "Optional Permissions"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            val needsNotif = Build.VERSION.SDK_INT >= 33
                            ArrowPreference(
                                title = tr("通知权限", "Notifications"),
                                summary = if (!needsNotif || notifGranted) tr("已就绪", "Ready")
                                else tr("未授权 · 用于后台采样通知与安全阈值提醒", "Not granted · For recording & safety alerts"),
                                onClick = {
                                    if (needsNotif && !notifGranted) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else if (needsNotif) {
                                        try {
                                            ctx.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                    putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                                },
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                },
                            )
                            val isScoped = Build.VERSION.SDK_INT >= 30
                            ArrowPreference(
                                title = tr("存储与导出", "Storage & Export"),
                                summary = when {
                                    isScoped && appPrefs.exportTreeUri != null -> tr("已设 CSV/日志快捷目录 · 图片默认存相册", "Quick folder set · Images save to Gallery")
                                    isScoped -> tr("分区存储就绪 · 点此可选设 CSV/日志快捷目录", "Scoped storage ready · Tap to pick quick folder")
                                    storageGranted -> tr("已授权", "Granted")
                                    else -> tr("未授权 · 点此申请存储权限", "Tap to grant storage permission")
                                },
                                onClick = {
                                    if (isScoped) treeLauncher.launch(null)
                                    else if (!storageGranted) storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                },
                            )
                        }
                    }
                }
                2 -> {
                    item(key = "priv") {
                        SmallTitle(text = tr("只读特权通道", "Read-Only Privileged Channel"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            OverlayDropdownPreference(
                                title = tr("特权方式", "Channel"),
                                items = if (isEn) listOf("Off", "Root", "Shizuku") else listOf("暂不启用", "Root", "Shizuku"),
                                selectedIndex = appPrefs.privMode.coerceIn(0, 2),
                                onSelectedIndexChange = { idx -> Sampler.onPrivModeChanged(ctx, idx) },
                            )
                            when (appPrefs.privMode) {
                                1 -> {
                                    MiuixKvRow(tr("Root 管理器", "Root Manager"), rootProvider?.label ?: tr("未检测到", "Not detected"))
                                    Column(Modifier.padding(16.dp)) {
                                        TextButton(
                                            text = if (checking) tr("正在检测 Root…", "Probing Root…") else tr("申请并检测 Root 连接", "Request & Test Root"),
                                            enabled = !checking,
                                            onClick = { Sampler.startProbe(ctx, 1) },
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                2 -> {
                                    BasicComponent(
                                        title = tr("Shizuku 状态", "Shizuku Status"),
                                        summary = shz.display(isEn) + "\n" + tr(
                                            "授权后将自动尝试连接；若未自动刷新，请手动点击「检测连接」。",
                                            "Auto-connects after granting; tap Test manually if it doesn't refresh.",
                                        ),
                                    )
                                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (shz != ShizukuBridge.State.READY) {
                                            TextButton(
                                                text = tr("申请授权", "Authorize"),
                                                enabled = !checking && shz == ShizukuBridge.State.NO_PERMISSION,
                                                onClick = { ShizukuBridge.requestPermission(ctx) },
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        TextButton(
                                            text = if (checking) tr("检测中…", "Testing…") else tr("检测连接", "Test Connection"),
                                            enabled = !checking,
                                            onClick = { Sampler.startProbe(ctx, 2) },
                                            colors = if (shz == ShizukuBridge.State.READY) ButtonDefaults.textButtonColorsPrimary()
                                            else ButtonDefaults.textButtonColors(),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            probeMsg?.let { msg ->
                                BasicComponent(title = tr("检测结果", "Probe Result"), summary = msg)
                            }
                        }
                    }
                }
                else -> {
                    item(key = "battery_summary") {
                        SmallTitle(text = tr("电池模式", "Battery Mode"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                checked = appPrefs.dualCell,
                                onCheckedChange = { Sampler.onDualCellChanged(ctx, it) },
                                title = tr("双电芯设备模式", "Dual-Cell Battery Mode"),
                                summary = tr(
                                    "仅串联双电芯机型需要开启；不确定可保持关闭，软件检测到双电芯特征会自动询问。",
                                    "For 2S series dual-cell phones; leave off if unsure.",
                                ),
                            )
                        }
                    }
                    item(key = "summary") {
                        SmallTitle(text = tr("当前配置一览", "Setup Summary"))
                        Card(modifier = Modifier.fillMaxWidth()) {
                            MiuixKvRow(tr("界面风格", "UI Style"), tr("MIUIX 原生（官方组件）", "MIUIX Native"))
                            MiuixKvRow(tr("通知权限", "Notifications"), if (notifGranted) tr("已就绪", "Ready") else tr("按需申请", "On Demand"))
                            MiuixKvRow(
                                tr("特权通道", "Privileged Mode"),
                                when (appPrefs.privMode) {
                                    1 -> "Root"
                                    2 -> "Shizuku"
                                    else -> tr("关闭（公开 API）", "Off")
                                },
                            )
                            MiuixKvRow(tr("电池模式", "Battery Mode"), if (appPrefs.dualCell) tr("双电芯", "Dual-Cell") else tr("单电芯（默认）", "Single-Cell"))
                        }
                    }
                }
            }
        }
    }
}
