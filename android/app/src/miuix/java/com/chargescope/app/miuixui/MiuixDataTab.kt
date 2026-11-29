package com.chargescope.app.miuixui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chargescope.app.AppLog
import com.chargescope.app.AppSettings
import com.chargescope.app.Archive
import com.chargescope.app.LocalIsEn
import com.chargescope.app.Prefs
import com.chargescope.app.Recorder
import com.chargescope.app.Report
import com.chargescope.app.RootScanner
import com.chargescope.app.Sampler
import com.chargescope.app.SamplingService
import com.chargescope.app.ShizukuBridge
import com.chargescope.app.exportTimestamp
import com.chargescope.app.exportToAuthorizedTree
import com.chargescope.app.fmtBytes
import com.chargescope.app.hasNotificationPermission
import com.chargescope.app.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val INTERVAL_VALUES = listOf(1000L, 2000L, 5000L)
private val TEMP_VALUES = listOf(40L, 42L, 45L, 50L)
private val MIN_VALUES = listOf(30L, 60L, 120L, 0L)
private val SOC_VALUES = listOf(80L, 90L, 100L, 0L)
private val MB_VALUES = listOf(4L, 8L, 16L)

private fun formatTreeLabel(treeUriStr: String): String = try {
    val docId = DocumentsContract.getTreeDocumentId(Uri.parse(treeUriStr))
    val idx = docId.indexOf(':')
    if (idx >= 0 && idx + 1 < docId.length) docId.substring(idx + 1) else docId
} catch (_: Exception) {
    treeUriStr
}

