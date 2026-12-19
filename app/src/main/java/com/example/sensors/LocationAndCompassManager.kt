package com.example.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.data.GpsFix

data class GpsStartResult(
    val started: Boolean,
    val activeProviders: List<String> = emptyList(),
    val needsPermission: Boolean = false,
    val needsLocationServices: Boolean = false,
    val messageAr: String? = null
)

class LocationAndCompassManager(private val context: Context) {

    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val activeListeners = mutableListOf<LocationListener>()
    private var sensorListener: SensorEventListener? = null

    var isGpsRunning: Boolean = false
        private set
    var isCompassRunning: Boolean = false
        private set

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasFineLocation(): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isLocationServicesEnabled(): Boolean {
        return try {
            LocationManagerCompat.isLocationEnabled(locationManager)
        } catch (_: Exception) {
            try {
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            } catch (_: Exception) {
                false
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun hasCompassSensor(): Boolean {
        return sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            (sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null &&
                sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null)
    }

    @SuppressLint("MissingPermission")
    fun startGps(
        highAccuracy: Boolean,
        onFix: (GpsFix) -> Unit,
        onLog: (String) -> Unit
    ): GpsStartResult {
        if (!hasLocationPermission()) {
            val msg = "إذن الموقع غير ممنوح — يرجى السماح بالوصول إلى الموقع"
            onLog(msg)
            return GpsStartResult(started = false, needsPermission = true, messageAr = msg)
        }
        if (!isLocationServicesEnabled()) {
            val msg = "خدمات الموقع (Location Services) معطلة في الجهاز — يرجى تفعيلها من الإعدادات"
            onLog(msg)
            return GpsStartResult(started = false, needsLocationServices = true, messageAr = msg)
        }

        stopGps()
        val minTimeMs = if (highAccuracy) 1000L else 3000L
        val minDistM = if (highAccuracy) 0f else 2f

        fun dispatch(loc: Location) {
            onFix(
                GpsFix(
                    lat = loc.latitude,
                    lon = loc.longitude,
                    acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 99f,
                    heading = if (loc.hasBearing()) loc.bearing else null,
                    speed = if (loc.hasSpeed()) loc.speed else null,
                    timeMs = if (loc.time > 1_000_000_000_000L) loc.time else System.currentTimeMillis(),
                    rxTimeMs = System.currentTimeMillis(),
                    provider = loc.provider ?: "android"
                )
            )
        }

        val candidateProviders = buildList {
            if (hasFineLocation()) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        val startedProviders = mutableListOf<String>()
        var bestLastLocation: Location? = null

        for (prov in candidateProviders) {
            val enabled = try {
                locationManager.isProviderEnabled(prov)
            } catch (_: Exception) {
                false
            }
            if (!enabled) continue

            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    dispatch(location)
                }

                @Deprecated("Deprecated in Android API 29")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) {
                    onLog("تم تفعيل المزوّد: $provider")
                }

                override fun onProviderDisabled(provider: String) {
                    onLog("تم إيقاف المزوّد: $provider")
                }
            }

            try {
                locationManager.requestLocationUpdates(
                    prov,
                    minTimeMs,
                    minDistM,
                    listener,
                    Looper.getMainLooper()
                )
                activeListeners.add(listener)
                startedProviders.add(prov)

                locationManager.getLastKnownLocation(prov)?.let { lk ->
                    val ageMs = System.currentTimeMillis() - lk.time
                    if (lk.time > 1_000_000_000_000L && ageMs in 0L..300_000L) {
                        val cur = bestLastLocation
                        if (cur == null ||
                            (lk.accuracy < cur.accuracy * 0.7f && ageMs < 60_000L) ||
                            (lk.time > cur.time && lk.accuracy <= cur.accuracy * 2f)
                        ) {
                            bestLastLocation = lk
                        }
                    }
                }
            } catch (se: SecurityException) {
                onLog("تعذّر $prov (صلاحية): ${se.message}")
            } catch (e: Exception) {
                onLog("تعذّر $prov: ${e.message}")
            }
        }

        bestLastLocation?.let { dispatch(it) }

        isGpsRunning = startedProviders.isNotEmpty()
        return if (isGpsRunning) {
            val msg = "GPS نشط عبر: ${startedProviders.joinToString(", ")}"
            onLog(msg)
            GpsStartResult(started = true, activeProviders = startedProviders, messageAr = msg)
        } else {
            val msg = "لا يوجد مزوّد موقع نشط (تحقق من تفعيل GPS في الجهاز)"
            onLog(msg)
            GpsStartResult(started = false, needsLocationServices = true, messageAr = msg)
        }
    }

    fun stopGps() {
        for (l in activeListeners) {
            try {
                locationManager.removeUpdates(l)
            } catch (_: Exception) {
            }
        }
        activeListeners.clear()
        isGpsRunning = false
    }

    fun startCompass(onHeadingDeg: (Float) -> Unit): Boolean {
        if (!hasCompassSensor()) return false
        stopCompass()

        val rotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasG = false
        var hasM = false
        val rotMatrix = FloatArray(9)
        val orient = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orient)
                        val deg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                        onHeadingDeg(deg)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasG = true
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                        hasM = true
                    }
                }
                if (rotSensor == null && hasG && hasM) {
                    if (SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomagnetic)) {
                        SensorManager.getOrientation(rotMatrix, orient)
                        val deg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                        onHeadingDeg(deg)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotSensor != null) {
            sensorManager.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
        } else if (accSensor != null && magSensor != null) {
            sensorManager.registerListener(listener, accSensor, SensorManager.SENSOR_DELAY_UI)
            sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
        }
        sensorListener = listener
        isCompassRunning = true
        return true
    }

    fun stopCompass() {
        sensorListener?.let { sensorManager.unregisterListener(it) }
        sensorListener = null
        isCompassRunning = false
    }

    fun vibrateHazard() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 100, 300), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 300, 100, 300), -1)
            }
        } catch (_: Exception) {
        }
    }

    fun postHazardNotification(title: String, body: String) {
        if (!hasNotificationPermission()) return
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "ptw_hazard_alerts"
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(
                    channelId,
                    "تنبيهات المناطق الخطرة / Hazard Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(ch)
            }
            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(1026, notif)
        } catch (_: Exception) {
        }
    }

    fun startBackgroundTracking(pointsCount: Int = 0) {
        if (!hasLocationPermission()) return
        LocationTrackingService.start(context, pointsCount)
    }

    fun stopBackgroundTracking() {
        LocationTrackingService.stop(context)
    }
}
