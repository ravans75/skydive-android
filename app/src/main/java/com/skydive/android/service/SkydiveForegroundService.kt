package com.skydive.android.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.skydive.android.MainActivity
import com.skydive.android.R
import com.skydive.android.SkydiveApplication

class SkydiveForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundCompat(withMediaProjection = false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SkydiveApplication
        when (intent?.action) {
            ACTION_START_OVERLAY -> {
                startForegroundCompat(withMediaProjection = app.captureManager.hasMediaProjection.value)
                app.engine.showOverlay()
            }
            ACTION_STOP_OVERLAY -> {
                app.engine.emergencyStop("Overlay stopped")
                app.engine.hideOverlay()
                app.captureManager.endProjection()
                stopSelf()
            }
            ACTION_EMERGENCY_STOP -> {
                app.engine.emergencyStop("Stopped from notification")
            }
            ACTION_TOGGLE_LISTEN -> {
                app.engine.onPrimaryMicPressed()
            }
            ACTION_STOP_PROJECTION -> {
                app.captureManager.endProjection()
                startForegroundCompat(withMediaProjection = false)
            }
            ACTION_PROJECTION_READY -> {
                // CRITICAL Android 14/15 fix: promote foreground service type to MEDIA_PROJECTION
                // BEFORE calling MediaProjectionManager.getMediaProjection().
                val promoted = startForegroundCompat(withMediaProjection = true)
                if (!promoted) {
                    app.captureManager.reportError(
                        "Android blocked MediaProjection foreground service. Please grant Screen Share again."
                    )
                    return START_STICKY
                }
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                if (data != null) {
                    val metrics = resources.displayMetrics
                    val settings = app.settingsRepository.settings.value
                    app.engine.captureManager.beginProjection(
                        resultCode = resultCode,
                        consentIntent = data,
                        widthPx = metrics.widthPixels.coerceAtLeast(1),
                        heightPx = metrics.heightPixels.coerceAtLeast(1),
                        dpi = metrics.densityDpi,
                        fps = settings.liveStreamFps,
                        maxDim = settings.maxImageDimension
                    )
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        (application as? SkydiveApplication)?.engine?.hideOverlay()
        (application as? SkydiveApplication)?.captureManager?.endProjection()
    }

    private fun startForegroundCompat(withMediaProjection: Boolean): Boolean {
        val notification = buildNotification(isStreaming = withMediaProjection)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val type = if (withMediaProjection) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIFICATION_ID, notification, type)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && withMediaProjection) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse {
            false
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(isStreaming: Boolean): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SkydiveForegroundService::class.java).setAction(ACTION_STOP_OVERLAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val listenIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, SkydiveForegroundService::class.java).setAction(ACTION_TOGGLE_LISTEN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (isStreaming) {
            "Skydive Live Video Share Active"
        } else {
            "Skydive Voice Control Active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("Tap floating pill to speak • Double-tap to stop")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(0, "Speak", listenIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "skydive_agent_channel"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START_OVERLAY = "com.skydive.android.START_OVERLAY"
        const val ACTION_STOP_OVERLAY = "com.skydive.android.STOP_OVERLAY"
        const val ACTION_EMERGENCY_STOP = "com.skydive.android.EMERGENCY_STOP"
        const val ACTION_TOGGLE_LISTEN = "com.skydive.android.TOGGLE_LISTEN"
        const val ACTION_PROJECTION_READY = "com.skydive.android.PROJECTION_READY"
        const val ACTION_STOP_PROJECTION = "com.skydive.android.STOP_PROJECTION"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA_INTENT = "data_intent"

        fun startOverlay(context: Context) {
            val intent = Intent(context, SkydiveForegroundService::class.java).setAction(ACTION_START_OVERLAY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopOverlay(context: Context) {
            val intent = Intent(context, SkydiveForegroundService::class.java).setAction(ACTION_STOP_OVERLAY)
            context.startService(intent)
        }

        fun stopProjection(context: Context) {
            val intent = Intent(context, SkydiveForegroundService::class.java).setAction(ACTION_STOP_PROJECTION)
            context.startService(intent)
        }
    }
}
