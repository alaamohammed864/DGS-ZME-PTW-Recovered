package com.example.sensors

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
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.core.diagnostics.CrashAndDiagLogger

/**
 * Play-policy compliant Foreground Service (`foregroundServiceType="location"`)
 * keeping GPS track recording alive while the screen is off or app is backgrounded.
 * Only started when the user explicitly enables track recording with location permission.
 */
class LocationTrackingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            CrashAndDiagLogger.info("FGS", "Stop action received from notification")
            stopSelf()
            return START_NOT_STICKY
        }

        val pointsCount = intent?.getIntExtra(EXTRA_POINTS_COUNT, 0) ?: 0
        val notification = buildNotification(pointsCount)
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            CrashAndDiagLogger.info("FGS", "LocationTrackingService running (points=$pointsCount)")
        } catch (e: Exception) {
            CrashAndDiagLogger.error("FGS", "Failed to promote foreground service", e)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        CrashAndDiagLogger.info("FGS", "LocationTrackingService stopped")
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "تتبع المسار الميداني (GPS)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار مستمر أثناء تسجيل المسار في الخلفية أو والشاشة مغلقة."
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(pointsCount: Int): android.app.Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LocationTrackingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("DGS ZME PTW — تسجيل المسار نشط")
            .setContentText(
                if (pointsCount > 0) "تم تسجيل $pointsCount نقطة · يستمر عند قفل الشاشة"
                else "جاري تسجيل مسار GPS في الخلفية"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "ptw_location_tracking"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.example.action.STOP_TRACKING_FGS"
        const val EXTRA_POINTS_COUNT = "points_count"

        fun start(context: Context, pointsCount: Int = 0) {
            runCatching {
                val intent = Intent(context, LocationTrackingService::class.java).apply {
                    putExtra(EXTRA_POINTS_COUNT, pointsCount)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure {
                CrashAndDiagLogger.warn("FGS", "Could not start tracking service: ${it.message}")
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, LocationTrackingService::class.java))
            }
        }
    }
}
