package dev.retrodesk.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Control Panel > System: named setups you can switch between. */
@Composable
fun ProfilesGroup(s: LauncherState) {
    // Switching setups mid-session would overwrite what Secure Mode puts back afterwards.
    if (SecureMode.on) return
    val k = s.skin
    var name by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(Backup.profiles(s.ctx)) }
    Group(k, "Profiles") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).field(k)) {
                BasicTextField(
                    name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = Pal.text, fontFamily = UiFont), cursorBrush = SolidColor(Pal.text),
                )
                if (name.isEmpty()) T("Name this setup", Modifier.padding(horizontal = 8.dp, vertical = 8.dp), color = Pal.muted)
            }
            SkinButton(k, "Save", enabled = Backup.clean(name).isNotEmpty()) {
                val n = Backup.clean(name)
                val write = { s.saveProfile(n); list = Backup.profiles(s.ctx); name = "" }
                if (n in list) s.confirm("Profiles", "Replace \"$n\" with how things are now?", "Replace") { write() } else write()
            }
        }
        list.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T(p, Modifier.weight(1f), maxLines = 1)
                SkinButton(k, "Switch") { s.switchProfile(p) }
                SkinButton(k, "Delete") {
                    s.confirm("Profiles", "Delete \"$p\"?", "Delete") { Backup.delete(s.ctx, p); list = Backup.profiles(s.ctx) }
                }
            }
        }
    }
}
