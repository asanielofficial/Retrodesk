package dev.retrodesk.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun NameField(k: SkinKind, value: String, hint: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().height(40.dp).field(k).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) T(hint, color = Pal.muted)
        BasicTextField(
            value = value, onValueChange = { onChange(it.take(24)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 15.sp, color = Pal.text),
        )
    }
}

/** Control Panel → Start menu. */
@Composable
fun StartTab(s: LauncherState) {
    val k = s.skin
    Group(k, "Your banner") {
        NameField(k, s.startUser, "Name") { s.startUser = it; s.saveSettings() }
        T("Picture", Modifier.padding(horizontal = 4.dp, vertical = 2.dp), size = 12.sp, color = Pal.muted)
        listOf("user" to "Silhouette", "letter" to "Your initial", "phone" to "Phone", "media" to "Music", "web" to "Globe", "cmd" to "Terminal", "gear" to "Gear", "picture" to "My picture")
            .forEach { (id, n) -> Choice(k, n, s.startAvatar == id, radio = true) { s.startAvatar = id; if (id == "picture" && s.avatarBmp == null) s.pickAvatar() else s.saveSettings() } }
        SkinButton(k, "Choose a picture…") { s.pickAvatar() }
        Choice(k, "Show phone model under the name", s.startSub, radio = false) { s.startSub = !s.startSub; s.saveSettings() }
        T("Classic side strip text", Modifier.padding(horizontal = 4.dp, vertical = 2.dp), size = 12.sp, color = Pal.muted)
        NameField(k, s.startBanner, "Retrodesk") { s.startBanner = it; s.saveSettings() }
    }
    Group(k, "Size") {
        T("Width", Modifier.padding(horizontal = 4.dp), size = 12.sp, color = Pal.muted)
        listOf("Narrow" to 0.85f, "Normal" to 1f, "Wide" to 1.2f).forEach { (n, v) -> Choice(k, n, s.startWidth == v, radio = true) { s.startWidth = v; s.saveSettings() } }
        T("Row height", Modifier.padding(horizontal = 4.dp, vertical = 2.dp), size = 12.sp, color = Pal.muted)
        listOf("Compact", "Normal", "Roomy").forEachIndexed { i, n -> Choice(k, n, s.startRows == i, radio = true) { s.startRows = i; s.saveSettings() } }
    }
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
    Group(k, "Also on the right") {
        s.retroPrograms().filter { it !in RIGHT }.forEach { key ->
            Choice(k, s.label(key), key in s.startExtra, radio = false) {
                if (key in s.startExtra) s.startExtra.remove(key) else s.startExtra.add(key)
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
            s.startRetro = true; s.startHeader = true; s.startDirectAll = false; s.startByUse = false
            s.startUser = "Owner"; s.startBanner = "Retrodesk"; s.startAvatar = "user"; s.startSub = true; s.startWidth = 1f; s.startRows = 1; s.startExtra.clear()
            s.saveSettings()
        }
    }
}
