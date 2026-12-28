package dev.retrodesk.plugin.recorder

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Does nothing. It only lets RetroDesk find this plugin. */
class Marker : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
