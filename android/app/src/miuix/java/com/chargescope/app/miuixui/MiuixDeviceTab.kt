package com.chargescope.app.miuixui

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chargescope.app.LocalIsEn
import com.chargescope.app.RootNode
import com.chargescope.app.Sampler
import com.chargescope.app.tr
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun isNodeOffline(n: RootNode): Boolean =
    n.props["online"] == "0" || n.props["present"] == "0"

private fun nodePriority(n: RootNode): Int {
    if (isNodeOffline(n)) return 8
    val name = n.name.lowercase()
    return when {
        name == "usb" -> 0
        name == "battery" -> 1
        name == "bms" -> 2
        name == "typec" -> 3
        name == "health" -> 4
        name == "dumpsys" -> 5
        name.startsWith("qcom") || name.startsWith("xm_") || name.startsWith("oplus") ||
            name.startsWith("bq") || name.startsWith("sc") || name.startsWith("ucsi") -> 6
        else -> 7
    }
}

private fun nodeSummary(n: RootNode, isEn: Boolean): String {
    val cnt = if (isEn) "${n.props.size} fields" else "${n.props.size} 项"
    if (isNodeOffline(n)) return if (isEn) "Offline · $cnt" else "离线 · $cnt"
    val tag = when (n.name.lowercase()) {
        "usb" -> n.props["real_type"] ?: n.props["type"]
        "battery", "bms" -> n.props["capacity"]?.let { "$it%" } ?: n.props["status"]
        "health" -> n.props["soh"]?.let { "SOH $it%" }
            ?: n.props["cycle_count"]?.let { if (isEn) "$it cyc" else "${it}次" }
        "dumpsys" -> n.props["max_charging_voltage"]?.toLongOrNull()?.let { "%.1fV".format(it / 1e6) }
        else -> n.props["type"]?.takeIf { it != "Unknown" }
    }
    return if (!tag.isNullOrBlank()) "$tag · $cnt" else cnt
}

@Composable
internal fun MiuixDeviceTab(contentPadding: PaddingValues) {
    val ctx = LocalContext.current
    val isEn = LocalIsEn.current
    val ui by Sampler.state.collectAsState()
    val deepScanning by Sampler.deepScanning.collectAsState()
    val deepScan by Sampler.deepScan.collectAsState()
    var inspectingNode by remember { mutableStateOf<RootNode?>(null) }
    var showDeepScanDialog by remember { mutableStateOf(false) }

    val screenInfo = remember(ctx) {
        val dm = ctx.resources.displayMetrics
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            dm.widthPixels to dm.heightPixels
        }
        val hz = if (Build.VERSION.SDK_INT >= 30) {
            try { ctx.display?.refreshRate } catch (_: Exception) { null }
        } else {
            @Suppress("DEPRECATION") wm.defaultDisplay?.refreshRate
        }
        "${w}×${h} · ${dm.densityDpi} dpi" + (hz?.let { " · %.0f Hz".format(it) } ?: "")
    }
    val kernelInfo = remember {
        val ver = System.getProperty("os.version")
        val abi = Build.SUPPORTED_ABIS.firstOrNull()
        when {
            !ver.isNullOrBlank() && abi != null -> "$ver ($abi)"
            !ver.isNullOrBlank() -> ver
            else -> null
        }
    }

    val nodes = ui.latest?.rootNodes.orEmpty()
    val sortedNodes = remember(nodes) {
        nodes.sortedWith(compareBy<RootNode> { nodePriority(it) }.thenBy { it.name.lowercase() })
    }
    val totalProps = remember(nodes) { nodes.sumOf { it.props.size } }

    OverlayDialog(
        show = inspectingNode != null,
        title = inspectingNode?.name ?: "",
        onDismissRequest = { inspectingNode = null },
    ) {
        inspectingNode?.let { node ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                node.props.entries.forEachIndexed { idx, (k, v) ->
                    if (idx > 0) HorizontalDivider()
                    BasicComponent(
                        title = k,
                        summary = v,
                        insideMargin = PaddingValues(vertical = 8.dp),
                    )
                }
            }
            TextButton(
                text = tr("关闭", "Close"),
                onClick = { inspectingNode = null },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }

    OverlayDialog(
        show = showDeepScanDialog && deepScan != null,
        title = tr("深度扫描结果", "Deep Scan Output"),
        onDismissRequest = { showDeepScanDialog = false },
    ) {
        val report = deepScan.orEmpty()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = report.take(4000) + if (report.length > 4000) "\n\n" + tr("（已截断，完整内容请导出诊断日志）", "(Truncated; export diagnostic log for full output)") else "",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        TextButton(
            text = tr("关闭", "Close"),
            onClick = { showDeepScanDialog = false },
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "device_info") {
            SmallTitle(text = tr("设备信息", "Device Info"))
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixKvRow(tr("品牌", "Brand"), if (Build.BRAND.equals(Build.MANUFACTURER, true)) Build.BRAND else "${Build.BRAND} (${Build.MANUFACTURER})")
                MiuixKvRow(tr("型号", "Model"), Build.MODEL)
                MiuixKvRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                MiuixKvRow("SoC", if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null)
                MiuixKvRow(tr("屏幕", "Display"), screenInfo)
                MiuixKvRow(tr("内核", "Kernel"), kernelInfo)
            }
        }

        item(key = "deep_scan") {
            SmallTitle(text = tr("特权通道与深度扫描（只读）", "Privileged Channel & Deep Scan"))
            Card(modifier = Modifier.fillMaxWidth()) {
                if (nodes.isEmpty()) {
                    BasicComponent(
                        title = tr("当前已读节点", "Active Nodes"),
                        summary = ui.rootError ?: tr("未启用（在“数据”页开启 Root 或 Shizuku）", "Disabled (enable Root or Shizuku in Data tab)"),
                    )
                } else {
                    MiuixKvRow(
                        tr("当前已读节点", "Active Nodes"),
                        tr("${nodes.size} 个节点 · $totalProps 项属性", "${nodes.size} nodes · $totalProps fields"),
                    )
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = if (deepScanning) tr("深度扫描中…", "Deep Scanning…") else tr("一键深度扫描（全量充电节点）", "Deep Scan All Charging Nodes"),
                        enabled = !deepScanning,
                        onClick = { Sampler.startDeepScan(ctx) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                deepScan?.let { report ->
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = tr("查看深度扫描结果", "View Deep Scan Output"),
                        summary = tr("${report.lines().size} 行（导出诊断日志时自动附带）", "${report.lines().size} lines (auto-included in diagnostic log)"),
                        onClick = { showDeepScanDialog = true },
                    )
                }
            }
        }

        if (sortedNodes.isNotEmpty()) {
            item(key = "nodes") {
                SmallTitle(text = tr("已读节点明细（点击下方各节点查看属性）", "Node Details (Tap any node below)"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    sortedNodes.forEachIndexed { idx, n ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ArrowPreference(
                            title = n.name,
                            summary = nodeSummary(n, isEn),
                            onClick = { inspectingNode = n },
                        )
                    }
                }
            }
        }
    }
}
