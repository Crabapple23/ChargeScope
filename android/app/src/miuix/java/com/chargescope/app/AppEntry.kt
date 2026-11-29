package com.chargescope.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.chargescope.app.miuixui.MiuixApp

@Composable
internal fun AppEntry() {
    val prefs by AppSettings.prefs.collectAsState()
    if (prefs.isMiuixFull) {
        MiuixApp()
    } else {
        StandardApp()
    }
}
