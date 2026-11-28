package dev.retrodesk.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat

data class TrayNotif(
    val key: String,
    val pkg: String,
    val title: String,
    val text: String,
    val time: Long,
    val intent: PendingIntent?,
    val clearable: Boolean,
)

/** Shared between the listener service and the UI. Values are Compose state, so the tray redraws on change. */
object NotifHub {
    var items by mutableStateOf<List<TrayNotif>>(emptyList())
    var connected by mutableStateOf(false)
    internal var service: NotifService? = null

    fun dismiss(key: String) {
        runCatching { service?.cancelNotification(key) }
    }

    fun clearAll() {
        runCatching { service?.cancelAllNotifications() }
    }

    fun open(n: TrayNotif) {
        runCatching { n.intent?.send() }
    }

    fun hasAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
}

class NotifService : NotificationListenerService() {
    override fun onListenerConnected() {
        NotifHub.service = this
        NotifHub.connected = true
        refresh()
    }

    override fun onListenerDisconnected() {
        NotifHub.connected = false
        NotifHub.service = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        NotifHub.items = active
            .filter { !it.isOngoing && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .map { sbn ->
                val e = sbn.notification.extras
                TrayNotif(
                    key = sbn.key,
                    pkg = sbn.packageName,
                    title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    time = sbn.postTime,
                    intent = sbn.notification.contentIntent,
                    clearable = sbn.isClearable,
                )
            }
            .sortedByDescending { it.time }
    }
}
