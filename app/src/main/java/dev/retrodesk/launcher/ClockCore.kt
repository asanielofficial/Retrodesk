package dev.retrodesk.launcher

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Calendar

/** days: bit 0 = Monday … bit 6 = Sunday; 0 means once. sound: "" for the default, else "file|display name". */
data class AlarmItem(val id: Int, val hour: Int, val minute: Int, val days: Int, val label: String, val on: Boolean, val sound: String) {
    val soundFile get() = sound.substringBefore('|')
    val soundName get() = if (sound.isEmpty()) "Default" else sound.substringAfter('|')
}

/** A countdown. endAt is a wall-clock time while running; leftMs is what remains while paused. */
data class TimerItem(val id: Int, val totalMs: Long, val endAt: Long, val leftMs: Long) {
    val running get() = endAt > 0L
    fun remaining(now: Long) = if (running) (endAt - now).coerceAtLeast(0L) else leftMs
}

/** Alarms and timers live in settings so the receivers can reach them without the launcher running. */
object ClockStore {
    fun alarms(p: Prefs): List<AlarmItem> = runCatching {
        val a = org.json.JSONArray(p.alarmsJson)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            AlarmItem(o.getInt("id"), o.getInt("h"), o.getInt("m"), o.optInt("d"), o.optString("l"), o.optBoolean("on", true), o.optString("s"))
        }
    }.getOrDefault(emptyList())

    fun saveAlarms(p: Prefs, list: List<AlarmItem>) {
        val a = org.json.JSONArray()
        list.forEach { a.put(org.json.JSONObject().put("id", it.id).put("h", it.hour).put("m", it.minute).put("d", it.days).put("l", it.label).put("on", it.on).put("s", it.sound)) }
        p.alarmsJson = a.toString()
    }

    fun timers(p: Prefs): List<TimerItem> = runCatching {
        val a = org.json.JSONArray(p.timersJson)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            TimerItem(o.getInt("id"), o.getLong("t"), o.getLong("e"), o.getLong("r"))
        }
    }.getOrDefault(emptyList())

    fun saveTimers(p: Prefs, list: List<TimerItem>) {
        val a = org.json.JSONArray()
        list.forEach { a.put(org.json.JSONObject().put("id", it.id).put("t", it.totalMs).put("e", it.endAt).put("r", it.leftMs)) }
        p.timersJson = a.toString()
    }

    /** The next time [a] rings after [from], in milliseconds. */
    fun nextTime(a: AlarmItem, from: Long = System.currentTimeMillis()): Long {
        for (add in 0..7) {
            val c = Calendar.getInstance().apply {
                timeInMillis = from; add(Calendar.DAY_OF_YEAR, add)
                set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (c.timeInMillis <= from) continue
            val bit = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
            if (a.days == 0 || a.days and (1 shl bit) != 0) return c.timeInMillis
        }
        return from + 24 * 3600_000L
    }

    /** The soonest enabled alarm or running timer, or null. */
    fun nextEvent(p: Prefs): Long? {
        val now = System.currentTimeMillis()
        val a = alarms(p).filter { it.on }.map { nextTime(it, now) }
        val t = timers(p).filter { it.running }.map { it.endAt }
        return (a + t).minOrNull()
    }

    fun newId(used: List<Int>): Int = (used.maxOrNull() ?: 0) + 1

    private fun fire(ctx: Context, kind: String, id: Int, label: String = "", sound: String = ""): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(ClockReceivers.FIRE)
            .putExtra("kind", kind).putExtra("id", id).putExtra("label", label).putExtra("sound", sound)
        val code = when (kind) { "a" -> id; "t" -> 100_000 + id; else -> 200_000 + id }
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun show(ctx: Context): PendingIntent =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("open", Builtin.CLOCK.key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Rings at [at] even when RetroDesk isn't running; shows in the system's next-alarm indicator, so no extra permission is needed. */
    fun schedule(ctx: Context, kind: String, id: Int, at: Long, label: String = "", sound: String = "") {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show(ctx)), fire(ctx, kind, id, label, sound)) }
    }

    fun cancel(ctx: Context, kind: String, id: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(fire(ctx, kind, id)) }
    }

    /** After a reboot or an update, which clear scheduled alarms. */
    fun rescheduleAll(ctx: Context) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        alarms(p).forEach { a -> if (a.on) schedule(ctx, "a", a.id, nextTime(a, now), a.label, a.sound) else cancel(ctx, "a", a.id) }
        timers(p).forEach { t -> if (t.running) schedule(ctx, "t", t.id, t.endAt, "", "") }
    }

    /** Turns [a] on or off, scheduling or cancelling its ring. */
    fun sync(ctx: Context, a: AlarmItem) {
        if (a.on) schedule(ctx, "a", a.id, nextTime(a), a.label, a.sound) else cancel(ctx, "a", a.id)
    }
}

