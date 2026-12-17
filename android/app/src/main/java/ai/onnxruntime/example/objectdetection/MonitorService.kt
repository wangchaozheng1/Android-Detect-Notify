package ai.onnxruntime.example.objectdetection

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.*
import kotlinx.coroutines.flow.MutableStateFlow

internal object Notices {
    const val SERVICE = "monitor_active"
    const val EVENTS = "monitor_events"
    const val STOP = "stop_monitor"

    val banners = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)

    fun banner(text: String) { banners.tryEmit(text) }

    fun openChannel(c: Context) {
        val fallback = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:" + c.packageName))
        val settings = if (Build.VERSION.SDK_INT >= 26) Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, EVENTS) else fallback
        runCatching { c.startActivity(settings) }.onFailure { c.startActivity(fallback) }
    }

    fun prepare(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = c.getSystemService(NotificationManager::class.java)!!
            manager.createNotificationChannel(NotificationChannel(SERVICE, tr(R.string.ui_continuous_monitoring), NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(NotificationChannel(EVENTS, tr(R.string.ui_object_and_bite_alerts), NotificationManager.IMPORTANCE_HIGH))
        }
    }

    fun allowed(c: Context, channel: String): Boolean {
        val m = NotificationManagerCompat.from(c)
        return m.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 26 ||
            m.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE)
    }

    private fun base(c: Context, channel: String): NotificationCompat.Builder {
        val launch = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return NotificationCompat.Builder(c, channel)
            .setContentIntent(PendingIntent.getActivity(c, 1, launch, PendingIntent.FLAG_IMMUTABLE))
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    }

    fun ongoing(c: Context): Notification {
        val stop = Intent(c, MonitorService::class.java).setAction(STOP)
        return base(c, SERVICE).setContentTitle(tr(R.string.ui_detect_notify_monitoring_in_background))
            .setContentText(tr(R.string.ui_camera_active_tap_to_view)).setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_pause, tr(R.string.ui_stop_monitoring),
                PendingIntent.getService(c, 2, stop, PendingIntent.FLAG_IMMUTABLE)).build()
    }

    private var nextEvent = 42

    @Synchronized
    fun alert(c: Context, message: String): Boolean {
        if (!allowed(c, EVENTS)) return false
        val notice = base(c, EVENTS).setContentTitle(tr(R.string.ui_detect_notify_target_detected))
            .setContentText(message).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(false).setShowWhen(true).setWhen(System.currentTimeMillis())
            .setPriority(NotificationCompat.PRIORITY_MAX).setAutoCancel(true)
            .setDefaults(Notification.DEFAULT_SOUND).build()
        return runCatching {
            val manager = c.getSystemService(NotificationManager::class.java)!!
            // Post a fresh event instead of editing an old, already silenced notification.
            val id = nextEvent
            nextEvent = if (id == 42) 43 else 42
            manager.cancel(nextEvent)
            manager.notify(id, notice)
        }.isSuccess
    }
}

internal class MonitorService : Service(), LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.CREATED
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Notices.STOP || !Notices.allowed(this, Notices.SERVICE)) {
            stopped.value = true
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(41, Notices.ongoing(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            } else startForeground(41, Notices.ongoing(this))
            registry.currentState = Lifecycle.State.STARTED
            active.value = this
        } catch (e: RuntimeException) {
            android.util.Log.e("ORTObjectDetection", tr(R.string.ui_cannot_start_background_monitoring), e)
            stopped.value = true
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        if (active.value === this) active.value = null
        registry.currentState = Lifecycle.State.DESTROYED
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    companion object {
        val active = MutableStateFlow<MonitorService?>(null)
        val stopped = MutableStateFlow(false)
    }
}
