package dev.retrodesk.plugin.games

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.PluginHost

/** The buttons above every game: back to the list, then the game's own. */
@Composable
internal fun Bar(buttons: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Games") { Table.screen = "" }
        buttons()
    }
}

@Composable
internal fun Status(text: String) = Label(text, Modifier.padding(vertical = 5.dp), size = 14f, bold = true)

internal fun PluginHost.number(key: String): Int = getPref(key)?.toIntOrNull() ?: 0
