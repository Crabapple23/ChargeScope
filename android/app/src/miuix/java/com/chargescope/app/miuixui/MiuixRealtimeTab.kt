package com.chargescope.app.miuixui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chargescope.app.Analyzer
import com.chargescope.app.AppSettings
import com.chargescope.app.LocalIsEn
import com.chargescope.app.Sampler
import com.chargescope.app.SamplingService
import com.chargescope.app.Series
import com.chargescope.app.fmt
import com.chargescope.app.fmtDuration
import com.chargescope.app.hasNotificationPermission
import com.chargescope.app.healthText
import com.chargescope.app.pluggedText
import com.chargescope.app.statusText
import com.chargescope.app.tr
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val GRID_FRACTIONS = floatArrayOf(0f, 0.5f, 1f)
private val NICE_STEPS = floatArrayOf(5f, 10f, 20f, 30f, 50f, 70f, 100f, 150f, 200f, 300f)

@Composable
internal fun MiuixRealtimeTab(contentPadding: PaddingValues, isDark: Boolean) {
    val ui by Sampler.state.collectAsState()
    val prefs by AppSettings.prefs.collectAsState()
    val ctx = LocalContext.current
    val isEn = LocalIsEn.current
    val s = ui.latest
    val dual = prefs.dualCell
    var detailsExpanded by remember { mutableStateOf(false) }

    val etaText = Analyzer.estimateChargeTimeRemainingMs(s, ui.metrics)?.let { (ms, fromSys) ->
        val dur = fmtDuration(ms, isEn)
        if (fromSys) dur else dur + tr("（速率估算）", " (est.)")
    }
    val hText = healthText(s?.health, isEn)
    val driverSoh = s?.let { Analyzer.driverSohPct(it) }
    val cycles = s?.let { Analyzer.batteryCycleCount(it) }
    val healthDisplay = buildList {
        if (hText != null) add(hText)
        if (driverSoh != null) add("$driverSoh%")
        if (cycles != null) add(tr("${cycles}次循环", "$cycles cycles"))
    }.joinToString(" · ").ifEmpty { null }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        SamplingService.send(ctx, null)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "battery") {
            SmallTitle(
                text = if (dual) tr("电池与充电状态 · 双电芯", "Battery & Charging · Dual-Cell")
                else tr("电池与充电状态", "Battery & Charging"),
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixKvRow(tr("电量", "Level"), s?.levelPct?.let { "$it %" })
                MiuixKvRow(tr("状态", "Status"), statusText(s?.status, isEn))
                MiuixKvRow(tr("电池侧功率（估算）", "Battery Power (Est.)"), fmt(ui.batteryPowerW, "W"))
                MiuixKvRow(tr("温度", "Temperature"), fmt(s?.tempDeci?.let { it / 10.0 }, "°C", 1))
                MiuixKvRow(tr("健康", "Health"), healthDisplay)
                MiuixKvRow(tr("预计充满时间", "Est. Time to Full"), etaText)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = if (detailsExpanded) tr("收起详细电气与容量参数", "Hide Electrical & Capacity Details")
                    else tr("展开更多电气与容量参数", "More Electrical & Capacity Details"),
                    onClick = { detailsExpanded = !detailsExpanded },
                )
                if (detailsExpanded) {
                    MiuixKvRow(tr("连接方式", "Plugged"), s?.let { pluggedText(it.plugged, isEn) })
                    MiuixKvRow(tr("电池端电压", "Battery Voltage"), fmt(s?.voltageMv?.let { it / 1000.0 }, "V"))
                    MiuixKvRow(tr("电池电流（绝对值）", "Battery Current"), fmt(ui.batteryCurrentMa, "mA", 0))
                    MiuixKvRow(tr("输入侧功率（需特权）", "Input Power (Privileged)"), fmt(ui.inputPowerW, "W"))
                    Analyzer.efficiencyPct(ui.batteryPowerW, ui.inputPowerW)?.let { eff ->
                        MiuixKvRow(tr("估算转换效率", "Est. Efficiency"), "%.1f %%".format(eff))
                    }
                    MiuixKvRow(tr("估算健康", "Est. Health"), s?.let { Analyzer.calculatedHealthPct(it, dual) }?.let { "$it %" })
                    MiuixKvRow(tr("电池设计容量", "Design Capacity"), s?.let { Analyzer.designCapacityMah(it, dual) }?.let { "$it mAh" })
                    MiuixKvRow(tr("电池可用上限容量", "Usable Capacity"), s?.let { Analyzer.usableCapacityMah(it, dual) }?.let { "$it mAh" })
                }
            }
        }

        item(key = "chart") {
            SmallTitle(text = tr("功率曲线", "Power Chart"))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixPowerChart(ui.series, isDark)
                }
            }
        }

        ui.metrics?.let { m ->
            item(key = "stats") {
                SmallTitle(
                    text = tr(
                        "统计（最近 ${m.count} 个样本，约 ${"%.0f".format(m.durationMs / 1000.0)} 秒）",
                        "Stats (${m.count} samples, ~${"%.0f".format(m.durationMs / 1000.0)}s)",
                    ),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    MiuixKvRow(tr("电量变化速率", "SOC Rate"), fmt(m.socRatePerMin, tr("%/分钟", "%/min")))
                    MiuixKvRow(tr("平均功率（电池侧）", "Avg Power (Bat)"), fmt(m.avgPowerMw?.div(1000.0), "W"))
                    MiuixKvRow(tr("峰值功率（电池侧）", "Peak Power (Bat)"), fmt(m.peakPowerMw?.div(1000.0), "W"))
                    MiuixKvRow(tr("平均温度", "Avg Temp"), fmt(m.avgTempDeci?.div(10.0), "°C", 1))
                }
            }
        }

        ui.notice?.let { n ->
            item(key = "notice") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(title = tr("提示", "Notice"), summary = n)
                }
            }
        }

        item(key = "record_btn") {
            TextButton(
                text = if (ui.recording) tr("停止记录（已写入 ${ui.recordedRows} 行）", "Stop Recording (${ui.recordedRows} rows)")
                else tr("开始后台记录", "Start Background Recording"),
                onClick = {
                    if (ui.recording) {
                        SamplingService.send(ctx, SamplingService.ACTION_STOP_REC)
                    } else if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission(ctx)) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        SamplingService.send(ctx, null)
                    }
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun MiuixKvRow(label: String, value: String?) {
    BasicComponent(
        title = label,
        endActions = {
            Text(
                text = value ?: "—",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
            )
        },
    )
}

private fun niceMax(v: Float): Float {
    for (s in NICE_STEPS) if (v <= s) return s
    return (kotlin.math.ceil(v / 100f) * 100f)
}

/**
 * Custom Canvas visualization for live battery/input power curves.
 * Official Miuix does not provide a line-chart widget; this Canvas is intentionally scoped strictly to charting.
 */
@Composable
private fun MiuixPowerChart(series: Series, isDark: Boolean) {
    val batColor = if (isDark) Color(0xFF4FC3F7) else Color(0xFF1976D2)
    val inColor = if (isDark) Color(0xFFFFB74D) else Color(0xFFEF6C00)
    val grid = MiuixTheme.colorScheme.dividerLine
    val subColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    if (series.validCount < 2) {
        Text(
            text = tr("等待数据…（至少需要 2 个采样点）", "Waiting for data… (at least 2 samples needed)"),
            color = subColor,
            fontSize = 13.sp,
        )
        return
    }

    val maxV = niceMax(series.maxW)
    val density = LocalDensity.current
    val stroke = remember(density) {
        Stroke(width = with(density) { 2.2.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val batPath = remember { Path() }
    val inPath = remember { Path() }

    Row(Modifier.fillMaxWidth().height(150.dp)) {
        Column(
            Modifier.fillMaxHeight().padding(end = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text("%.0f W".format(maxV), fontSize = 11.sp, color = subColor)
            Text("%.0f W".format(maxV / 2), fontSize = 11.sp, color = subColor)
            Text("0 W", fontSize = 11.sp, color = subColor)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            for (f in GRID_FRACTIONS) {
                val y = if (f == 1f) size.height - 1f else size.height * f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
            }
            fun drawSeries(vals: FloatArray, path: Path, color: Color) {
                val n = vals.size
                if (n < 2) return
                path.reset()
                var started = false
                val denom = (n - 1).toFloat()
                for (i in 0 until n) {
                    val v = vals[i]
                    if (v.isNaN()) {
                        started = false
                    } else {
                        val x = size.width * i / denom
                        val y = size.height * (1f - (v / maxV).coerceIn(0f, 1f))
                        if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
                    }
                }
                drawPath(path, color, style = stroke)
            }
            drawSeries(series.batteryW, batPath, batColor)
            if (series.hasInput) drawSeries(series.inputW, inPath, inColor)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(tr("← ${series.spanSec} 秒前", "← ${series.spanSec}s ago"), fontSize = 11.sp, color = subColor)
        Text(tr("现在", "Now"), fontSize = 11.sp, color = subColor)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(9.dp).background(batColor, CircleShape))
            Text(tr("电池侧功率（估算）", "Battery Power (Est.)"), fontSize = 12.sp, color = subColor)
        }
        if (series.hasInput) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(9.dp).background(inColor, CircleShape))
                Text(tr("输入侧功率", "Input Power"), fontSize = 12.sp, color = subColor)
            }
        }
    }
}
