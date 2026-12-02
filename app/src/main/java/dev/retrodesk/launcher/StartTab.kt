package dev.retrodesk.launcher

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Control Panel → Start menu. */
@Composable
fun StartTab(s: LauncherState) {
    val k = s.skin
    Group(k, "Opens to") {
        Choice(k, "Start menu", !s.startDirectAll, radio = true) { s.startDirectAll = false; s.saveSettings() }
        Choice(k, "All Programs", s.startDirectAll, radio = true) { s.startDirectAll = true; s.saveSettings() }
    }
    Group(k, "Left side") {
        T("Pinned apps shown", Modifier.padding(horizontal = 4.dp), size = 12.sp, color = Pal.muted)
        listOf(4, 6, 8, 10).forEach { n -> Choice(k, "$n", s.startPinned == n, radio = true) { s.startPinned = n; s.saveSettings() } }
        T("Most used apps shown", Modifier.padding(horizontal = 4.dp, vertical = 2.dp), size = 12.sp, color = Pal.muted)
        listOf(0, 3, 5, 8).forEach { n -> Choice(k, if (n == 0) "None" else "$n", s.startFrequent == n, radio = true) { s.startFrequent = n; s.saveSettings() } }
    }
    Group(k, "Right side") {
        RIGHT.forEach { key ->
            Choice(k, s.label(key), key !in s.startHidden, radio = false) {
                if (key in s.startHidden) s.startHidden.remove(key) else s.startHidden.add(key)
                s.saveSettings()
            }
        }
    }
    Group(k, "Show") {
        Choice(k, "RetroDesk Programs folder", s.startRetro, radio = false) { s.startRetro = !s.startRetro; s.saveSettings() }
        Choice(k, "User banner (Luna and Aero)", s.startHeader, radio = false) { s.startHeader = !s.startHeader; s.saveSettings() }
        Choice(k, "Run", s.startRun, radio = false) { s.startRun = !s.startRun; s.saveSettings() }
        Choice(k, "Stand By", s.startStandby, radio = false) { s.startStandby = !s.startStandby; s.saveSettings() }
    }
    Group(k, "All Programs order") {
        Choice(k, "A to Z", !s.startByUse, radio = true) { s.startByUse = false; s.saveSettings() }
        Choice(k, "Most used first", s.startByUse, radio = true) { s.startByUse = true; s.saveSettings() }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        SmallButton(k, "Reset Start menu") {
            s.startPinned = 6; s.startFrequent = 5; s.startHidden.clear(); s.startRun = true; s.startStandby = true
            s.startRetro = true; s.startHeader = true; s.startDirectAll = false; s.startByUse = false; s.saveSettings()
        }
    }
}
