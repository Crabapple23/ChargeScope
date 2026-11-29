package com.chargescope.app.miuixui

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chargescope.app.Analyzer
import com.chargescope.app.AppSettings
import com.chargescope.app.LocalIsEn
import com.chargescope.app.Prefs
import com.chargescope.app.Sampler
import com.chargescope.app.SamplingService
import com.chargescope.app.hasNotificationPermission
import com.chargescope.app.isDarkBySchedule
import com.chargescope.app.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import java.time.LocalTime
import kotlin.coroutines.cancellation.CancellationException

private data class MiuixTabDef(val zh: String, val en: String, val icon: ImageVector)

private fun miuixTabs(): List<MiuixTabDef> = listOf(
    MiuixTabDef("实时", "Live", MiuixIcons.Refresh),
    MiuixTabDef("协议", "Protocol", MiuixIcons.Info),
    MiuixTabDef("存档", "Archive", MiuixIcons.ListView),
    MiuixTabDef("数据", "Data", MiuixIcons.Tune),
    MiuixTabDef("设备", "Device", MiuixIcons.Phone),
)

private fun resolveMiuixColors(ctx: Context, dark: Boolean, dynamicColor: Boolean, oledBlack: Boolean): Colors {
    val accent = if (dynamicColor && Build.VERSION.SDK_INT >= 31) {
        try {
            val resId = if (dark) android.R.color.system_accent1_300 else android.R.color.system_accent1_600
            Color(ctx.getColor(resId))
        } catch (_: Exception) {
            null
        }
    } else null

    return if (dark) {
        val base = if (accent != null) darkColorScheme(primary = accent) else darkColorScheme()
        if (oledBlack) {
            darkColorScheme(
                primary = base.primary,
                onPrimary = base.onPrimary,
                background = Color.Black,
                surface = Color.Black,
                surfaceContainer = Color(0xFF141416),
            )
        } else {
            base
        }
    } else {
        if (accent != null) lightColorScheme(primary = accent) else lightColorScheme()
    }
}

