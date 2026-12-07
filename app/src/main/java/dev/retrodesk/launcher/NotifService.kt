package dev.retrodesk.launcher

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat

/** One of a notification's own buttons. [input] is set when the button takes typed text (Reply). */
class NotifAction(val title: String, val intent: PendingIntent?, val input: RemoteInput?)

data class TrayNotif(
    val key: String,
    val pkg: String,
    val title: String,
    val text: String,
    val time: Long,
    val intent: PendingIntent?,
    val clearable: Boolean,
    val ongoing: Boolean = false,
    val subText: String = "",
    /** Expanded text (BigTextStyle) or the lines of an InboxStyle / messaging notification. */
    val bigText: String = "",
    val picture: ImageBitmap? = null,
    /** Progress 0..1, or -1 for an indeterminate bar, or null for none. */
    val progress: Float? = null,
    val actions: List<NotifAction> = emptyList(),
    /** A player's notification; shown as a mini player instead of a card. */
    val media: Boolean = false,
)

/** Shared between the listener service and the UI. Values are Compose state, so the tray redraws on change. */
object NotifHub {
    var items by mutableStateOf<List<TrayNotif>>(emptyList())
    /** Recently removed notifications, newest first; kept in memory only. */
    var history by mutableStateOf<List<TrayNotif>>(emptyList())
    var connected by mutableStateOf(false)
    internal var service: NotifService? = null

    fun dismiss(key: String) {
        runCatching { service?.cancelNotification(key) }
    }

    /** A current notification by key, else the newest matching one from history. */
    fun find(key: String?): TrayNotif? = items.firstOrNull { it.key == key } ?: history.firstOrNull { it.key == key }

    fun dismissApp(pkg: String) = items.filter { it.pkg == pkg && it.clearable }.forEach { dismiss(it.key) }

    fun clearAll() {
        runCatching { service?.cancelAllNotifications() }
    }

    /**
     * Sends a notification's PendingIntent, explicitly allowing it to start an activity (Android 14+ blocks that
     * by default, which is why Open app did nothing). False if it was missing, cancelled or refused.
     */
    private fun send(pi: PendingIntent?): Boolean {
        pi ?: return false
        return runCatching {
            val opts = if (android.os.Build.VERSION.SDK_INT >= 34)
                android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            else null
            pi.send(null, 0, null, null, null, null, opts)
            true
        }.getOrDefault(false)
    }

    fun open(n: TrayNotif): Boolean = send(n.intent)

    fun act(a: NotifAction): Boolean = send(a.intent)

    /** Sends typed text through a Reply action. */
    fun reply(ctx: Context, a: NotifAction, text: String): Boolean {
        val input = a.input ?: return false
        val pi = a.intent ?: return false
        return runCatching {
            val fill = Intent()
            RemoteInput.addResultsToIntent(arrayOf(input), fill, Bundle().apply { putCharSequence(input.resultKey, text) })
            pi.send(ctx, 0, fill)
        }.isSuccess
    }

    fun hasAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    internal fun remember(n: TrayNotif) {
        history = (listOf(n) + history.filter { it.key != n.key || it.time != n.time }).take(60)
    }
}

class NotifService : NotificationListenerService() {
    override fun onListenerConnected() {
        NotifHub.service = this
        NotifHub.connected = true
        MediaHub.start(this)
        refresh()
    }

    override fun onListenerDisconnected() {
        NotifHub.connected = false
        NotifHub.service = null
        MediaHub.stop()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!SecureMode.on && !sbn.isOngoing && !sbn.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) && (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0) {
            runCatching { NotifHub.remember(convert(sbn)) }
        }
        refresh()
    }

    private fun refresh() {
        // Secure Mode shows no notifications from anything outside RetroDesk.
        if (SecureMode.on) { NotifHub.items = emptyList(); return }
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        NotifHub.items = active
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 && it.packageName != packageName }
            .mapNotNull { runCatching { convert(it) }.getOrNull() }
            // Ongoing items with nothing to show (silent foreground services) are noise.
            .filter { !it.ongoing || it.title.isNotBlank() || it.text.isNotBlank() }
            .sortedByDescending { it.time }
    }

    private fun convert(sbn: StatusBarNotification): TrayNotif {
        val n = sbn.notification
        val e = n.extras
        val lines = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        val messages = runCatching {
            @Suppress("DEPRECATION")
            e.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { p ->
                (p as? Bundle)?.let { b ->
                    val who = b.getCharSequence("sender")?.toString()
                    val text = b.getCharSequence("text")?.toString() ?: return@let null
                    if (who.isNullOrBlank()) text else "$who: $text"
                }
            }?.takeLast(6)?.joinToString("\n")
        }.getOrNull()
        val big = e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: messages ?: lines ?: ""
        val max = e.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = when {
            e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) -> -1f
            max > 0 -> e.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max
            else -> null
        }
        @Suppress("DEPRECATION")
        val picture = runCatching { (e.get(Notification.EXTRA_PICTURE) as? Bitmap)?.let { scaleDown(it).asImageBitmap() } }.getOrNull()
        val actions = n.actions.orEmpty().mapNotNull { a ->
            val title = a.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            NotifAction(title, a.actionIntent, a.remoteInputs?.firstOrNull { it.allowFreeFormInput })
        }
        return TrayNotif(
            key = sbn.key,
            pkg = sbn.packageName,
            title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            time = sbn.postTime,
            intent = n.contentIntent,
            clearable = sbn.isClearable,
            ongoing = sbn.isOngoing,
            subText = e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
            bigText = big.takeIf { it != e.getCharSequence(Notification.EXTRA_TEXT)?.toString() }.orEmpty(),
            picture = picture,
            progress = progress,
            actions = actions,
            media = e.containsKey(Notification.EXTRA_MEDIA_SESSION),
        )
    }

    /** Pictures can be huge; keep them to a window-sized thumbnail. */
    private fun scaleDown(b: Bitmap): Bitmap {
        val maxW = 720
        if (b.width <= maxW) return b
        return Bitmap.createScaledBitmap(b, maxW, (b.height * maxW.toFloat() / b.width).toInt().coerceAtLeast(1), true)
    }
}
