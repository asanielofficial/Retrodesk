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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.withTimeoutOrNull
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
private const val REQ_RECONFIG = 4103
private const val REQ_REPAIR = 4104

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
        if (req == REQ_RECONFIG) { pending = AppWidgetManager.INVALID_APPWIDGET_ID; return true }
        if (req == REQ_REPAIR) {
            repairing?.let { (old, id) -> if (res == Activity.RESULT_OK) s.replaceWidgetId(old, id) else host.deleteAppWidgetId(id) }
            repairing = null; nextRepair(); return true
        }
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
        recordProviders()
    }

    fun delete(id: Int) = runCatching { host.deleteAppWidgetId(id) }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { awm.getAppWidgetInfo(id) }.getOrNull()

    /** Saves which app each widget comes from, so a restore can re-create it. */
    fun recordProviders() {
        val m = s.prefs.widgetProviders.toMutableMap()
        s.widgets.forEach { w -> info(w.id)?.provider?.let { m[w.id] = it.flattenToString() } }
        m.keys.retainAll(s.widgets.map { it.id }.toSet())
        s.prefs.widgetProviders = m
    }

    // Widgets restored from a backup on a fresh install have ids this host never issued.
    // Each gets a new id bound to the same provider; Android may ask once per widget.
    private val repairQueue = ArrayDeque<Pair<Int, android.content.ComponentName>>()
    private var repairing: Pair<Int, Int>? = null // old id to new id awaiting the bind screen

    fun repair() {
        if (repairing != null || repairQueue.isNotEmpty()) return
        val known = s.prefs.widgetProviders
        s.widgets.filter { info(it.id) == null }.forEach { w ->
            known[w.id]?.let { android.content.ComponentName.unflattenFromString(it) }?.let { repairQueue.add(w.id to it) }
        }
        nextRepair()
    }

    private fun nextRepair() {
        val (old, cn) = repairQueue.removeFirstOrNull() ?: run { recordProviders(); return }
        val id = host.allocateAppWidgetId()
        if (runCatching { awm.bindAppWidgetIdIfAllowed(id, cn) }.getOrDefault(false)) { s.replaceWidgetId(old, id); nextRepair(); return }
        repairing = old to id
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, cn)
        @Suppress("DEPRECATION")
        runCatching { act.startActivityForResult(ask, REQ_REPAIR) }.onFailure { host.deleteAppWidgetId(id); repairing = null; nextRepair() }
    }
    fun label(id: Int): String = info(id)?.loadLabel(act.packageManager) ?: "Widget"

    /** Runs the widget's own settings screen again, when it has one. */
    fun reconfigure(id: Int) {
        runCatching { host.startAppWidgetConfigureActivityForResult(act, id, 0, REQ_RECONFIG, null) }
    }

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

private const val GRIP_H = 18f

/** Where a dragged or resized widget will land, drawn as an outline while the finger is down. */
private class WidgetGhost { var target by mutableStateOf<WidgetItem?>(null) }

/** Widgets float on the desktop like Active Desktop items: a caption to move them, a corner to resize. */
@Composable
fun WidgetLayer(s: LauncherState) {
    val ctl = s.widgetCtl ?: return
    val ghost = remember { WidgetGhost() }
    Box(Modifier.fillMaxSize()) {
        ghost.target?.let { g ->
            val shape = RoundedCornerShape(if (s.skin == SkinKind.CLASSIC) 0.dp else 6.dp)
            Box(
                Modifier.offset(g.x.dp, g.y.dp).size(g.w.dp, g.h.dp)
                    .background(Pal.selection.copy(alpha = 0.18f), shape)
                    .drawBehind {
                        val r = if (s.skin == SkinKind.CLASSIC) 0f else 6.dp.toPx()
                        drawRoundRect(
                            Pal.selection, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
                            style = Stroke(1.5f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))),
                        )
                    },
            )
        }
        s.widgets.toList().forEach { item -> key(item.id) { WidgetFrame(s, ctl, item.id, ghost) } }
    }
}