@Composable
internal fun MiuixApp() {
    val prefs by AppSettings.prefs.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var showOnboarding by remember { mutableStateOf(!Prefs.onboardingDone(ctx)) }
    var dualCellPrompted by remember { mutableStateOf(Prefs.dualCellPrompted(ctx)) }
    val dualCellReason by remember {
        Sampler.state.map { Analyzer.detectDualCellReason(it.latest) }.distinctUntilChanged()
    }.collectAsState(null)
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backEdge by remember { mutableIntStateOf(0) }
    var lastProtocolTapMs by remember { mutableLongStateOf(0L) }

    var nowMin by remember { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    DisposableEffect(ctx, prefs.themeMode) {
        val lifecycle = (ctx as? ComponentActivity)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && prefs.themeMode == 3) {
                val t = LocalTime.now()
                nowMin = t.hour * 60 + t.minute
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(prefs.themeMode) {
        if (prefs.themeMode == 3) {
            while (isActive) {
                val t = LocalTime.now()
                nowMin = t.hour * 60 + t.minute
                delay(((60 - t.second).coerceAtLeast(1) * 1000L))
            }
        }
    }

    val dark = when (prefs.themeMode) {
        1 -> false
        2 -> true
        3 -> isDarkBySchedule(nowMin, prefs.darkStartMin, prefs.darkEndMin)
        else -> isSystemInDarkTheme()
    }
    val colors = remember(dark, prefs.dynamicColor, prefs.oledBlack) {
        resolveMiuixColors(ctx, dark, prefs.dynamicColor, prefs.oledBlack)
    }

    val view = LocalView.current
    SideEffect {
        (ctx as? ComponentActivity)?.window?.let { w ->
            @Suppress("DEPRECATION")
            w.statusBarColor = colors.surface.toArgb()
            @Suppress("DEPRECATION")
            w.navigationBarColor = colors.surface.toArgb()
            val ctl = WindowCompat.getInsetsController(w, view)
            ctl.isAppearanceLightStatusBars = !dark
            ctl.isAppearanceLightNavigationBars = !dark
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, prefs.fontTier) {
        Density(baseDensity.density, baseDensity.fontScale * prefs.fontMultiplier)
    }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalIsEn provides prefs.isEn,
    ) {
        MiuixTheme(colors = colors) {
            BackHandler(enabled = showOnboarding) {}
            BackHandler(enabled = !showOnboarding && showSettings && !prefs.predictiveBack) { showSettings = false }
            PredictiveBackHandler(enabled = !showOnboarding && showSettings && prefs.predictiveBack) { progress ->
                try {
                    progress.collect { ev ->
                        backProgress = ev.progress
                        backEdge = ev.swipeEdge
                    }
                    showSettings = false
                } catch (_: CancellationException) {
                } finally {
                    backProgress = 0f
                }
            }

            val tabs = remember { miuixTabs() }
            val archivedToast = tr("已存档当前协议状态", "Current protocol archived")
            val noDataToast = tr("暂无采样数据，无法存档", "No sample yet")
            val onTabClick: (Int) -> Unit = { i ->
                if (i == 1) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastProtocolTapMs <= 400L) {
                        lastProtocolTapMs = 0L
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { Sampler.archiveNow(ctx) }
                            Toast.makeText(ctx, if (ok) archivedToast else noDataToast, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        lastProtocolTapMs = now
                    }
                } else {
                    lastProtocolTapMs = 0L
                }
                tab = i
            }

            val scrollBehavior = MiuixScrollBehavior()
            val currentTab = tabs.getOrElse(tab) { tabs[0] }

            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = tr(currentTab.zh, currentTab.en),
                            scrollBehavior = scrollBehavior,
                            actions = {
                                if (tab == 4) {
                                    IconButton(
                                        onClick = { showSettings = true },
                                        modifier = Modifier.padding(end = 12.dp),
                                    ) {
                                        Icon(
                                            imageVector = MiuixIcons.Settings,
                                            contentDescription = tr("软件设置", "App Settings"),
                                            tint = MiuixTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            },
                        )
                    },
                    bottomBar = {
                        if (prefs.liquidGlassBar) {
                            FloatingNavigationBar {
                                tabs.forEachIndexed { i, t ->
                                    FloatingNavigationBarItem(
                                        selected = tab == i,
                                        onClick = { onTabClick(i) },
                                        icon = t.icon,
                                        label = tr(t.zh, t.en),
                                    )
                                }
                            }
                        } else {
                            NavigationBar {
                                tabs.forEachIndexed { i, t ->
                                    NavigationBarItem(
                                        selected = tab == i,
                                        onClick = { onTabClick(i) },
                                        icon = t.icon,
                                        label = tr(t.zh, t.en),
                                    )
                                }
                            }
                        }
                    },
                ) { paddingValues ->
                    val contentPadding = PaddingValues(
                        top = paddingValues.calculateTopPadding() + 8.dp,
                        bottom = paddingValues.calculateBottomPadding() + 16.dp,
                        start = 12.dp,
                        end = 12.dp,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                    ) {
                        when (tab) {
                            0 -> MiuixRealtimeTab(contentPadding = contentPadding, isDark = dark)
                            1 -> MiuixProtocolTab(contentPadding = contentPadding, isDark = dark)
                            2 -> MiuixArchiveTab(contentPadding = contentPadding, isDark = dark)
                            3 -> MiuixDataTab(contentPadding = contentPadding)
                            else -> MiuixDeviceTab(contentPadding = contentPadding)
                        }
                    }

                    val showDualPrompt = !showOnboarding && !prefs.dualCell && !dualCellPrompted && dualCellReason != null
                    OverlayDialog(
                        show = showDualPrompt,
                        title = tr("检测到可能为双电芯设备", "Possible Dual-Cell Device"),
                        summary = (dualCellReason ?: "") + "\n\n" + tr(
                            "是否切换为双电芯算法计算功率与容量？（后续可随时在「数据 → 双电芯设备模式」中修改）",
                            "Switch to dual-cell math for power & capacity? (Change anytime under Data → Dual-Cell)",
                        ),
                        onDismissRequest = {
                            dualCellPrompted = true
                            Prefs.setDualCellPrompted(ctx, true)
                        },
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(
                                text = tr("保持单电芯", "Single-Cell"),
                                onClick = {
                                    dualCellPrompted = true
                                    Prefs.setDualCellPrompted(ctx, true)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = tr("使用双电芯", "Dual-Cell"),
                                onClick = {
                                    dualCellPrompted = true
                                    Sampler.onDualCellChanged(ctx, true)
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showSettings,
                    enter = slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
                    exit = slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(160)),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = backProgress
                                if (p > 0f) {
                                    val s = 1f - p * 0.12f
                                    scaleX = s
                                    scaleY = s
                                    val dir = if (backEdge == 1) -1f else 1f
                                    translationX = size.width * p * 0.14f * dir
                                    shape = RoundedCornerShape((p * 28f).dp)
                                    clip = true
                                }
                            },
                    ) {
                        MiuixSettingsScreen(
                            prefs = prefs,
                            isDark = dark,
                            onBack = { showSettings = false },
                            onOpenOnboarding = {
                                showSettings = false
                                showOnboarding = true
                            },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showOnboarding,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                ) {
                    MiuixOnboardingScreen(
                        onFinish = {
                            Prefs.setOnboardingDone(ctx, true)
                            showOnboarding = false
                            if (Prefs.autoRecord(ctx) && hasNotificationPermission(ctx)) {
                                SamplingService.send(ctx, SamplingService.ACTION_ARM)
                            }
                        },
                    )
                }
            }
        }
    }
}
