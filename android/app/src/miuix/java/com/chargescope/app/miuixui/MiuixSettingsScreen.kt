package com.chargescope.app.miuixui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chargescope.app.AppPrefs
import com.chargescope.app.AppSettings
import com.chargescope.app.BuildConfig
import com.chargescope.app.LocalIsEn
import com.chargescope.app.fmtClockMin
import com.chargescope.app.tr
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixSettingsScreen(
    prefs: AppPrefs,
    isDark: Boolean,
    onBack: () -> Unit,
    onOpenOnboarding: () -> Unit,
) {
    val ctx = LocalContext.current
    val isEn = LocalIsEn.current
    val scrollBehavior = MiuixScrollBehavior()
    val updateUrl = if (prefs.updateSource == 1) AppSettings.ACTIONS_URL else AppSettings.RELEASES_URL
    val dialogTheme = if (isDark) {
        android.R.style.Theme_DeviceDefault_Dialog_Alert
    } else {
        android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
    }

    val styleItems = if (isEn) {
        listOf("Material 3", "MIUIX Lite", "MIUIX Native")
    } else {
        listOf("Material 3", "MIUIX 轻享（原风味）", "MIUIX 原生（官方组件）")
    }
    val themeItems = if (isEn) {
        listOf("System", "Light", "Dark", "Scheduled")
    } else {
        listOf("跟随系统", "浅色", "深色", "定时切换")
    }
    val fontItems = if (isEn) {
        listOf("Small", "Normal", "Large", "XL")
    } else {
        listOf("小", "标准", "大", "超大")
    }
    val langItems = listOf("中文", "English")
    val updateItems = listOf("GitHub Releases", "GitHub Actions")

    Scaffold(
        topBar = {
            TopAppBar(
                title = tr("软件设置", "App Settings"),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 12.dp),
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = tr("返回", "Back"),
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "style") {
                SmallTitle(text = tr("界面风格与外观", "Appearance"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = tr("界面风格", "UI Style"),
                        summary = tr(
                            "当前使用 100% 官方 Miuix 组件库；也可随时切回 Material 3 或 MIUIX 轻享。",
                            "Currently using 100% official Miuix components; switch to Material 3 or MIUIX Lite anytime.",
                        ),
                        items = styleItems,
                        selectedIndex = prefs.uiStyle.coerceIn(0, 2),
                        onSelectedIndexChange = { idx -> AppSettings.setUiStyle(ctx, idx) },
                    )
                    SwitchPreference(
                        checked = prefs.liquidGlassBar,
                        onCheckedChange = { AppSettings.setLiquidGlassBar(ctx, it) },
                        title = tr("悬浮底部导航栏", "Floating Navigation Bar"),
                        summary = tr("使用 Miuix 官方悬浮胶囊底栏", "Uses official Miuix FloatingNavigationBar"),
                    )
                    OverlayDropdownPreference(
                        title = tr("界面主题", "Theme"),
                        items = themeItems,
                        selectedIndex = prefs.themeMode.coerceIn(0, 3),
                        onSelectedIndexChange = { idx -> AppSettings.setTheme(ctx, idx) },
                    )
                    if (prefs.themeMode == 3) {
                        ArrowPreference(
                            title = tr("深色开始时间", "Dark Start Time"),
                            summary = fmtClockMin(prefs.darkStartMin),
                            onClick = {
                                TimePickerDialog(
                                    ctx,
                                    dialogTheme,
                                    { _, h, m -> AppSettings.setDarkSchedule(ctx, h * 60 + m, prefs.darkEndMin) },
                                    prefs.darkStartMin / 60,
                                    prefs.darkStartMin % 60,
                                    true,
                                ).show()
                            },
                        )
                        ArrowPreference(
                            title = tr("浅色开始时间", "Light Start Time"),
                            summary = fmtClockMin(prefs.darkEndMin),
                            onClick = {
                                TimePickerDialog(
                                    ctx,
                                    dialogTheme,
                                    { _, h, m -> AppSettings.setDarkSchedule(ctx, prefs.darkStartMin, h * 60 + m) },
                                    prefs.darkEndMin / 60,
                                    prefs.darkEndMin % 60,
                                    true,
                                ).show()
                            },
                        )
                    }
                    val dynSupported = Build.VERSION.SDK_INT >= 31
                    SwitchPreference(
                        checked = dynSupported && prefs.dynamicColor,
                        enabled = dynSupported,
                        onCheckedChange = { AppSettings.setDynamicColor(ctx, it) },
                        title = tr("系统动态取色", "Dynamic Color"),
                        summary = if (dynSupported) tr("跟随系统壁纸生成主题强调色", "Adapts accent color from system wallpaper")
                        else tr("需要 Android 12 及以上系统", "Requires Android 12+"),
                    )
                    SwitchPreference(
                        checked = prefs.oledBlack,
                        onCheckedChange = { AppSettings.setOledBlack(ctx, it) },
                        title = tr("OLED 纯黑背景", "OLED Pure Black"),
                        summary = tr("深色模式下将背景设为 #000000", "Pure #000000 background in dark mode"),
                    )
                }
            }

            item(key = "general") {
                SmallTitle(text = tr("通用", "General"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = tr("字体大小", "Font Size"),
                        items = fontItems,
                        selectedIndex = prefs.fontTier.coerceIn(0, 3),
                        onSelectedIndexChange = { idx -> AppSettings.setFontTier(ctx, idx) },
                    )
                    SwitchPreference(
                        checked = prefs.predictiveBack,
                        onCheckedChange = { AppSettings.setPredictiveBack(ctx, it) },
                        title = tr("预测性返回动画", "Predictive Back Animation"),
                        summary = tr("需 Android 14+ 全面屏手势导航", "Requires Android 14+ gesture navigation"),
                    )
                    OverlayDropdownPreference(
                        title = tr("语言 / Language", "Language / 语言"),
                        items = langItems,
                        selectedIndex = if (prefs.lang == "en") 1 else 0,
                        onSelectedIndexChange = { idx -> AppSettings.setLang(ctx, if (idx == 1) "en" else "zh") },
                    )
                }
            }

            item(key = "update_about") {
                SmallTitle(text = tr("更新与关于", "Updates & About"))
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = tr("软件更新源", "Update Source"),
                        items = updateItems,
                        selectedIndex = prefs.updateSource.coerceIn(0, 1),
                        onSelectedIndexChange = { idx -> AppSettings.setUpdateSource(ctx, idx) },
                    )
                    ArrowPreference(
                        title = tr("在浏览器中打开更新源", "Open Update Source in Browser"),
                        summary = updateUrl,
                        onClick = {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl)))
                            } catch (_: Exception) {
                            }
                        },
                    )
                    BasicComponent(
                        title = "充了个电 MIUIX v${BuildConfig.VERSION_NAME}",
                        summary = "${BuildConfig.APPLICATION_ID}\n${AppSettings.REPO_URL}",
                    )
                    ArrowPreference(
                        title = tr("重新查看首次引导与权限", "Reopen Setup Guide & Permissions"),
                        onClick = onOpenOnboarding,
                    )
                }
            }
        }
    }
}
