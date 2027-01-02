package dev.retrodesk.plugin.rchat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost

/** The one dialog open over the RChat window, if any. */
internal class Dialogs {
    class Spec(val title: String, val content: @Composable () -> Unit)
    var current by mutableStateOf<Spec?>(null)
        private set

    fun open(title: String, content: @Composable () -> Unit) { current = Spec(title, content) }
    fun close() { current = null }
}

/** A dialog box in the theme's window style, over a dimmed background. Tapping outside closes it. */
@Composable
internal fun DialogHost(dialogs: Dialogs) {
    val spec = dialogs.current ?: return
    val c = LocalHost.current.colors
    val grow = remember(spec) { Animatable(0f) }
    LaunchedEffect(spec) { grow.animateTo(1f, tween(140)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f * grow.value))
            .pointerInput(Unit) { detectTapGestures { dialogs.close() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 340.dp).fillMaxWidth()
                .graphicsLayer { alpha = grow.value; scaleX = 0.93f + 0.07f * grow.value; scaleY = 0.93f + 0.07f * grow.value }
                .background(c.face).border(1.dp, c.border)
                // Taps on the box itself must not reach the background.
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(c.titleStart, c.titleEnd))).padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(spec.title, Modifier.weight(1f), color = c.selectionText, bold = true, maxLines = 1)
                Button("✕", Modifier.widthIn(min = 36.dp)) { dialogs.close() }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                key(spec) { spec.content() }
            }
        }
    }
}

/** One line of a dialog menu. */
@Composable
internal fun MenuLine(text: String, onClick: () -> Unit) {
    val c = LocalHost.current.colors
    Box(Modifier.fillMaxWidth().border(1.dp, c.border).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp)) {
        Label(text, color = c.text)
    }
}
