package dev.retrodesk.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One launchable activity. [key] is "a:" + flattened component name, used on the desktop and in prefs. */
class AppInfo(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val icon: ImageBitmap,
)

/** Reads installed apps through LauncherApps and keeps the list fresh as packages change. */
class AppRepo(private val ctx: Context, private val scope: CoroutineScope) {
    private val la = ctx.getSystemService(LauncherApps::class.java)
    private val iconPx = (48 * ctx.resources.displayMetrics.density).toInt()

    var apps by mutableStateOf<List<AppInfo>>(emptyList())
        private set
    private val byKey by derivedStateOf { apps.associateBy { it.key } }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed(*packageNames)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed(*packageNames)
    }

    /** Icons already drawn, by key, so one app changing doesn't redraw every other app's icon. */
    private val icons = java.util.concurrent.ConcurrentHashMap<String, Pair<String, ImageBitmap>>()
    private val latest = java.util.concurrent.atomic.AtomicInteger()

    private fun changed(vararg packages: String) {
        icons.entries.removeAll { it.value.first in packages }
        reload()
    }

    fun start() {
        la.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    fun stop() = la.unregisterCallback(callback)

    fun reload() {
        val turn = latest.incrementAndGet()
        scope.launch(Dispatchers.Default) {
            // Work profiles are not handled yet; only the main user's apps are listed.
            val me = Process.myUserHandle()
            val list = la.getActivityList(null, me)
                .filter { it.componentName.packageName != ctx.packageName }
                .map { info ->
                    val key = "a:" + info.componentName.flattenToShortString()
                    AppInfo(
                        key = key,
                        label = info.label.toString(),
                        component = info.componentName,
                        user = me,
                        icon = icons.getOrPut(key) { info.componentName.packageName to info.getIcon(0).toBitmap(iconPx, iconPx).asImageBitmap() }.second,
                    )
                }
                .sortedBy { it.label.lowercase() }
            withContext(Dispatchers.Main) {
                // Several changes can arrive together; an older read must not replace a newer one.
                if (turn == latest.get()) apps = list
            }
        }
    }

    fun find(key: String): AppInfo? = byKey[key]
    fun byPackage(pkg: String): AppInfo? = apps.firstOrNull { it.component.packageName == pkg }

    fun launch(app: AppInfo, bounds: Rect? = null, opts: android.os.Bundle? = null) {
        runCatching { la.startMainActivity(app.component, app.user, bounds, opts) }
    }

    fun openAppInfo(app: AppInfo) {
        runCatching { la.startAppDetailsActivity(app.component, app.user, null, null) }
    }

    /** Packages of the default browser, mail, SMS, dialer and camera, in that order, where one is set. */
    fun defaultPackages(): List<String> {
        val pm = ctx.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_DIAL),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        return intents
            .mapNotNull { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
            .filter { it != "android" } // "android" is the chooser, meaning no default is set
            .distinct()
    }
}
