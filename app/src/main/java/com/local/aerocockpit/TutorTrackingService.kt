package com.local.aerocockpit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import java.util.Locale

class TutorTrackingService : Service(), LocationListener {
    private lateinit var locationManager: LocationManager
    private val prefs by lazy { getSharedPreferences("aero_local", Context.MODE_PRIVATE) }
    private var lastLocation: Location? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createChannel()
        lastLocation = loadLastLocation()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.getStringExtra(EXTRA_COMMAND)) {
            COMMAND_STOP -> {
                prefs.edit().putBoolean(KEY_RUNNING, false)
                    .putLong(KEY_END_ELAPSED, android.os.SystemClock.elapsedRealtime()).apply()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            COMMAND_RESTART -> {
                val now = android.os.SystemClock.elapsedRealtime()
                prefs.edit().putFloat(KEY_DISTANCE_M, 0f).putLong(KEY_START_ELAPSED, now)
                    .putLong(KEY_END_ELAPSED, 0L).putBoolean(KEY_RUNNING, true).apply()
                // Keep the current GPS fix as the starting anchor; do not add distance
                // accumulated before the counter restart.
                lastLocation = loadLastLocation()
            }
            else -> if (prefs.getLong(KEY_START_ELAPSED, 0L) == 0L) {
                prefs.edit().putLong(KEY_START_ELAPSED, android.os.SystemClock.elapsedRealtime())
                    .putBoolean(KEY_RUNNING, true).apply()
            }
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()
            )
            // A cached fix can restore the anchor after a service/process restart.
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) }
        } catch (_: SecurityException) {
            prefs.edit().putBoolean(KEY_RUNNING, false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } catch (_: Exception) {
            prefs.edit().putBoolean(KEY_RUNNING, false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        if (!location.hasAccuracy() || location.accuracy > MAX_ACCURACY_METERS) return

        val previous = lastLocation
        if (previous != null) {
            // Ignore cached/duplicate/out-of-order GPS fixes.
            if (location.time <= previous.time) return

            val deltaSeconds = (location.time - previous.time) / 1000.0
            val deltaMeters = previous.distanceTo(location).toDouble()

            // Bridge a temporary GPS outage (for example, a tunnel) from the last
            // reliable fix to the first fresh fix, but only for a bounded gap and
            // only when the implied speed is physically plausible.
            if (deltaSeconds in MIN_SEGMENT_SECONDS..MAX_GPS_GAP_SECONDS &&
                deltaMeters >= 0.0 &&
                deltaMeters / deltaSeconds <= MAX_PLAUSIBLE_SPEED_MPS
            ) {
                val total = prefs.getFloat(KEY_DISTANCE_M, 0f).toDouble() + deltaMeters
                prefs.edit().putFloat(KEY_DISTANCE_M, total.toFloat()).apply()
            }
        }

        // Always move the anchor forward to the newest valid fix. If the outage
        // was too long or implausible, this fix starts a fresh segment without
        // injecting a fictitious straight-line distance.
        lastLocation = Location(location)
        saveLastLocation(location)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    private fun saveLastLocation(location: Location) {
        prefs.edit()
            .putLong(KEY_LAST_LAT_BITS, java.lang.Double.doubleToRawLongBits(location.latitude))
            .putLong(KEY_LAST_LON_BITS, java.lang.Double.doubleToRawLongBits(location.longitude))
            .putLong(KEY_LAST_LOCATION_TIME, location.time)
            .putFloat(KEY_LAST_LOCATION_ACCURACY, location.accuracy)
            .apply()
    }

    private fun loadLastLocation(): Location? {
        val time = prefs.getLong(KEY_LAST_LOCATION_TIME, 0L)
        if (time <= 0L) return null
        return Location(LocationManager.GPS_PROVIDER).apply {
            latitude = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LAT_BITS, 0L))
            longitude = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_LON_BITS, 0L))
            this.time = time
            accuracy = prefs.getFloat(KEY_LAST_LOCATION_ACCURACY, MAX_ACCURACY_METERS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) { }
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Tutor GPS", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notifica persistente della registrazione GPS Tutor"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun serviceAction(command: String, requestCode: Int): PendingIntent {
        val action = Intent(this, TutorTrackingService::class.java).putExtra(EXTRA_COMMAND, command)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getService(this, requestCode, action, flags)
    }

    private fun buildNotification(): Notification {
        val now = android.os.SystemClock.elapsedRealtime()
        val start = prefs.getLong(KEY_START_ELAPSED, now)
        val elapsed = (now - start).coerceAtLeast(0L)
        val distanceM = prefs.getFloat(KEY_DISTANCE_M, 0f).toDouble()
        val distanceKm = distanceM / 1000.0
        val elapsedSeconds = elapsed / 1000.0
        val averageKmh = if (elapsedSeconds > 0.0) distanceM / elapsedSeconds * 3.6 else 0.0
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val selectedUnit = prefs.getString("tutor_speed_unit", "km/h") ?: "km/h"
        val displayedSpeed = when (selectedUnit) {
            "mph" -> averageKmh * 0.621371
            "kt" -> averageKmh * 0.539957
            else -> averageKmh
        }
        val openTutorIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TUTOR, true)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val contentPendingIntent = PendingIntent.getActivity(this, 5101, openTutorIntent, contentFlags)
        return builder.setContentTitle("AeroPhone Cockpit · Tutor attivo")
            .setContentText(
                String.format(
                    Locale.getDefault(),
                    "Media %.1f %s · Tempo %02d:%02d · Distanza %.2f km",
                    displayedSpeed, selectedUnit, elapsed / 60000, (elapsed / 1000) % 60, distanceKm
                )
            )
            .setContentIntent(contentPendingIntent)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis() - elapsed).setUsesChronometer(true)
            .addAction(
                Notification.Action.Builder(
                    null, "RIAVVIA CONTATORE", serviceAction(COMMAND_RESTART, 5102)
                ).build()
            )
            .addAction(Notification.Action.Builder(null, "STOP", serviceAction(COMMAND_STOP, 5103)).build())
            .build()
    }

    companion object {
        const val EXTRA_COMMAND = "tutor_command"
        const val EXTRA_OPEN_TUTOR = "open_tutor_from_notification"
        const val COMMAND_START = "START"
        const val COMMAND_STOP = "STOP"
        const val COMMAND_RESTART = "RESTART"
        const val NOTIFICATION_ID = 5101
        const val CHANNEL_ID = "tutor_tracking"
        const val KEY_RUNNING = "tutor_running"
        const val KEY_DISTANCE_M = "tutor_distance_m"
        const val KEY_START_ELAPSED = "tutor_start_elapsed"
        const val KEY_END_ELAPSED = "tutor_end_elapsed"

        private const val KEY_LAST_LAT_BITS = "tutor_last_lat_bits"
        private const val KEY_LAST_LON_BITS = "tutor_last_lon_bits"
        private const val KEY_LAST_LOCATION_TIME = "tutor_last_location_time"
        private const val KEY_LAST_LOCATION_ACCURACY = "tutor_last_location_accuracy"
        private const val MAX_ACCURACY_METERS = 50f
        private const val MIN_SEGMENT_SECONDS = 0.2
        private const val MAX_GPS_GAP_SECONDS = 300.0
        private const val MAX_PLAUSIBLE_SPEED_MPS = 100.0
    }
}
