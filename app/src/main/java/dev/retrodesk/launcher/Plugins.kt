package dev.retrodesk.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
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

class PluginInfo(val pkg: String, val cls: String, val label: String, val sdk: Int, val version: String, val permissions: List<String>, val icon: androidx.compose.ui.graphics.ImageBitmap? = null) {
    val compatible get() = sdk in 1..SDK_VERSION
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
            // Only an icon the plugin declares; without one it keeps RetroDesk's own glyph.
            val icon = runCatching {
                val ai = pm.getApplicationInfo(si.packageName, 0)
                if (ai.icon == 0) null else pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
            out.add(PluginInfo(si.packageName, cls, label, sdk, version, perms, icon))
        }
        out.sortBy { it.label.lowercase() }
        items.clear(); items.addAll(out)
        startBackground(ctx.applicationContext)
    }

    /** True while the launcher is the app on screen. */
    @Volatile var foreground = false
    private val started = HashSet<String>()

    /** Starts, once each, the background part of plugins that send notifications. Never in Secure Mode. */
    private fun startBackground(app: Context) {
        if (SecureMode.on) return
        for (info in items.filter { it.compatible && "notify" in it.permissions }) {
            if (!started.add(info.pkg)) continue
            HostBridge.attach(app)
            val p = load(app, info).first ?: continue
            // A plugin's mistake here must not stop the launcher from starting.
            runCatching { p.background(PluginHostImpl(app, null, info.pkg)) }
        }
    }

    fun notify(app: Context, pkg: String, id: Int, title: String, text: String) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("plugins", "Programs", android.app.NotificationManager.IMPORTANCE_HIGH))
        val open = Intent(app, MainActivity::class.java).putExtra("open", PLUG_KEY + pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = android.app.PendingIntent.getActivity(app, id, open, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(app, "plugins")
            .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true).build()
        nm.notify("plugin.$pkg", id, n)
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

    /** Files waiting to be opened by a plugin, by package. */
    val incoming = androidx.compose.runtime.mutableStateMapOf<String, java.io.File>()

    /** A plugin's window was closed. */
    fun closed(pkg: String) { incoming.remove(pkg); loaded[pkg]?.let { p -> runCatching { p.closed() } } }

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

/** [s] is null for a plugin's background part, which has no window to draw in. */
private class PluginHostImpl(val app: Context, val s: LauncherState?, val pkg: String) : PluginHost {
    private val prefs = app.getSharedPreferences("plugin.$pkg", Context.MODE_PRIVATE)
    override val ui: PluginUi by lazy { PluginUiImpl(s ?: error("No window")) }
    override val colors: PluginColors
        get() = PluginColors(Pal.face, Pal.window, Pal.text, Pal.muted, Pal.light, Pal.shadow, Pal.border, Pal.selection, Pal.selectionText, Pal.title1, Pal.title2, Pal.alert)
    override val sms: SmsApi = HostBridge.api
    override val online get() = !SecureMode.on
    override fun toast(text: String) { android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_SHORT).show() }
    override fun notify(id: Int, title: String, text: String) = Plugins.notify(app, pkg, id, title, text)
    override val foreground get() = Plugins.foreground
    override fun getPref(key: String): String? = prefs.getString(key, null)
    override fun setPref(key: String, value: String) { prefs.edit().putString(key, value).apply() }

    override val secure get() = SecureMode.on
    override fun folder(type: String): java.io.File = phoneDir(type)
    override val canUseFiles get() = SecureMode.on || (s?.filesAccess ?: false)
    override fun askFiles() { s?.requestFilesAccess() }
    override fun filesChanged() { s?.filesChanged() }
    override fun share(file: java.io.File, mime: String) {
        val st = s ?: return
        if (SecureMode.on) { toast("Sharing is off in Secure Mode"); return }
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            st.openIntent(Intent.createChooser(send, "Send ${file.name}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { toast("Couldn't share that file") }
    }
    override fun trash(file: java.io.File): Boolean = BinStore.trash(file).also { if (it) s?.filesChanged() }
    override fun openWith(pkg: String, file: java.io.File): Boolean {
        val st = s ?: return false
        if (Plugins.find(pkg) == null) return false
        Plugins.incoming[pkg] = file
        st.launch(PLUG_KEY + pkg)
        return true
    }
    override val incoming: java.io.File? get() = Plugins.incoming[pkg]
    override fun takeIncoming() { Plugins.incoming.remove(pkg) }
    override fun has(permission: String) = app.checkSelfPermission("android.permission.$permission") == PackageManager.PERMISSION_GRANTED
    override fun ask(permission: String) {
        (s?.ctx as? android.app.Activity)?.requestPermissions(arrayOf("android.permission.$permission"), 7301)
    }
}

@Composable
fun PluginWindow(s: LauncherState, w: Win) {
    val info = Plugins.find(w.arg)
    if (info == null) { T("This plugin isn't installed.", Modifier.padding(12.dp)); return }
    val (plugin, error) = remember(info.pkg) { HostBridge.attach(s.ctx); Plugins.load(s.ctx, info) }
    val host = remember(info.pkg) { PluginHostImpl(s.ctx.applicationContext, s, info.pkg) }
    if ("notify" in info.permissions) androidx.compose.runtime.LaunchedEffect(info.pkg) { s.requestNotifyPermission() }
    if (plugin == null) { T(error ?: "Couldn't load the plugin.", Modifier.padding(12.dp), color = Pal.alert); return }
    CompositionLocalProvider(LocalHost provides host) { plugin.Content() }
}
