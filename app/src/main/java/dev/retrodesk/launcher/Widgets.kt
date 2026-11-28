package dev.retrodesk.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.util.SizeF
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.roundToInt

private const val HOST_ID = 0x5244 // "RD"
private const val REQ_BIND = 4101
private const val REQ_CONFIG = 4102

/**
 * Owns the AppWidgetHost and walks Android's add-widget flow:
 * allocate an id, ask permission to bind it, run the widget's own setup screen if it has one, then place it.
 */
class WidgetController(private val act: Activity, private val s: LauncherState) {
    val host = AppWidgetHost(act, HOST_ID)
    private val awm = AppWidgetManager.getInstance(act)
    private var pending = AppWidgetManager.INVALID_APPWIDGET_ID

    fun providers(): List<AppWidgetProviderInfo> =
        runCatching { awm.getInstalledProvidersForProfile(Process.myUserHandle()) }.getOrDefault(emptyList())
            .sortedBy { it.loadLabel(act.packageManager).lowercase() }

    fun add(info: AppWidgetProviderInfo) {
        val id = host.allocateAppWidgetId()
        pending = id
        if (awm.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configure(id, info)
        else {
            val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            @Suppress("DEPRECATION")
            runCatching { act.startActivityForResult(ask, REQ_BIND) }.onFailure { host.deleteAppWidgetId(id) }
        }
    }

    private fun configure(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            runCatching { host.startAppWidgetConfigureActivityForResult(act, id, 0, REQ_CONFIG, null) }
                .onFailure { place(id) }
        } else place(id)
    }

    /** Called from MainActivity.onActivityResult. Returns true if the result was ours. */
    fun onResult(req: Int, res: Int, data: Intent?): Boolean {
        if (req != REQ_BIND && req != REQ_CONFIG) return false
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)?.takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID } ?: pending
        pending = AppWidgetManager.INVALID_APPWIDGET_ID
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return true
        if (res != Activity.RESULT_OK) { host.deleteAppWidgetId(id); return true }
        if (req == REQ_BIND) awm.getAppWidgetInfo(id)?.let { configure(id, it) } ?: host.deleteAppWidgetId(id)
        else place(id)
        return true
    }

    private fun place(id: Int) {
        val info = awm.getAppWidgetInfo(id) ?: run { host.deleteAppWidgetId(id); return }
        val d = act.resources.displayMetrics.density
        s.placeWidget(id, info.minWidth / d + 16f, info.minHeight / d + 16f + GRIP_H)
    }

    fun delete(id: Int) = runCatching { host.deleteAppWidgetId(id) }

    fun createView(id: Int): View? {
        val info = awm.getAppWidgetInfo(id) ?: return null
        return runCatching { host.createView(act, id, info).apply { setAppWidget(id, info) } }.getOrNull()
    }

    /** Tells the widget how much room it has so it can pick a layout. */
    fun resized(view: View, wDp: Float, hDp: Float) {
        val v = view as? AppWidgetHostView ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp)))
            else legacySize(v, wDp.toInt(), hDp.toInt())
        }
    }

    @Suppress("DEPRECATION")
    private fun legacySize(v: AppWidgetHostView, w: Int, h: Int) = v.updateAppWidgetSize(null, w, h, w, h)

    fun start() = runCatching { host.startListening() }
    fun stop() = runCatching { host.stopListening() }
}

private const val GRIP_H = 16f

/** Widgets float on the desktop like Active Desktop items: a thin grip bar to move them, a corner to resize. */
@Composable
fun WidgetLayer(s: LauncherState) {
    val ctl = s.widgetCtl ?: return
    Box(Modifier.fillMaxSize()) {
        s.widgets.toList().forEach { item -> key(item.id) { WidgetFrame(s, ctl, item.id) } }
    }
}

