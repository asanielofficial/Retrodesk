package dev.retrodesk.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dalvik.system.PathClassLoader
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.PluginColors
import dev.retrodesk.sdk.PluginHost
import dev.retrodesk.sdk.PluginUi
import dev.retrodesk.sdk.RetroPlugin
import dev.retrodesk.sdk.SDK_VERSION
import dev.retrodesk.sdk.SmsApi

// ======================================================================================
// Plugins: signed APKs whose code RetroDesk loads into its own process and draws in its own windows.
// Contract: the :sdk module. Installed through Package Manager like any APK.
// ======================================================================================

const val PLUG_KEY = "plug:"
const val PLUGIN_ACTION = "dev.retrodesk.PLUGIN"

class PluginInfo(val pkg: String, val cls: String, val label: String, val sdk: Int, val version: String, val permissions: List<String>) {
    val compatible get() = sdk == SDK_VERSION
}

object Plugins {
    val items = mutableStateListOf<PluginInfo>()

    fun find(pkg: String?) = items.firstOrNull { it.pkg == pkg }

    /** Finds installed plugins signed with the same key as RetroDesk. */
    fun reload(ctx: Context) {
        val pm = ctx.packageManager
        val out = ArrayList<PluginInfo>()
        val found = runCatching { pm.queryIntentServices(Intent(PLUGIN_ACTION), PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
        for (r in found) {
            val si = r.serviceInfo ?: continue
            if (pm.checkSignatures(ctx.packageName, si.packageName) != PackageManager.SIGNATURE_MATCH) continue
            val m = si.metaData ?: continue
            val cls = m.getString("dev.retrodesk.plugin.class") ?: continue
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(si.packageName, 0)).toString() }.getOrDefault(si.packageName)
            val version = runCatching { pm.getPackageInfo(si.packageName, 0).versionName ?: "" }.getOrDefault("")
            val sdk = m.get("dev.retrodesk.plugin.sdk")?.toString()?.toIntOrNull() ?: 0
            val perms = (m.getString("dev.retrodesk.plugin.permissions") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
            out.add(PluginInfo(si.packageName, cls, label, sdk, version, perms))
        }
        out.sortBy { it.label.lowercase() }
        items.clear(); items.addAll(out)
    }

    private val loaded = HashMap<String, RetroPlugin>()

    /** Loads (once) the plugin's entry class. Returns the plugin or the reason it failed. */
    fun load(ctx: Context, info: PluginInfo): Pair<RetroPlugin?, String?> {
        loaded[info.pkg]?.let { return it to null }
        if (!info.compatible) return null to "${info.label} was built for another RetroDesk plugin version. Install an update of it."
        return try {
            val ai = ctx.packageManager.getApplicationInfo(info.pkg, 0)
            // Parent-first: Compose, the SDK and Kotlin come from RetroDesk, so the plugin's classes link against the host's.
            val loader = PathClassLoader(ai.sourceDir, ai.nativeLibraryDir, Plugins::class.java.classLoader)
            val p = loader.loadClass(info.cls).getDeclaredConstructor().newInstance() as RetroPlugin
            loaded[info.pkg] = p
            p to null
        } catch (e: Throwable) { null to "Couldn't load ${info.label}: ${e.javaClass.simpleName} ${e.message ?: ""}".trim() }
    }

    /** Forget a loaded copy so an updated APK is read again after a restart of the window. */
    fun forget(pkg: String) { loaded.remove(pkg) }
}

private class PluginUiImpl(val s: LauncherState) : PluginUi {
    @Composable override fun label(text: String, modifier: Modifier, size: Float, bold: Boolean, color: Color, maxLines: Int) =
        T(text, modifier, if (color == Color.Unspecified) Pal.text else color, size.sp, bold, maxLines)

    @Composable override fun button(text: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) = SkinButton(s.skin, text, modifier, enabled, onClick)

    @Composable override fun textField(value: String, onValue: (String) -> Unit, modifier: Modifier, placeholder: String, password: Boolean) {
        Box(modifier.field(s.skin)) {
            BasicTextField(
                value, onValue, Modifier.padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = Pal.text, fontFamily = UiFont), cursorBrush = SolidColor(Pal.text),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            )
            if (value.isEmpty() && placeholder.isNotEmpty()) T(placeholder, Modifier.padding(horizontal = 8.dp, vertical = 8.dp), color = Pal.muted)
        }
    }

    @Composable override fun panel(modifier: Modifier, content: @Composable () -> Unit) { Box(modifier.field(s.skin)) { content() } }

    override fun selected(modifier: Modifier) = modifier.selectionFill()
}

private class PluginHostImpl(val s: LauncherState, val pkg: String) : PluginHost {
    private val prefs = s.ctx.getSharedPreferences("plugin.$pkg", Context.MODE_PRIVATE)
    override val ui: PluginUi = PluginUiImpl(s)
    override val colors: PluginColors
        get() = PluginColors(Pal.face, Pal.window, Pal.text, Pal.muted, Pal.light, Pal.shadow, Pal.border, Pal.selection, Pal.selectionText, Pal.title1, Pal.title2, Pal.alert)
    override val sms: SmsApi = HostBridge.api
    override val online get() = !SecureMode.on
    override fun toast(text: String) { android.widget.Toast.makeText(s.ctx, text, android.widget.Toast.LENGTH_SHORT).show() }
    override fun getPref(key: String): String? = prefs.getString(key, null)
    override fun setPref(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}

@Composable
fun PluginWindow(s: LauncherState, w: Win) {
    val info = Plugins.find(w.arg)
    if (info == null) { T("This plugin isn't installed.", Modifier.padding(12.dp)); return }
    val (plugin, error) = remember(info.pkg) { HostBridge.attach(s.ctx); Plugins.load(s.ctx, info) }
    val host = remember(info.pkg) { PluginHostImpl(s, info.pkg) }
    if (plugin == null) { T(error ?: "Couldn't load the plugin.", Modifier.padding(12.dp), color = Pal.alert); return }
    CompositionLocalProvider(LocalHost provides host) { plugin.Content() }
}