object ClockReceivers {
    const val FIRE = "dev.retrodesk.launcher.ALARM_FIRE"
    const val SNOOZE = "dev.retrodesk.launcher.ALARM_SNOOZE"
    const val DISMISS = "dev.retrodesk.launcher.ALARM_DISMISS"
    const val SNOOZE_MIN = 10
}

/** Alarm time reached, snooze or dismiss tapped, or the phone restarted. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            ClockReceivers.FIRE -> {
                val kind = i.getStringExtra("kind") ?: "a"
                val id = i.getIntExtra("id", 0)
                val p = Prefs(ctx)
                var label = i.getStringExtra("label") ?: ""
                var sound = i.getStringExtra("sound") ?: ""
                if (kind == "a") {
                    val list = ClockStore.alarms(p)
                    val a = list.firstOrNull { it.id == id }
                    if (a != null) {
                        label = a.label; sound = a.sound
                        // Repeating alarms are set for their next day; one-off alarms switch off.
                        val next = if (a.days != 0) a.copy() else a.copy(on = false)
                        ClockStore.saveAlarms(p, list.map { if (it.id == id) next else it })
                        if (next.on) ClockStore.schedule(ctx, "a", id, ClockStore.nextTime(next), next.label, next.sound)
                    }
                } else if (kind == "t") {
                    ClockStore.saveTimers(p, ClockStore.timers(p).filter { it.id != id })
                }
                val svc = Intent(ctx, AlarmService::class.java).putExtra("kind", kind).putExtra("label", label).putExtra("sound", sound)
                runCatching { ContextCompat.startForegroundService(ctx, svc) }
            }
            ClockReceivers.SNOOZE -> {
                ctx.stopService(Intent(ctx, AlarmService::class.java))
                val label = i.getStringExtra("label") ?: ""
                val sound = i.getStringExtra("sound") ?: ""
                ClockStore.schedule(ctx, "s", 1, System.currentTimeMillis() + ClockReceivers.SNOOZE_MIN * 60_000L, label, sound)
            }
            ClockReceivers.DISMISS -> ctx.stopService(Intent(ctx, AlarmService::class.java))
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ClockStore.rescheduleAll(ctx)
        }
    }
}

/** Plays the alarm or timer sound, vibrates, and shows a notification with Snooze and Dismiss until stopped (or a minute passes). */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val kind = intent?.getStringExtra("kind") ?: "a"
        val label = intent?.getStringExtra("label") ?: ""
        val sound = intent?.getStringExtra("sound") ?: ""
        val isTimer = kind == "t"
        val title = label.ifBlank { if (isTimer) "Timer" else "Alarm" }

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Alarms and timers", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) },
        )
        fun act(action: String, text: String): NotificationCompat.Action {
            val pi = PendingIntent.getBroadcast(
                this, action.hashCode(),
                Intent(this, AlarmReceiver::class.java).setAction(action).putExtra("label", label).putExtra("sound", sound),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return NotificationCompat.Action(0, text, pi)
        }
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).putExtra("open", Builtin.CLOCK.key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title).setContentText(if (isTimer) "Time's up" else "Alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .apply { if (!isTimer) addAction(act(ClockReceivers.SNOOZE, "Snooze")) }
            .addAction(act(ClockReceivers.DISMISS, "Dismiss"))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)

        startSound(sound)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, 60_000L)
        return START_NOT_STICKY
    }

    private fun startSound(sound: String) {
        stopSound()
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            val file = sound.substringBefore('|').takeIf { it.isNotEmpty() }?.let { File(filesDir, it) }?.takeIf { it.exists() }
            if (file != null) mp.setDataSource(file.path)
            else mp.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            mp.isLooping = true
            mp.prepare(); mp.start()
            player = mp
        }
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31) (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0))
        }
    }

    private fun stopSound() {
        runCatching { player?.stop(); player?.release() }
        player = null
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31) (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            v.cancel()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "retrodesk_alarms"
        private const val NOTIF_ID = 4401
    }
}
