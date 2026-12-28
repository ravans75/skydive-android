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
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SkydiveApplication
        when (intent?.action) {
            ACTION_START_OVERLAY -> {
                startForegroundCompat()
                app.engine.showOverlay()
            }
            ACTION_STOP_OVERLAY -> {
                app.engine.emergencyStop("Overlay stopped")
                app.engine.hideOverlay()
                stopSelf()
            }
            ACTION_EMERGENCY_STOP -> {
                app.engine.emergencyStop("Stopped from notification")
            }
            ACTION_TOGGLE_LISTEN -> {
                app.engine.onPrimaryMicPressed()
            }
            ACTION_PROJECTION_READY -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                if (data != null) {
                    val metrics = resources.displayMetrics
                    app.engine.captureManager.beginProjection(
                        resultCode = resultCode,
                        consentIntent = data,
                        widthPx = metrics.widthPixels.coerceAtLeast(1),
                        heightPx = metrics.heightPixels.coerceAtLeast(1),
                        dpi = metrics.densityDpi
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
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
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

    private fun buildNotification(): Notification {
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

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Skydive Voice Control Active")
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
    }
}