@Composable
private fun WidgetFrame(s: LauncherState, ctl: WidgetController, id: Int) {
    val item = s.widgets.firstOrNull { it.id == id } ?: return
    val k = s.skin
    val dens = LocalDensity.current.density
    val view = remember(id) { ctl.createView(id) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shape = if (k == SkinKind.AERO) RoundedCornerShape(6.dp) else RoundedCornerShape(0.dp)
    val frame = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(2.dp)
        SkinKind.LUNA -> Modifier.shadow(3.dp).background(Color(0xFFECE9D8)).border(1.dp, Color(0xFF0B48B8)).padding(2.dp)
        SkinKind.AERO -> Modifier.shadow(6.dp, shape).clip(shape).background(Color(0x99223348)).border(1.dp, Color(0x66FFFFFF), shape).padding(3.dp)
    }
    Column(
        Modifier.offset { IntOffset((item.x * dens).roundToInt(), (item.y * dens).roundToInt()) }
            .size(item.w.dp, item.h.dp)
            .onGloballyPositioned { coords = it }
            .then(frame),
    ) {
        // Grip bar: drag to move, long-press for the menu.
        val gripColor = when (k) { SkinKind.CLASSIC -> Pal.navy; SkinKind.LUNA -> Color(0xFF3A6EE0); SkinKind.AERO -> Color(0x33FFFFFF) }
        Row(
            Modifier.fillMaxWidth().height(GRIP_H.dp).background(gripColor)
                .pointerInput(id) {
                    detectDragGestures(
                        onDragEnd = { s.saveWidgets() },
                        onDrag = { ch, a -> ch.consume(); s.updateWidget(id) { it.copy(x = it.x + a.x / density, y = it.y + a.y / density) } },
                    )
                }
                .pointerInput(id) {
                    detectTapGestures(onLongPress = { off ->
                        val p = coords?.localToRoot(off) ?: off
                        s.menu = MenuSpec(p.x, p.y, listOf(MenuItem("Remove widget") { s.removeWidget(id) }))
                    })
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f))
            // Close box.
            Pressable(onClick = { s.removeWidget(id) }) {
                Box(Modifier.size(GRIP_H.dp), contentAlignment = Alignment.Center) { T("✕", color = Color.White, size = 10.sp) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (view != null) {
                AndroidView(
                    factory = { view.also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize(),
                    update = { ctl.resized(it, item.w - 8f, item.h - GRIP_H - 8f) },
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                    T("Widget unavailable", color = Color(0xFF666666), size = 12.sp)
                }
            }
            // Resize corner.
            Canvas(
                Modifier.align(Alignment.BottomEnd).size(22.dp).pointerInput(id) {
                    detectDragGestures(
                        onDragEnd = { s.saveWidgets() },
                        onDrag = { ch, a -> ch.consume(); s.updateWidget(id) { it.copy(w = it.w + a.x / density, h = it.h + a.y / density) } },
                    )
                },
            ) {
                val e = size.width - 3.dp.toPx()
                for (i in 1..3) {
                    val d = i * 4.dp.toPx()
                    drawLine(Color(0x99000000), Offset(e - d, e), Offset(e, e - d), 1.5f.dp.toPx())
                }
            }
        }
    }
}

/** Add Widget window: every widget installed apps offer, with its icon and minimum size. */
@Composable
fun GadgetPicker(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val ctl = s.widgetCtl
    val list = remember { ctl?.providers() ?: emptyList() }
    val d = ctx.resources.displayMetrics.density
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f).field(k).padding(2.dp).verticalScroll(rememberScrollState())) {
            if (list.isEmpty()) T("No widgets found", Modifier.padding(10.dp), color = Pal.muted(k))
            list.forEach { info ->
                val label = remember(info) { info.loadLabel(ctx.packageManager) }
                val icon: ImageBitmap? = remember(info) {
                    runCatching {
                        info.loadIcon(ctx, 0)?.toBitmap(96, 96)?.asImageBitmap()
                    }.getOrNull()
                }
                val app = remember(info) { s.repo.byPackage(info.provider.packageName)?.label ?: info.provider.packageName }
                Pressable(Modifier.fillMaxWidth(), onClick = { s.close(w); ctl?.add(info) }) { p ->
                    Row(
                        Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (icon != null) Image(icon, null, Modifier.size(40.dp)) else Image(Glyphs.gadget, null, Modifier.size(40.dp))
                        Column(Modifier.weight(1f)) {
                            T(label, color = if (p) Color.White else Color.Black, maxLines = 1)
                            T(
                                "$app · ${(info.minWidth / d).roundToInt()}×${(info.minHeight / d).roundToInt()} dp",
                                color = if (p) Color(0xDDFFFFFF) else Pal.muted(k), size = 12.sp, maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