@Composable
internal fun MiuixDataTab(contentPadding: PaddingValues) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEn = LocalIsEn.current
    val prefs by AppSettings.prefs.collectAsState()
    val rootError by remember { Sampler.state.map { it.rootError }.distinctUntilChanged() }.collectAsState(null)
    val recordedRows by remember { Sampler.state.map { it.recordedRows }.distinctUntilChanged() }.collectAsState(0L)
    val shz by ShizukuBridge.stateFlow.collectAsState()
    val checking by Sampler.probing.collectAsState()
    val privMsg by Sampler.probeMsg.collectAsState()

    var rootProvider by remember { mutableStateOf<RootScanner.Provider?>(null) }
    var interval by remember { mutableStateOf(Prefs.intervalMs(ctx)) }
    var auto by remember { mutableStateOf(Prefs.autoRecord(ctx)) }
    var maxTemp by remember { mutableStateOf(Prefs.long(ctx, Prefs.TEMP, 45L)) }
    var maxMin by remember { mutableStateOf(Prefs.long(ctx, Prefs.MINUTES, 120L)) }
    var stopSoc by remember { mutableStateOf(Prefs.long(ctx, Prefs.SOC, 100L)) }
    var maxMb by remember { mutableStateOf(Prefs.long(ctx, Prefs.FILE_MB, 8L)) }
    var confirmClear by remember { mutableStateOf(false) }
    var diskBytes by remember { mutableLongStateOf(0L) }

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
                val st = ShizukuBridge.refreshState(ctx)
                if (AppSettings.prefs.value.privMode == 2 && st == ShizukuBridge.State.READY && Sampler.probeMsg.value == null) {
                    Sampler.onShizukuAuthorized(ctx)
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(recordedRows) {
        diskBytes = withContext(Dispatchers.IO) {
            Recorder.diskBytes(ctx) + Archive.sizeBytes() + AppLog.sizeBytes()
        }
    }

    val csvOkMsg = tr("CSV 已导出", "CSV exported")
    val csvFailMsg = tr("导出失败（尚无记录？）", "Export failed (no records yet?)")
    val logOkMsg = tr("诊断日志已导出", "Diagnostic log exported")
    val logFailMsg = tr("日志导出失败", "Log export failed")
    val clearedMsg = tr("已清除记录和日志", "Records and logs cleared")

    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.use { out -> Recorder.exportTo(ctx, out) } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            Toast.makeText(ctx, if (ok) csvOkMsg else csvFailMsg, Toast.LENGTH_SHORT).show()
        }
    }
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val text = Report.build(ctx, Sampler.state.value)
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            Toast.makeText(ctx, if (ok) logOkMsg else logFailMsg, Toast.LENGTH_SHORT).show()
        }
    }
    val autoNotifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        auto = true
        Prefs.setAutoRecord(ctx, true)
        SamplingService.send(ctx, SamplingService.ACTION_ARM)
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

    val intervalLabels = if (isEn) listOf("1s", "2s", "5s") else listOf("1 秒", "2 秒", "5 秒")
    val tempLabels = listOf("40 °C", "42 °C", "45 °C", "50 °C")
    val minLabels = if (isEn) listOf("30m", "1h", "2h", "No limit") else listOf("30 分钟", "1 小时", "2 小时", "不限")
    val socLabels = if (isEn) listOf("80%", "90%", "100%", "Any") else listOf("80%", "90%", "100%", "不限")
    val mbLabels = listOf("4 MB", "8 MB", "16 MB")
    val privLabels = if (isEn) listOf("Off", "Root", "Shizuku") else listOf("关闭", "Root", "Shizuku")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "sampling") {
            SmallTitle(text = tr("采样与电池模式", "Sampling & Battery"))
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = tr("采样间隔", "Sampling Interval"),
                    items = intervalLabels,
                    selectedIndex = INTERVAL_VALUES.indexOf(interval).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val v = INTERVAL_VALUES[idx]
                        interval = v
                        Prefs.setIntervalMs(ctx, v)
                    },
                )
                SwitchPreference(
                    checked = auto,
                    onCheckedChange = {
                        if (it && Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission(ctx)) {
                            autoNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            auto = it
                            Prefs.setAutoRecord(ctx, it)
                            SamplingService.send(ctx, if (it) SamplingService.ACTION_ARM else SamplingService.ACTION_DISARM)
                        }
                    },
                    title = tr("自动记录", "Auto Record"),
                    summary = tr(
                        "插入充电器自动开始，拔出自动停止；空闲仅常驻低优先级通知，重启后需打开一次应用恢复。",
                        "Auto-starts on plug-in, stops on unplug. Shows a low-priority idle notification; open once after reboot to re-arm.",
                    ),
                )
                SwitchPreference(
                    checked = prefs.dualCell,
                    onCheckedChange = { Sampler.onDualCellChanged(ctx, it) },
                    title = tr("双电芯设备模式", "Dual-Cell Battery Mode"),
                    summary = tr(
                        "适用于 OPPO / 一加 / realme / iQOO 及部分百瓦快充 2S 串联双电芯机型；不确定可保持关闭。",
                        "For 2S series dual-cell phones; leave off if unsure (auto-prompts when detected).",
                    ),
                )
            }
        }

        item(key = "safety") {
            SmallTitle(text = tr("安全阈值（仅停止采样，绝不干预充电）", "Safety Limits (Stops Recording Only)"))
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = tr("电池温度上限", "Max Battery Temp"),
                    items = tempLabels,
                    selectedIndex = TEMP_VALUES.indexOf(maxTemp).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val v = TEMP_VALUES[idx]
                        maxTemp = v
                        Prefs.setLong(ctx, Prefs.TEMP, v)
                    },
                )
                OverlayDropdownPreference(
                    title = tr("单次最长时长", "Max Session Duration"),
                    items = minLabels,
                    selectedIndex = MIN_VALUES.indexOf(maxMin).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val v = MIN_VALUES[idx]
                        maxMin = v
                        Prefs.setLong(ctx, Prefs.MINUTES, v)
                    },
                )
                OverlayDropdownPreference(
                    title = tr("电量达到后停止", "Stop at SOC"),
                    items = socLabels,
                    selectedIndex = SOC_VALUES.indexOf(stopSoc).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val v = SOC_VALUES[idx]
                        stopSoc = v
                        Prefs.setLong(ctx, Prefs.SOC, v)
                    },
                )
                OverlayDropdownPreference(
                    title = tr("记录文件大小上限（GZIP）", "Max Log Size (GZIP)"),
                    items = mbLabels,
                    selectedIndex = MB_VALUES.indexOf(maxMb).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        val v = MB_VALUES[idx]
                        maxMb = v
                        Prefs.setLong(ctx, Prefs.FILE_MB, v)
                    },
                )
            }
        }

        item(key = "privileged") {
            SmallTitle(text = tr("特权增强（只读，连续失败 3 次自动关闭）", "Privileged Mode (Read-Only)"))
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = tr("特权通道", "Channel"),
                    items = privLabels,
                    selectedIndex = prefs.privMode.coerceIn(0, 2),
                    onSelectedIndexChange = { idx -> Sampler.onPrivModeChanged(ctx, idx) },
                )
                when (prefs.privMode) {
                    1 -> {
                        MiuixKvRow(tr("Root 管理器", "Root Manager"), rootProvider?.label ?: tr("未检测到", "Not detected"))
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            TextButton(
                                text = if (checking) tr("正在检测连接…", "Testing…") else tr("申请并检测 Root 连接", "Request & Test Root"),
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
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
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
                val statusBanner = when {
                    checking -> privMsg ?: tr("正在检测连接…", "Testing connection…")
                    rootError != null -> rootError
                    privMsg != null -> privMsg
                    else -> null
                }
                if (statusBanner != null && prefs.privMode != 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = tr("检测状态", "Probe Status"),
                        summary = statusBanner,
                    )
                }
            }
        }

        item(key = "export") {
            SmallTitle(text = tr("记录与日志", "Records & Logs"))
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixKvRow(tr("已记录样本", "Recorded Rows"), tr("$recordedRows 行", "$recordedRows rows"))
                MiuixKvRow(tr("本机总占用（GZIP）", "Local Storage (GZIP)"), fmtBytes(diskBytes))
                MiuixKvRow(
                    tr("CSV / 日志目录", "CSV / Log Folder"),
                    prefs.exportTreeUri?.let(::formatTreeLabel) ?: tr("每次弹出选择器", "Ask every time"),
                )
                MiuixKvRow(tr("报告图片目录", "Report Images"), tr("相册 Pictures/ChargeScope", "Pictures/ChargeScope"))
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = if (prefs.exportTreeUri != null) tr("更换快捷导出目录（CSV / 日志）", "Change Quick Export Folder")
                    else tr("设置快捷导出目录（CSV / 日志）", "Set Quick Export Folder"),
                    onClick = { treeLauncher.launch(null) },
                )
                if (prefs.exportTreeUri != null) {
                    ArrowPreference(
                        title = tr("清除已授权导出目录", "Clear Export Folder"),
                        onClick = { AppSettings.setExportTreeUri(ctx, null) },
                    )
                }
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = tr("导出 CSV", "Export CSV"),
                            onClick = {
                                val tree = prefs.exportTreeUri
                                if (tree != null) {
                                    scope.launch {
                                        val name = "chargescope-${exportTimestamp()}.csv"
                                        val direct = withContext(Dispatchers.IO) {
                                            exportToAuthorizedTree(ctx, tree, "text/csv", name) { out -> Recorder.exportTo(ctx, out) }
                                        }
                                        if (direct != null) {
                                            Toast.makeText(ctx, if (direct) "$csvOkMsg ($name)" else csvFailMsg, Toast.LENGTH_SHORT).show()
                                        } else {
                                            exportCsv.launch("chargescope.csv")
                                        }
                                    }
                                } else {
                                    exportCsv.launch("chargescope.csv")
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = tr("导出诊断日志", "Export Log"),
                            onClick = {
                                val tree = prefs.exportTreeUri
                                if (tree != null) {
                                    scope.launch {
                                        val name = "chargescope-log-${exportTimestamp()}.txt"
                                        val direct = withContext(Dispatchers.IO) {
                                            exportToAuthorizedTree(ctx, tree, "text/plain", name) { out ->
                                                val text = Report.build(ctx, Sampler.state.value)
                                                out.write(text.toByteArray(Charsets.UTF_8))
                                                true
                                            }
                                        }
                                        if (direct != null) {
                                            Toast.makeText(ctx, if (direct) "$logOkMsg ($name)" else logFailMsg, Toast.LENGTH_SHORT).show()
                                        } else {
                                            exportLog.launch("chargescope-log.txt")
                                        }
                                    }
                                } else {
                                    exportLog.launch("chargescope-log.txt")
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        text = if (confirmClear) tr("再次点击确认清除记录和日志", "Tap again to confirm clear")
                        else tr("清除记录和日志", "Clear Records & Logs"),
                        onClick = {
                            if (confirmClear) {
                                confirmClear = false
                                scope.launch {
                                    val remaining = withContext(Dispatchers.IO) {
                                        Recorder.clear(ctx)
                                        AppLog.clear()
                                        Archive.sizeBytes()
                                    }
                                    diskBytes = remaining
                                    Toast.makeText(ctx, clearedMsg, Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                confirmClear = true
                            }
                        },
                        colors = if (confirmClear) ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error)
                        else ButtonDefaults.textButtonColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
