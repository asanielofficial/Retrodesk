package dev.retrodesk.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.net.Inet4Address
import kotlin.math.abs
import kotlin.math.roundToInt

/** The dropdown a tray icon opens: battery, volume or internet. */
@Composable
fun TrayFlyout(s: LauncherState, which: String, modifier: Modifier = Modifier) {
    val k = s.skin
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(6.dp)
        else -> Modifier.background(Pal.menu, RoundedCornerShape(6.dp)).topShade().border(1.dp, Pal.border, RoundedCornerShape(6.dp)).padding(8.dp)
    }
    Column(modifier.width(300.dp * s.menuScale).then(look), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (which) {
            "volume" -> VolumeFlyout(s)
            "battery" -> BatteryFlyout(s)
            else -> NetFlyout(s)
        }
    }
}

private fun intent(s: LauncherState, action: String) { s.flyout = null; s.openIntent(Intent(action)) }

@Composable
private fun VolumeFlyout(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    T("Volume", bold = true)
    listOf("Media" to AudioManager.STREAM_MUSIC, "Ringtone" to AudioManager.STREAM_RING, "Alarm" to AudioManager.STREAM_ALARM).forEach { (label, st) ->
        val max = runCatching { am.getStreamMaxVolume(st) }.getOrDefault(1).coerceAtLeast(1)
        val cur = remember(tick) { runCatching { am.getStreamVolume(st) }.getOrDefault(0) }
        Row(Modifier.fillMaxWidth()) {
            T(label, Modifier.weight(1f), size = 13.sp)
            T("${cur * 100 / max}%", size = 13.sp, color = Pal.muted)
        }
        SkinSlider(k, cur.toFloat() / max, Modifier.fillMaxWidth()) { v ->
            runCatching { am.setStreamVolume(st, (v * max).roundToInt(), 0) }
            tick++
        }
    }
    val mode = remember(tick) { runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL) }
    T("Ringer", size = 13.sp, color = Pal.muted)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Sound" to AudioManager.RINGER_MODE_NORMAL, "Vibrate" to AudioManager.RINGER_MODE_VIBRATE, "Silent" to AudioManager.RINGER_MODE_SILENT).forEach { (n, m) ->
            SmallButton(k, (if (mode == m) "✓ " else "") + n) {
                // Silent needs Do Not Disturb access on most phones; send the user to the sound settings if refused.
                runCatching { am.ringerMode = m }.onFailure { intent(s, Settings.ACTION_SOUND_SETTINGS) }
                tick++
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val muted = remember(tick) { runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 }.getOrDefault(false) }
        SmallButton(k, if (muted) "Unmute media" else "Mute media") {
            runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE, 0) }
            tick++
        }
        SmallButton(k, "Sound settings") { intent(s, Settings.ACTION_SOUND_SETTINGS) }
    }
}

@Composable
private fun BatteryFlyout(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val b = remember(tick) { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val bm = remember { ctx.getSystemService(BatteryManager::class.java) }
    val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val sc = (b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
    val pct = if (lvl >= 0) lvl * 100 / sc else -1
    val status = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
    val full = status == BatteryManager.BATTERY_STATUS_FULL
    val plugged = when (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) { 1 -> "AC"; 2 -> "USB"; 4 -> "Wireless"; else -> null }
    T(if (pct >= 0) "Battery: $pct%" else "Battery", bold = true)
    // Level bar.
    val fill = if (pct in 0..15 && !charging) Pal.alert else Pal.mark
    Canvas(Modifier.fillMaxWidth().height(16.dp).border(1.dp, Pal.outline)) {
        if (pct > 0) drawRect(fill, Offset(2f, 2f), Size((size.width - 4f) * pct / 100f, size.height - 4f))
    }
    PropLine("Status", when { full -> "Full"; charging -> "Charging" + (plugged?.let { " ($it)" } ?: ""); else -> "On battery" })
    if (Build.VERSION.SDK_INT >= 28 && charging) {
        val ms = runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L)
        if (ms > 0) PropLine("Full in", "%d h %02d min".format(ms / 3600000, ms / 60000 % 60))
    }
    val cur = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrDefault(0)
    if (cur != 0 && cur != Int.MIN_VALUE) PropLine("Current", "${abs(cur) / 1000} mA")
    b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { PropLine("Temperature", "%.1f °C".format(it / 10f)) }
    b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 }?.let { PropLine("Voltage", "%.2f V".format(it / 1000f)) }
    PropLine("Health", when (b?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) { 2 -> "Good"; 3 -> "Overheated"; 4 -> "Dead"; 5 -> "Over voltage"; 7 -> "Cold"; else -> "Unknown" })
    val saver = runCatching { ctx.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
    PropLine("Battery saver", if (saver) "On" else "Off")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallButton(k, "Battery usage") { intent(s, Intent.ACTION_POWER_USAGE_SUMMARY) }
        SmallButton(k, "Battery saver") { intent(s, Settings.ACTION_BATTERY_SAVER_SETTINGS) }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun NetFlyout(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val cm = remember { ctx.getSystemService(ConnectivityManager::class.java) }
    val info = remember(tick) {
        runCatching {
            val n = cm.activeNetwork
            Triple(cm.getNetworkCapabilities(n), cm.getLinkProperties(n), cm.isActiveNetworkMetered)
        }.getOrNull()
    }
    val caps = info?.first
    val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val cell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    T(when { wifi -> "Wi-Fi"; cell -> "Mobile data"; caps != null -> "Connected"; else -> "Not connected" }, bold = true)
    if (caps == null) T("No network. Turn on Wi-Fi or mobile data.", size = 13.sp, color = Pal.muted)
    else {
        PropLine("Internet", if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "Connected" else "No access")
        if (wifi) {
            val wi = runCatching { ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo }.getOrNull()
            val ssid = wi?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            if (ssid != null) PropLine("Network", ssid)
            wi?.rssi?.takeIf { it > -127 && it < 0 }?.let { r ->
                val bars = when { r >= -55 -> "Excellent"; r >= -67 -> "Good"; r >= -78 -> "Fair"; else -> "Weak" }
                PropLine("Signal", "$bars ($r dBm)")
            }
            wi?.linkSpeed?.takeIf { it > 0 }?.let { PropLine("Link speed", "$it Mbps") }
            wi?.frequency?.takeIf { it > 0 }?.let { PropLine("Band", if (it < 3000) "2.4 GHz" else if (it < 5900) "5 GHz" else "6 GHz") }
        }
        if (cell) {
            runCatching { ctx.getSystemService(TelephonyManager::class.java).networkOperatorName }.getOrNull()
                ?.takeIf { it.isNotBlank() }?.let { PropLine("Carrier", it) }
        }
        info?.second?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress?.let { PropLine("IP address", it) }
        info?.second?.dnsServers?.firstOrNull()?.hostAddress?.let { PropLine("DNS", it) }
        val down = caps.linkDownstreamBandwidthKbps; val up = caps.linkUpstreamBandwidthKbps
        if (down > 0) PropLine("Estimated speed", "%.0f down, %.0f up Mbps".format(down / 1000.0, up / 1000.0))
        PropLine("Metered", if (info?.third == true) "Yes" else "No")
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (Build.VERSION.SDK_INT >= 29) SmallButton(k, "Internet panel") { intent(s, Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
            SmallButton(k, "Wi-Fi") { intent(s, Settings.ACTION_WIFI_SETTINGS) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallButton(k, "Mobile network") { intent(s, Settings.ACTION_NETWORK_OPERATOR_SETTINGS) }
            SmallButton(k, "Airplane mode") { intent(s, Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        }
    }
}
