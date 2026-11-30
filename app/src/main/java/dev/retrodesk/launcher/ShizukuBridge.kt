package dev.retrodesk.launcher

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku

/** Connection to Shizuku and to our [DisplayService] running under it. All state is Compose state. */
object ShizukuBridge {
    enum class Status { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, CONNECTING, READY, UNSUPPORTED }

    var status by mutableStateOf(Status.NOT_RUNNING); private set
    var service: IDisplayService? = null; private set
    private var app: Context? = null
    private const val REQ = 4207
    private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder?.takeIf { it.pingBinder() }?.let { IDisplayService.Stub.asInterface(it) }
            status = if (service != null) Status.READY else Status.NOT_RUNNING
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            refresh()
        }
    }

    private val args by lazy {
        val ctx = app!!
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }.getOrDefault(1)
        Shizuku.UserServiceArgs(ComponentName(ctx.packageName, DisplayService::class.java.name))
            .daemon(false).processNameSuffix("vdisplay").debuggable(false).version(version)
    }

    fun init(ctx: Context) {
        if (app != null) return
        app = ctx.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { service = null; status = Status.NOT_RUNNING }
        Shizuku.addRequestPermissionResultListener { code, result ->
            if (code == REQ) { if (result == PackageManager.PERMISSION_GRANTED) bind() else status = Status.NO_PERMISSION }
        }
        refresh()
    }

    fun refresh() {
        val ctx = app ?: return
        status = when {
            !Shizuku.pingBinder() -> {
                val installed = runCatching { ctx.packageManager.getPackageInfo(SHIZUKU_PKG, 0) }.isSuccess
                if (installed) Status.NOT_RUNNING else Status.NOT_INSTALLED
            }
            Shizuku.isPreV11() -> Status.UNSUPPORTED
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Status.NO_PERMISSION
            service != null -> Status.READY
            else -> { bind(); Status.CONNECTING }
        }
    }

    fun requestPermission() {
        runCatching { if (Shizuku.pingBinder()) Shizuku.requestPermission(REQ) }
    }

    private fun bind() {
        if (service != null) return
        status = Status.CONNECTING
        runCatching { Shizuku.bindUserService(args, conn) }.onFailure { status = Status.NOT_RUNNING }
    }

    fun describe(s: Status): String = when (s) {
        Status.NOT_INSTALLED -> "Shizuku isn't installed. Install it from GitHub or Google Play, start it, then come back."
        Status.NOT_RUNNING -> "Shizuku isn't running. Open Shizuku and start it (wireless debugging works without a computer)."
        Status.NO_PERMISSION -> "RetroDesk needs permission to use Shizuku."
        Status.CONNECTING -> "Connecting to Shizuku…"
        Status.READY -> "Ready. Android apps open inside RetroDesk windows."
        Status.UNSUPPORTED -> "This Shizuku version is too old. Update Shizuku."
    }
}
