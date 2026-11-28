package dev.retrodesk.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import java.io.File
import java.net.Inet4Address

/** Everything the My Phone window shows, read in one go. Missing values read "Unknown". */
class PhoneInfo(
    val device: String, val manufacturer: String,
    val android: String, val patch: String, val build: String, val kernel: String, val uptime: String, val launcher: String,
    val chip: String, val cores: String, val abi: String,
    val ram: String, val ramUsed: Float,
    val resolution: String, val density: String, val refresh: String,
    val battery: String, val health: String, val temp: String, val voltage: String, val tech: String,
    val network: String, val ip: String,
) {
    companion object {
        private const val UNKNOWN = "Unknown"

        fun read(ctx: Context, s: LauncherState): PhoneInfo {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
            val batt = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val bm = ctx.getSystemService(BatteryManager::class.java)

            val lvl = batt?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batt?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = batt?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val plug = batt?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            val statusText = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "charging" + when (plug) {
                    BatteryManager.BATTERY_PLUGGED_AC -> " (AC)"
                    BatteryManager.BATTERY_PLUGGED_USB -> " (USB)"
                    BatteryManager.BATTERY_PLUGGED_WIRELESS -> " (wireless)"
                    else -> ""
                }
                BatteryManager.BATTERY_STATUS_FULL -> "full"
                else -> "on battery"
            }
            val healthText = when (batt?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
                else -> UNKNOWN
            }
            val tempC = (batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE)
            val mv = batt?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            val chargeNow = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0 }.getOrDefault(0)

            val dm = ctx.resources.displayMetrics
            val (wPx, hPx) = runCatching {
                if (Build.VERSION.SDK_INT >= 30) {
                    val b = ctx.getSystemService(WindowManager::class.java)!!.maximumWindowMetrics.bounds
                    b.width() to b.height()
                } else dm.widthPixels to dm.heightPixels
            }.getOrDefault(dm.widthPixels to dm.heightPixels)
            val hz = runCatching {
                @Suppress("DEPRECATION")
                (if (Build.VERSION.SDK_INT >= 30) ctx.display else ctx.getSystemService(WindowManager::class.java)!!.defaultDisplay)!!.refreshRate
            }.getOrNull()

            val maxMhz = runCatching {
                (0 until Runtime.getRuntime().availableProcessors()).maxOf { i ->
                    File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong()
                } / 1000
            }.getOrNull()
            val chip = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != Build.UNKNOWN) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE

            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val net = runCatching { cm?.activeNetwork }.getOrNull()
            val caps = runCatching { cm?.getNetworkCapabilities(net) }.getOrNull()
            val link = runCatching { cm?.getLinkProperties(net) }.getOrNull()
            val netText = when {
                caps == null -> "Not connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Connected"
            } + if (caps != null && caps.linkDownstreamBandwidthKbps > 0) " · ${caps.linkDownstreamBandwidthKbps / 1000} Mbps" else ""
            val ip = link?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress
                ?: link?.linkAddresses?.firstOrNull()?.address?.hostAddress ?: "—"

            val up = SystemClock.elapsedRealtime() / 1000
            val days = up / 86400; val h = (up % 86400) / 3600; val m = (up % 3600) / 60
            val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""

            return PhoneInfo(
                device = Build.MODEL,
                manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + (if (Build.BRAND != Build.MANUFACTURER) " · ${Build.BRAND}" else ""),
                android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                patch = Build.VERSION.SECURITY_PATCH.ifBlank { UNKNOWN },
                build = Build.DISPLAY,
                kernel = System.getProperty("os.version") ?: UNKNOWN,
                uptime = (if (days > 0) "$days day${if (days == 1L) "" else "s"}, " else "") + "%d:%02d".format(h, m),
                launcher = version,
                chip = chip.ifBlank { UNKNOWN },
                cores = "${Runtime.getRuntime().availableProcessors()}" + (maxMhz?.let { " · up to %.2f GHz".format(it / 1000.0) } ?: ""),
                abi = Build.SUPPORTED_ABIS.firstOrNull() ?: UNKNOWN,
                ram = if (mem.totalMem > 0) "${gb(mem.totalMem - mem.availMem)} used of ${gb(mem.totalMem)}" else UNKNOWN,
                ramUsed = if (mem.totalMem > 0) (mem.totalMem - mem.availMem).toFloat() / mem.totalMem else 0f,
                resolution = "$wPx × $hPx",
                density = "${dm.densityDpi} dpi (${"%.2f".format(dm.density)}×)",
                refresh = hz?.let { "%.0f Hz".format(it) } ?: UNKNOWN,
                battery = if (lvl >= 0) "${lvl * 100 / scale}%, $statusText" + (if (chargeNow != 0) " · ${kotlin.math.abs(chargeNow) / 1000} mA" else "") else UNKNOWN,
                health = healthText,
                temp = if (tempC != Int.MIN_VALUE) "%.1f °C".format(tempC / 10f) else UNKNOWN,
                voltage = if (mv > 0) "%.2f V".format(mv / 1000f) else UNKNOWN,
                tech = batt?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.ifBlank { null } ?: UNKNOWN,
                network = netText,
                ip = ip,
            )
        }

        private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1_073_741_824.0)
    }
}
