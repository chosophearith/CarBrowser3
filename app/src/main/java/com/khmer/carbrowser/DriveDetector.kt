package com.khmer.carbrowser

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * Tells whether the car is moving, using the phone's GPS speed.
 * Moving  = faster than ~7 km/h.
 * Stopped = slower than that for 5 seconds.
 */
class DriveDetector(
    private val context: Context,
    private val onChange: (moving: Boolean) -> Unit
) : LocationListener {

    private val locationManager = context.getSystemService(LocationManager::class.java)
    private var lastFastAt = 0L
    var moving = false
        private set

    fun start() {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()
            )
        } catch (e: Exception) {
            Log.w(TAG, "GPS not available", e)
        }
    }

    fun stop() {
        try {
            locationManager.removeUpdates(this)
        } catch (_: Exception) {
        }
    }

    override fun onLocationChanged(location: Location) {
        val speed = if (location.hasSpeed()) location.speed else 0f
        val now = SystemClock.elapsedRealtime()
        if (speed > MOVING_SPEED) {
            lastFastAt = now
            update(true)
        } else if (now - lastFastAt > STOP_DELAY_MS) {
            update(false)
        }
    }

    private fun update(value: Boolean) {
        if (value == moving) return
        moving = value
        onChange(value)
    }

    // Needed on Android 10/11, where these methods have no default.
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    companion object {
        private const val TAG = "DriveDetector"
        private const val MOVING_SPEED = 2.0f   // m/s (~7 km/h)
        private const val STOP_DELAY_MS = 5000L
    }
}
