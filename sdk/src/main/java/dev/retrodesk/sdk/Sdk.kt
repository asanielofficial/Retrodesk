package dev.retrodesk.sdk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The contract between RetroDesk and its plugins.
 *
 * A plugin is an ordinary Android APK, signed with the RetroDesk key, that contains no Compose or SDK
 * classes of its own (compileOnly): RetroDesk loads the APK's code into its own process, so a plugin draws
 * inside a RetroDesk window with RetroDesk's theme, and uses the launcher's permissions.
 *
 * Manifest of a plugin:
 *   <service android:name=".Marker" android:exported="true">
 *     <intent-filter><action android:name="dev.retrodesk.PLUGIN"/></intent-filter>
 *     <meta-data android:name="dev.retrodesk.plugin.class" android:value="com.example.MyPlugin"/>
 *     <meta-data android:name="dev.retrodesk.plugin.sdk" android:value="2"/>
 *     <meta-data android:name="dev.retrodesk.plugin.permissions" android:value="sms"/>   (optional)
 *   </service>
 */
/** 2 added files, sharing, permissions and Secure Mode to [PluginHost]. RetroDesk still runs plugins built for 1. */
const val SDK_VERSION = 2

interface RetroPlugin {
    val name: String
    /** Draws the plugin's window. Read [LocalHost] for the host services. */
    @Composable fun Content()
    /** Called once when RetroDesk starts, for plugins that list the "notify" permission. Start threads here; keep [host]. */
    fun background(host: PluginHost) {}
    /** The plugin's window was closed (not just minimised). Stop anything that shouldn't carry on unseen. */
    fun closed() {}
}

val LocalHost = staticCompositionLocalOf<PluginHost> { error("RetroDesk host is not available") }

/** Theme colours, read fresh on every call so a composable that reads them follows theme changes. */
class PluginColors(
    val face: Color, val window: Color, val text: Color, val muted: Color, val light: Color, val shadow: Color,
    val border: Color, val selection: Color, val selectionText: Color, val titleStart: Color, val titleEnd: Color, val alert: Color,
)

class SmsThread(val address: String, val name: String?, val last: String, val date: Long, val type: Int, val count: Int)
/** [type] is 1 for received and 2 for sent. */
class SmsMessage(val body: String, val date: Long, val type: Int, val pictures: List<Long> = emptyList())

interface SmsApi {
    /** True when RetroDesk may read text messages. */
    fun canRead(): Boolean
    fun threads(): List<SmsThread>
    fun messages(address: String): List<SmsMessage>
    /** Sends a text message. Returns null on success or the reason it failed. */
    fun send(address: String, text: String): String?
    /** Opens the phone's messaging app with the number and text ready (it sends RCS when it can). */
    fun compose(address: String, text: String)
    /** A picture attached to a received or sent MMS, scaled down; null if it can't be read. Call off the main thread. */
    fun picture(id: Long): android.graphics.Bitmap?
}

/** Controls drawn the way the current RetroDesk theme draws them. */
interface PluginUi {
    @Composable fun label(text: String, modifier: Modifier, size: Float, bold: Boolean, color: Color, maxLines: Int)
    @Composable fun button(text: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit)
    @Composable fun textField(value: String, onValue: (String) -> Unit, modifier: Modifier, placeholder: String, password: Boolean)
    /** A sunken area, like a list box. */
    @Composable fun panel(modifier: Modifier, content: @Composable () -> Unit)
    /** The theme's selection look (gradient, outline, gloss) behind a selected row. */
    fun selected(modifier: Modifier): Modifier
}

interface PluginHost {
    val ui: PluginUi
    val colors: PluginColors
    val sms: SmsApi
    /** False in Secure Mode, which blocks direct network use. */
    val online: Boolean
    fun toast(text: String)
    /** Posts an Android notification that opens this plugin when tapped. */
    fun notify(id: Int, title: String, text: String)
    /** True while RetroDesk itself is on screen. */
    val foreground: Boolean
    fun getPref(key: String): String?
    fun setPref(key: String, value: String)

    // ---- SDK 2 ----
    /** True in Secure Mode: personal data is off and files stay in the sandbox. */
    val secure: Boolean
    /** A standard folder ("Pictures", "Music"…) of the phone, or of the sandbox in Secure Mode. */
    fun folder(type: String): java.io.File
    /** True when files in [folder] can be read and written. */
    val canUseFiles: Boolean
    fun askFiles()
    /** Call after writing files, so File Explorer refreshes. */
    fun filesChanged()
    fun share(file: java.io.File, mime: String)
    /** Moves a file to the Recycle Bin. */
    fun trash(file: java.io.File): Boolean
    /** Opens another plugin and hands it [file]. False if that plugin isn't installed. */
    fun openWith(pkg: String, file: java.io.File): Boolean
    /** A file another plugin asked this one to open. Reading it in a composable follows changes. */
    val incoming: java.io.File?
    fun takeIncoming()
    fun has(permission: String): Boolean
    fun ask(permission: String)
}

// ---- Convenience wrappers with default arguments ----
@Composable
fun Label(text: String, modifier: Modifier = Modifier, size: Float = 14f, bold: Boolean = false, color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE) =
    LocalHost.current.ui.label(text, modifier, size, bold, color, maxLines)

@Composable
fun Button(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    LocalHost.current.ui.button(text, modifier, enabled, onClick)

@Composable
fun TextField(value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", password: Boolean = false) =
    LocalHost.current.ui.textField(value, onValue, modifier, placeholder, password)

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) = LocalHost.current.ui.panel(modifier, content)

@Composable
fun Modifier.selectedRow(): Modifier = LocalHost.current.ui.selected(this)
