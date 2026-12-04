package com.example.screendimmer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

class DimmerService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlay: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val channel = NotificationChannel(
            CHANNEL_ID, "Screen Dimmer", NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                if (overlay == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                applyLevel(intent.getIntExtra(EXTRA_LEVEL, savedLevel(this)))
                return START_STICKY
            }
        }

        // ACTION_START, or a null intent when the system restarts the service.
        // Must call startForeground quickly after startForegroundService().
        enterForeground()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val level = intent?.getIntExtra(EXTRA_LEVEL, -1)?.takeIf { it >= 0 } ?: savedLevel(this)
        showOverlay(level)
        isRunning = true
        return START_STICKY
    }

    private fun enterForeground() {
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun showOverlay(level: Int) {
        if (overlay != null) {
            applyLevel(level)
            return
        }

        val view = View(this).apply { setBackgroundColor(Color.BLACK) }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NOT_TOUCHABLE lets every tap and swipe pass through to the app underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = clampLevel(level) / 100f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowManager.addView(view, params)
        overlay = view
        overlayParams = params
    }

    private fun applyLevel(level: Int) {
        val view = overlay ?: return
        val params = overlayParams ?: return
        params.alpha = clampLevel(level) / 100f
        windowManager.updateViewLayout(view, params)
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java), flags
        )
        val stop = PendingIntent.getService(
            this, 0,
            Intent(this, DimmerService::class.java).setAction(ACTION_STOP),
            flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openApp)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notif_off),
                stop
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    override fun onDestroy() {
        overlay?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
                // View was already gone
            }
        }
        overlay = null
        overlayParams = null
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.screendimmer.START"
        const val ACTION_UPDATE = "com.example.screendimmer.UPDATE"
        const val ACTION_STOP = "com.example.screendimmer.STOP"
        const val EXTRA_LEVEL = "level"

        const val MIN_LEVEL = 5
        const val MAX_LEVEL = 80 // Android 12+ blocks touch pass-through above 0.8 opacity
        const val DEFAULT_LEVEL = 50

        private const val CHANNEL_ID = "dimmer_channel"
        private const val NOTIFICATION_ID = 1
        private const val PREFS = "dimmer"
        private const val KEY_LEVEL = "level"

        @Volatile
        var isRunning = false

        fun clampLevel(level: Int) = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

        private fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun savedLevel(context: Context): Int =
            clampLevel(prefs(context).getInt(KEY_LEVEL, DEFAULT_LEVEL))

        fun saveLevel(context: Context, level: Int) {
            prefs(context).edit().putInt(KEY_LEVEL, clampLevel(level)).apply()
        }
    }
}
