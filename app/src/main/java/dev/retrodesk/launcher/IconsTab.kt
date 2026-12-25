package dev.retrodesk.launcher

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Control Panel > Icons: tap any icon, then give it a picture of your own or another built-in icon.

private class IconItem(val id: String, val label: String)

private const val COLS = 4

@Composable
private fun Grid(s: LauncherState, items: List<IconItem>, icon: @Composable (IconItem) -> Unit, onPick: (IconItem) -> Unit) {
    items.chunked(COLS).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { item ->
                Pressable(Modifier.weight(1f), onClick = { onPick(item) }) { p ->
                    Column(
                        Modifier.fillMaxWidth().then(if (p || IconStore.value(item.id) != null) Modifier.field(s.skin) else Modifier).padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { icon(item) }
                        T(item.label, size = 10.sp, maxLines = 1, align = TextAlign.Center)
                    }
                }
            }
            repeat(COLS - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

private fun nameOf(s: LauncherState, id: String): String =
    if (id.startsWith("g:")) Glyphs.ALL.firstOrNull { it.second.name == id.substring(2) }?.first ?: id.substring(2)
    else s.label(id.substring(2))

/** What [id] looks like now. */
@Composable
private fun Current(s: LauncherState, id: String, size: androidx.compose.ui.unit.Dp) {
    if (id.startsWith("g:")) GIcon(Glyphs.byName(id.substring(2)) ?: Glyphs.file, null, Modifier.size(size))
    else EntryIcon(s, id.substring(2), size)
}

@Composable
fun IconsTab(s: LauncherState) {
    val k = s.skin
    val target = IconStore.target
    if (target != null) {
        Group(k, nameOf(s, target)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Current(s, target, 48.dp)
                SkinButton(k, "Picture…") {
                    val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    s.requestDocument(pick) { uri ->
                        if (uri != null) Thread { IconStore.usePicture(target, uri) }.start()
                    }
                }
                SkinButton(k, "Reset", enabled = IconStore.value(target) != null) { IconStore.reset(target) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                SkinButton(k, "Done") { IconStore.target = null }
            }
        }
        Group(k, "Or use a built-in icon") {
            Grid(s, Glyphs.ALL.map { IconItem("pick:" + it.second.name, it.first) }, { item ->
                Image(Glyphs.byName(item.id.substring(5)) ?: Glyphs.file, null, Modifier.size(30.dp))
            }) { IconStore.useGlyph(target, it.id.substring(5)) }
        }
        return
    }
    Group(k, "Apps and shortcuts") {
        val keys = (s.repo.apps.map { it.key } + s.folders.map { it.key }).distinct()
        Grid(s, keys.map { IconItem("k:$it", s.label(it)) }, { EntryIcon(s, it.id.substring(2), 32.dp) }) { IconStore.target = it.id }
    }
    Group(k, "System icons") {
        Grid(s, Glyphs.ALL.map { IconItem("g:" + it.second.name, it.first) }, { Current(s, it.id, 32.dp) }) { IconStore.target = it.id }
    }
    Group(k, "Options") {
        Choice(k, "Pixel-crisp icons (32×32)", s.pixelIcons, radio = false) { s.pixelIcons = !s.pixelIcons; s.saveSettings() }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            SkinButton(k, "Reset all icons", enabled = IconStore.changed > 0) { IconStore.resetAll() }
        }
    }
}
