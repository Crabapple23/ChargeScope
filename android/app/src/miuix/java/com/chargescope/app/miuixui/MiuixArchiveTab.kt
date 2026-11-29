package com.chargescope.app.miuixui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chargescope.app.AppLog
import com.chargescope.app.Archive
import com.chargescope.app.ArchiveEntry
import com.chargescope.app.LocalIsEn
import com.chargescope.app.ReportImage
import com.chargescope.app.Sampler
import com.chargescope.app.exportTimestamp
import com.chargescope.app.fmt
import com.chargescope.app.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MiuixArchiveTab(contentPadding: PaddingValues, isDark: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by Archive.items.collectAsState()
    val isEn = LocalIsEn.current
    val reversed = remember(items) { items.asReversed() }

    var confirmClear by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ArchiveEntry?>(null) }
    var draft by remember { mutableStateOf("") }
    var confirmDeleteOne by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<ArchiveEntry?>(null) }

    val archivedToast = tr("已增加当前状态为存档", "Saved current state to archive")
    val noDataToast = tr("暂无采样数据，无法存档", "No sample yet")
    val deletedToast = tr("已删除该条存档", "Archive entry deleted")
    val okToast = tr("报告图片已导出", "Report image exported")
    val galleryOkToast = tr("已保存到相册 Pictures/ChargeScope", "Saved to Pictures/ChargeScope")
    val failToast = tr("报告图片导出失败", "Failed to export report image")
    val shareTitle = tr("分享协议报告图片", "Share Report Image")

    val exportImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val entry = pendingExport
        pendingExport = null
        if (uri != null && entry != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri)?.use { out ->
                            ReportImage.exportArchivePng(entry, isDark, out, isEn)
                        } ?: false
                    } catch (_: Exception) {
                        false
                    }
                }
                Toast.makeText(ctx, if (ok) okToast else failToast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val startExportImage: (ArchiveEntry, Boolean) -> Unit = { entry, shareAfter ->
        val fileName = "chargescope-archive-${exportTimestamp()}.png"
        scope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                ReportImage.saveToGallery(ctx, fileName) { out ->
                    ReportImage.exportArchivePng(entry, isDark, out, isEn)
                }
            }
            if (savedUri != null) {
                Toast.makeText(ctx, galleryOkToast, Toast.LENGTH_SHORT).show()
                if (shareAfter) ReportImage.shareImage(ctx, savedUri, shareTitle)
            } else {
                pendingExport = entry
                exportImageLauncher.launch(fileName)
            }
        }
    }

    OverlayDialog(
        show = editing != null,
        title = tr("管理存档", "Manage Archive"),
        onDismissRequest = {
            editing = null
            confirmDeleteOne = false
        },
    ) {
        editing?.let { target ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = tr("备注（例如：原装 120W 头 + 6A 线）", "Note (e.g., OEM 120W brick + 6A cable)"),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = tr("保存图片", "Save Image"),
                        onClick = {
                            val trimmed = draft.trim()
                            val snapshot = target.copy(note = trimmed)
                            editing = null
                            confirmDeleteOne = false
                            if (trimmed != target.note) {
                                scope.launch(Dispatchers.IO) { Archive.updateNote(target.wallMs, trimmed) }
                            }
                            startExportImage(snapshot, false)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = tr("保存并分享", "Save & Share"),
                        onClick = {
                            val trimmed = draft.trim()
                            val snapshot = target.copy(note = trimmed)
                            editing = null
                            confirmDeleteOne = false
                            if (trimmed != target.note) {
                                scope.launch(Dispatchers.IO) { Archive.updateNote(target.wallMs, trimmed) }
                            }
                            startExportImage(snapshot, true)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(
                    text = if (confirmDeleteOne) tr("再次点击确认删除此存档", "Tap again to confirm delete")
                    else tr("删除此存档", "Delete This Entry"),
                    onClick = {
                        if (confirmDeleteOne) {
                            editing = null
                            confirmDeleteOne = false
                            scope.launch {
                                val removed = withContext(Dispatchers.IO) {
                                    val ok = Archive.delete(target.wallMs)
                                    if (ok) AppLog.i("已删除一条识别存档")
                                    ok
                                }
                                if (removed) Toast.makeText(ctx, deletedToast, Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            confirmDeleteOne = true
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = tr("取消", "Cancel"),
                        onClick = {
                            editing = null
                            confirmDeleteOne = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = tr("保存备注", "Save Note"),
                        onClick = {
                            val text = draft
                            editing = null
                            confirmDeleteOne = false
                            scope.launch(Dispatchers.IO) { Archive.updateNote(target.wallMs, text) }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            SmallTitle(text = tr("协议识别存档（${items.size} 条，仅保存在本机）", "Protocol Archive (${items.size}, local only)"))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicComponent(
                        title = tr("自动与手动存档", "Auto & Manual Archive"),
                        summary = tr(
                            "识别结果变化自动存档，拔电写入峰值；长按任意存档可编辑备注、保存/分享图片或删除。",
                            "Auto-saves on protocol changes and updates peaks on unplug. Long-press any item to edit note, export/share image, or delete.",
                        ),
                        insideMargin = PaddingValues(0.dp),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = if (confirmClear) tr("确认清除全部", "Confirm Clear") else tr("清除存档", "Clear All"),
                            onClick = {
                                if (confirmClear) {
                                    confirmClear = false
                                    scope.launch(Dispatchers.IO) {
                                        Archive.clear()
                                        AppLog.i("已清除识别存档")
                                    }
                                } else {
                                    confirmClear = true
                                }
                            },
                            colors = if (confirmClear) ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error)
                            else ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = tr("增加当前为存档", "Save Current"),
                            onClick = {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) { Sampler.archiveNow(ctx) }
                                    Toast.makeText(ctx, if (ok) archivedToast else noDataToast, Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (reversed.isEmpty()) {
            item(key = "empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(title = tr("暂无存档", "No archives yet"))
                }
            }
        } else {
            itemsIndexed(reversed, key = { idx, e -> "${e.wallMs}_$idx" }) { _, e ->
                var expanded by remember(e.wallMs, items.size) { mutableStateOf(items.size <= 1) }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { expanded = !expanded },
                                onLongClick = {
                                    editing = e
                                    draft = e.note
                                    confirmDeleteOne = false
                                },
                            ),
                    ) {
                        BasicComponent(
                            title = e.note.ifEmpty { e.headline },
                            summary = "${AppLog.time(e.wallMs)} · ${e.status}" + if (e.note.isNotEmpty()) "\n${e.headline}" else "",
                        )
                        if (expanded) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            MiuixKvRow(tr("设备", "Device"), e.device)
                            MiuixKvRow(tr("电量", "Level"), e.levelPct?.let { "$it %" })
                            MiuixKvRow(tr("输入电压峰值", "Peak Input Voltage"), fmt(e.maxVinV, "V", 1))
                            MiuixKvRow(tr("输入功率峰值", "Peak Input Power"), fmt(e.maxInputW, "W", 1))
                            MiuixKvRow(tr("电池侧功率峰值", "Peak Battery Power"), fmt(e.maxBatteryW, "W", 1))
                            if (e.description.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                BasicComponent(title = tr("分析摘要", "Summary"), summary = e.description)
                            }
                            if (e.specText.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                BasicComponent(title = tr("档位说明", "Tier Specs"), summary = e.specText)
                            }
                            if (e.evidence.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                BasicComponent(
                                    title = tr("关键证据（${e.evidence.size} 条）", "Evidence (${e.evidence.size})"),
                                    summary = e.evidence.joinToString("\n"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
