package com.afreon.vlocator.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.afreon.vlocator.protocol.Fix
import com.afreon.vlocator.protocol.FixSource
import com.afreon.vlocator.protocol.FixStatus
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One-shot location fix, never continuous tracking. The spike showed that providers can return
 * an old fix even when asked for a fresh one, so every result is judged by its own timestamp:
 * fused first, raw GPS if fused is stale, then the last known location clearly marked as cached.
 */
class LocationSource(private val context: Context) {

    data class Result(val status: FixStatus, val fix: Fix?)

    suspend fun acquire(): Result {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return Result(FixStatus.NO_PERMISSION, null)
        val lm = context.getSystemService(LocationManager::class.java)
        if (!LocationManagerCompat.isLocationEnabled(lm)) return Result(FixStatus.LOCATION_OFF, null)

        val deadline = System.currentTimeMillis() + BUDGET_MS
        fun remaining() = (deadline - System.currentTimeMillis()).coerceAtLeast(0)

        var best: Pair<Location, FixSource>? = withTimeoutOrNull(remaining()) { fused() }?.let { it to FixSource.FUSED }
        if (!isFresh(best?.first) && remaining() > 0 && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            val gps = withTimeoutOrNull(remaining()) { gps(lm) }
            if (gps != null && (best == null || gps.time > best.first.time)) best = gps to FixSource.GPS
        }
        best?.let { (loc, source) ->
            return Result(if (isFresh(loc)) FixStatus.FRESH else FixStatus.STALE, loc.toFix(source))
        }
        val last = lastKnown(lm) ?: return Result(FixStatus.NO_FIX, null)
        return Result(FixStatus.CACHED, last.toFix(FixSource.LAST_KNOWN))
    }

    private fun isFresh(l: Location?) =
        l != null && System.currentTimeMillis() - l.time <= FixStatus.FRESH_MAX_AGE_SEC * 1000L

    private fun Location.toFix(source: FixSource) = Fix.of(latitude, longitude, accuracy, time, source)

    @SuppressLint("MissingPermission")
    private suspend fun fused(): Location? = suspendCancellableCoroutine { cont ->
        val cts = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(0)
            .setDurationMillis(BUDGET_MS)
            .build()
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(request, cts.token)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resume(null) }
        cont.invokeOnCancellation { cts.cancel() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun gps(lm: LocationManager): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        if (Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(LocationManager.GPS_PROVIDER, signal, ContextCompat.getMainExecutor(context)) {
                cont.resume(it)
            }
        } else {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, { cont.resume(it) }, Looper.getMainLooper())
        }
        cont.invokeOnCancellation { signal.cancel() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun lastKnown(lm: LocationManager): Location? {
        val fused = suspendCancellableCoroutine { cont ->
            LocationServices.getFusedLocationProviderClient(context).lastLocation
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
        return fused ?: listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    companion object {
        const val BUDGET_MS = 40_000L
    }
}