@Composable
private fun WidgetFrame(s: LauncherState, ctl: WidgetController, id: Int, ghost: WidgetGhost) {
    val item = s.widgets.firstOrNull { it.id == id } ?: return
    val k = s.skin
    val dens = LocalDensity.current.density
    val rd = remember(id) { rdKind(id) }
    val view = remember(id) { if (rd == null) ctl.createView(id) else null }
    val label = remember(id) { rd?.label ?: ctl.label(id) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var lifted by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shape = if (k == SkinKind.AERO) RoundedCornerShape(6.dp) else RoundedCornerShape(0.dp)
    val frame = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(2.dp)
        SkinKind.LUNA -> Modifier.shadow(3.dp, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
            .background(Pal.frame(true), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).padding(start = 2.dp, end = 2.dp, bottom = 2.dp)
        SkinKind.AERO -> Modifier.shadow(6.dp, shape).clip(shape).background(Pal.widgetFrame()).border(1.dp, Pal.widgetFrameLine, shape).padding(3.dp)
    }
    fun showGhost() { ghost.target = s.widgets.firstOrNull { it.id == id }?.let { if (s.widgetSnap) s.snapped(it) else null } }
    fun openMenu(off: Offset) {
        val p = coords?.localToRoot(off) ?: off
        s.menu = MenuSpec(p.x, p.y, widgetMenu(s, ctl, id))
    }
    Column(
        Modifier.offset { IntOffset((item.x * dens).roundToInt(), (item.y * dens).roundToInt()) }
            .size(item.w.dp, item.h.dp)
            .alpha(if (lifted) 0.8f else 1f)
            .onGloballyPositioned { coords = it }
            .then(frame),
    ) {
        // Caption: drag to move, long-press for the menu. A small tool-window title bar in every theme.
        val capShape = when (k) { SkinKind.CLASSIC -> RoundedCornerShape(0.dp); SkinKind.LUNA -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp); SkinKind.AERO -> RoundedCornerShape(3.dp) }
        Row(
            Modifier.fillMaxWidth().height(GRIP_H.dp)
                .then(if (k == SkinKind.AERO) Modifier.background(Pal.widgetGrip, capShape) else Modifier.background(Pal.titleBrush(true), capShape))
                // Same as desktop icons: hold for a moment to pick it up, then drag; let go without moving for the menu.
                .pointerInput(id, s.iconHoldMs) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val slop = viewConfiguration.touchSlop
                        var total = Offset.Zero
                        val first: String? = withTimeoutOrNull(s.iconHoldMs.toLong()) {
                            var r: String? = null
                            while (r == null) {
                                val ch = awaitPointerEvent().changes.first()
                                if (!ch.pressed) r = "up"
                                else { total += ch.positionChange(); if (total.getDistance() > slop) r = "move" }
                            }
                            r
                        }
                        if (first != null) return@awaitEachGesture
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        lifted = true; s.widgetToFront(id); showGhost()
                        total = Offset.Zero
                        var moving = false
                        while (true) {
                            val ch = awaitPointerEvent().changes.first()
                            if (!ch.pressed) break
                            val d = ch.positionChange()
                            if (!moving) {
                                total += d
                                if (total.getDistance() > slop) { moving = true; s.menu = null; s.updateWidget(id) { it.copy(x = it.x + total.x / density, y = it.y + total.y / density) }; showGhost() }
                            } else {
                                ch.consume()
                                s.updateWidget(id) { it.copy(x = it.x + d.x / density, y = it.y + d.y / density) }; showGhost()
                            }
                        }
                        ghost.target = null; lifted = false; s.settleWidget(id)
                        if (!moving) openMenu(down.position)
                    }
                }
                .padding(start = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fg = if (k == SkinKind.AERO) Pal.widgetGripText else Pal.titleText
            T(label, Modifier.weight(1f), color = fg, size = 10.sp, bold = k != SkinKind.AERO, maxLines = 1)
            // Menu and close boxes.
            Pressable(onClick = { coords?.let { openMenu(Offset(it.size.width.toFloat() - 40f, 0f)) } }) {
                Box(Modifier.size(GRIP_H.dp), contentAlignment = Alignment.Center) { T("▾", color = fg, size = 11.sp) }
            }
            Pressable(onClick = { s.removeWidget(id) }) { p ->
                Box(Modifier.padding(1.dp).size((GRIP_H - 2).dp).then(
                    when (k) {
                        SkinKind.CLASSIC -> Modifier.raised(k, p)
                        else -> Modifier.background(Pal.capBase(true).let { if (p) darker(it, 0.2f) else it }, RoundedCornerShape(3.dp))
                            .border(1.dp, Pal.capOutline, RoundedCornerShape(3.dp))
                    },
                ), contentAlignment = Alignment.Center) { T("✕", color = Pal.capGlyph(true), size = 9.sp, bold = true) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).then(if (k == SkinKind.LUNA) Modifier.background(Pal.face) else Modifier)) {
            if (rd != null) RdWidgetBody(s, id, rd)
            else if (view != null) {
                AndroidView(
                    factory = { view.also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize(),
                    update = { ctl.resized(it, item.w - 8f, item.h - GRIP_H - 8f) },
                )
            } else {
                Box(Modifier.fillMaxSize().background(Pal.window), contentAlignment = Alignment.Center) {
                    T("Widget unavailable", color = Pal.muted, size = 12.sp)
                }
            }
            // Resize corner.
            Canvas(
                Modifier.align(Alignment.BottomEnd).size(24.dp).pointerInput(id) {
                    detectDragGestures(
                        onDragStart = { s.widgetToFront(id); showGhost() },
                        onDragEnd = { ghost.target = null; s.settleWidget(id) },
                        onDragCancel = { ghost.target = null; s.settleWidget(id) },
                        onDrag = { ch, a -> ch.consume(); s.updateWidget(id) { it.copy(w = it.w + a.x / density, h = it.h + a.y / density) }; showGhost() },
                    )
                },
            ) {
                // Size grip: the classic three diagonal ridges, light over shadow.
                val e = size.width - 3.dp.toPx()
                for (i in 1..3) {
                    val d = i * 4.dp.toPx()
                    drawLine(Pal.light, Offset(e - d - 1.dp.toPx(), e), Offset(e, e - d - 1.dp.toPx()), 1.dp.toPx())
                    drawLine(Pal.resizeGrip, Offset(e - d, e), Offset(e, e - d), 1.5f.dp.toPx())
                }
            }
        }
    }
}

/** Long-press menu for a widget. */
private fun widgetMenu(s: LauncherState, ctl: WidgetController, id: Int): List<MenuItem> = buildList {
    val item = s.widgets.firstOrNull { it.id == id }
    val now = item?.let { s.cellsFor(it.w, it.h) }
    val sizes = listOf(1 to 1, 2 to 1, 2 to 2, 3 to 2, 4 to 1, 4 to 2, 4 to 3)
        .filter { (cx, cy) -> cx <= s.cols && cy <= s.rows }
    add(MenuItem("Bring to front", bold = true) { s.widgetToFront(id) })
    add(MenuItem("Size", sub = sizes.map { (cx, cy) ->
        MenuItem("$cx × $cy", checked = now == (cx to cy), radio = true) { s.resizeWidgetCells(id, cx, cy) }
    }))
    if (ctl.info(id)?.configure != null) add(MenuItem("Widget settings…") { ctl.reconfigure(id) })
    add(MenuItem("-"))
    add(MenuItem("Snap to grid", checked = s.widgetSnap) {
        s.widgetSnap = !s.widgetSnap; s.saveSettings(); if (s.widgetSnap) s.snapAllWidgets()
    })
    add(MenuItem("Add another widget…") { s.open(Builtin.GADGETS) })
    add(MenuItem("-"))
    add(MenuItem("Remove widget") { s.removeWidget(id) })
}

/** Add Widget window: a search box, then every widget grouped by app, with its icon and size. */
@Composable
fun GadgetPicker(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val ctl = s.widgetCtl
    val d = ctx.resources.displayMetrics.density
    // Labels and app names load once; icons load lazily per row.
    val all = remember {
        (ctl?.providers() ?: emptyList()).map { info ->
            val app = s.repo.byPackage(info.provider.packageName)?.label ?: info.provider.packageName
            PickerEntry(info, info.loadLabel(ctx.packageManager), app)
        }
    }
    var q by remember { mutableStateOf("") }
    val shown = remember(q, all) {
        val t = q.trim()
        (if (t.isEmpty()) all else all.filter { it.label.contains(t, true) || it.app.contains(t, true) })
            .groupBy { it.app }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(38.dp).field(k).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(Glyphs.search, null, Modifier.size(18.dp))
            Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (q.isEmpty()) T("Search widgets", color = Pal.muted, maxLines = 1)
                BasicTextField(
                    q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                )
            }
            if (q.isNotEmpty()) Pressable(onClick = { q = "" }) {
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { T("✕", color = Pal.muted) }
            }
        }
        val rdShown = remember(q) { val t = q.trim(); RdWidget.entries.filter { t.isEmpty() || it.label.contains(t, true) || "retrodesk".contains(t, true) } }
        val count = shown.values.sumOf { it.size }
        T(
            if (q.isBlank()) "${all.size} widgets from ${shown.size} apps" else "$count of ${all.size} widgets",
            color = Pal.muted, size = 12.sp, maxLines = 1,
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f).field(k).padding(2.dp)) {
            if (all.isEmpty() && rdShown.isEmpty()) item { T("No widgets found", Modifier.padding(10.dp), color = Pal.muted) }
            else if (shown.isEmpty() && rdShown.isEmpty()) item { T("No widgets match \u201C${q.trim()}\u201D.", Modifier.padding(10.dp), color = Pal.muted) }
            if (rdShown.isNotEmpty()) {
                item(key = "h:rd") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        T("RetroDesk", color = Pal.legend, bold = true, size = 12.sp, maxLines = 1)
                        Box(Modifier.weight(1f).height(1.dp).background(Pal.groupLine))
                    }
                }
                items(rdShown, key = { "rd:" + it.name }) { e ->
                    Pressable(Modifier.fillMaxWidth(), onClick = { s.close(w); s.addRdWidget(e) }) { p ->
                        Row(
                            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Image(Glyphs.gadget, null, Modifier.size(36.dp)) }
                            Column(Modifier.weight(1f)) {
                                T(e.label, color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                                val (cx, cy) = s.cellsFor(e.w, e.h)
                                T("$cx × $cy", color = if (p) Pal.selectionMuted else Pal.muted, size = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            shown.forEach { (app, entries) ->
                item(key = "h:$app") {
                    // Group header, styled like a list group in each theme.
                    Row(
                        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        T(app, color = Pal.legend, bold = true, size = 12.sp, maxLines = 1)
                        Box(Modifier.weight(1f).height(1.dp).background(Pal.groupLine))
                    }
                }
                items(entries, key = { it.info.provider.flattenToString() + it.label }) { e ->
                    val icon: ImageBitmap? = remember(e.info) {
                        runCatching { e.info.loadIcon(ctx, 0) }.getOrNull()
                            ?.let { dr -> runCatching { dr.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
                    }
                    val (cx, cy) = s.cellsFor(e.info.minWidth / d, e.info.minHeight / d)
                    Pressable(Modifier.fillMaxWidth(), onClick = { s.close(w); ctl?.add(e.info) }) { p ->
                        Row(
                            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                if (icon != null) Image(icon, null, Modifier.size(44.dp)) else Image(Glyphs.gadget, null, Modifier.size(36.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                T(e.label, color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                                T("$cx × $cy", color = if (p) Pal.selectionMuted else Pal.muted, size = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class PickerEntry(val info: AppWidgetProviderInfo, val label: String, val app: String)
