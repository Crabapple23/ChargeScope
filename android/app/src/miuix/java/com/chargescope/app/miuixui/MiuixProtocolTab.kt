package com.chargescope.app.miuixui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chargescope.app.AppSettings
import com.chargescope.app.LocalIsEn
import com.chargescope.app.ReportImage
import com.chargescope.app.Sampler
import com.chargescope.app.exportTimestamp
import com.chargescope.app.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MiuixProtocolTab(contentPadding: PaddingValues, isDark: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by Sampler.state.collectAsState()
    val prefs by AppSettings.prefs.collectAsState()
    val isEn = LocalIsEn.current
    val a = ui.analysis

    var specsExpanded by remember { mutableStateOf(false) }
    var limitsExpanded by remember { mutableStateOf(false) }

    val okToast = tr("报告图片已导出", "Report image exported")
    val galleryOkToast = tr("已保存到相册 Pictures/ChargeScope", "Saved to Pictures/ChargeScope")
    val failToast = tr("报告图片导出失败", "Failed to export report image")

    val exportImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri)?.use { out ->
                            ReportImage.exportPng(ctx, Sampler.state.value, prefs.dualCell, isDark, out, isEn)
                        } ?: false
                    } catch (_: Exception) {
                        false
                    }
                }
                Toast.makeText(ctx, if (ok) okToast else failToast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val onLongPressExport: () -> Unit = {
        val fileName = "chargescope-report-${exportTimestamp()}.png"
        scope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                ReportImage.saveToGallery(ctx, fileName) { out ->
                    ReportImage.exportPng(ctx, Sampler.state.value, prefs.dualCell, isDark, out, isEn)
                }
            }
            if (savedUri != null) {
                Toast.makeText(ctx, galleryOkToast, Toast.LENGTH_SHORT).show()
            } else {
                exportImageLauncher.launch(fileName)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (a == null) {
            item(key = "waiting") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(title = tr("等待首次采样…", "Waiting for first sample…"))
                }
            }
            return@LazyColumn
        }

        item(key = "conclusion") {
            SmallTitle(text = tr("协议识别结论（长按导出报告图）", "Protocol Analysis (Long-press to export PNG)"))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = {}, onLongClick = onLongPressExport),
                ) {
                    BasicComponent(
                        title = a.headline,
                        summary = tr("状态：${a.status.label}", "Status: ${a.status.name}"),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    MiuixKvRow(tr("驱动报告协议", "Driver Protocol"), a.driver ?: tr("未报告", "Not reported"))
                    MiuixKvRow(tr("预测当前协议", "Predicted Protocol"), a.predicted ?: tr("无法预测", "Unavailable"))
                    a.protocolSpec?.let { spec ->
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = tr("协议规格参考（上限值）", "Protocol Spec Reference (Max)"),
                            summary = spec,
                        )
                    }
                }
            }
        }

        if (a.description.isNotEmpty()) {
            val lines = a.description.lines().filter { it.isNotBlank() }
            item(key = "summary") {
                SmallTitle(text = tr("分析摘要", "Analysis Summary"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    lines.forEachIndexed { idx, raw ->
                        val sep = raw.indexOf('：')
                        val tag = if (sep in 1..6) raw.substring(0, sep) else tr("说明", "Note")
                        val body = if (sep in 1..6) raw.substring(sep + 1).trim() else raw
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(title = tag, summary = body)
                    }
                }
            }
        }

        if (a.candidates.isNotEmpty()) {
            item(key = "candidates") {
                SmallTitle(text = tr("候选协议", "Candidate Protocols"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    a.candidates.forEachIndexed { idx, c ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(title = c.removePrefix("★").trim(), summary = if (c.startsWith("★")) tr("与本机品牌匹配", "Matches device brand") else null)
                    }
                }
            }
        }

        if (a.candidateSpecs.isNotEmpty()) {
            item(key = "candidate_specs") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = tr("候选协议档位参考", "Candidate Tier Specs"),
                        summary = tr("${a.candidateSpecs.size} 项参考规格", "${a.candidateSpecs.size} specs"),
                        onClick = { specsExpanded = !specsExpanded },
                    )
                    if (specsExpanded) {
                        a.candidateSpecs.forEach { line ->
                            val sep = line.indexOf('：')
                            val title = if (sep in 1..28) line.substring(0, sep).trim() else line
                            val detail = if (sep in 1..28) line.substring(sep + 1).trim() else null
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            BasicComponent(title = title, summary = detail)
                        }
                    }
                }
            }
        }

        val sortedEv = a.evidence.sortedByDescending { it.level }
        if (sortedEv.isNotEmpty()) {
            item(key = "evidence") {
                val l4Count = sortedEv.count { it.level == 4 }
                SmallTitle(
                    text = if (l4Count > 0) tr("识别证据（L4×$l4Count · 共 ${sortedEv.size} 条）", "Evidence (L4×$l4Count · ${sortedEv.size} total)")
                    else tr("识别证据（共 ${sortedEv.size} 条）", "Evidence (${sortedEv.size} total)"),
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    sortedEv.forEachIndexed { idx, ev ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = "L${ev.level}",
                            summary = ev.text,
                            endActions = {
                                Text(
                                    text = when (ev.level) {
                                        4 -> tr("驱动", "Driver")
                                        3 -> tr("电参", "Input")
                                        2 -> tr("功率", "Power")
                                        else -> tr("品牌", "Brand")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (ev.level >= 3) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            },
                        )
                    }
                }
            }
        }

        if (a.limitations.isNotEmpty()) {
            item(key = "limits") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = tr("当前环境局限性", "Limitations"),
                        summary = tr("${a.limitations.size} 条说明", "${a.limitations.size} notes"),
                        onClick = { limitsExpanded = !limitsExpanded },
                    )
                    if (limitsExpanded) {
                        a.limitations.forEach { lim ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            BasicComponent(title = lim)
                        }
                    }
                }
            }
        }
    }
}
