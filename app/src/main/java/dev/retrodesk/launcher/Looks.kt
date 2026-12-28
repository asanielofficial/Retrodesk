package dev.retrodesk.launcher

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Your own shape and colour choices from the visual editor. They stay on top of whichever theme is picked. */
object Looks {
    val numbers = mutableStateMapOf<String, Float>()
    val colours = mutableStateMapOf<String, Color>()

    /** "n:key=value" and "c:key=argb", separated by semicolons. */
    fun load(text: String) {
        numbers.clear(); colours.clear()
        text.split(';').forEach { row ->
            val name = row.substringAfter(':', "").substringBefore('=')
            val value = row.substringAfter('=', "")
            if (row.startsWith("n:")) value.toFloatOrNull()?.let { v -> Rd.NUMS.firstOrNull { it.key == name }?.let { numbers[name] = v.coerceIn(it.min, it.max) } }
            if (row.startsWith("c:")) value.toIntOrNull()?.let { colours[name] = Color(it) }
        }
    }

    fun write(): String = (numbers.map { "n:${it.key}=${it.value}" } + colours.map { "c:${it.key}=${it.value.toArgb()}" }).joinToString(";")
}
