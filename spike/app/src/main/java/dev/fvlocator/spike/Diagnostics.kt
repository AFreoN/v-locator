package dev.fvlocator.spike

import android.Manifest
import android.app.KeyguardManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Device and permission state, recorded with every request so results can be explained later. */
object Diagnostics {

    fun has(ctx: Context, permission: String) =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

    fun hasSms(ctx: Context) =
        has(ctx, Manifest.permission.SEND_SMS) && has(ctx, Manifest.permission.RECEIVE_SMS)

    fun hasFine(ctx: Context) = has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasBackground(ctx: Context) = has(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun hasNotifications(ctx: Context) =
        Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS)

    fun ignoresBatteryOptimizations(ctx: Context) =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun locationEnabled(ctx: Context) =
        LocationManagerCompat.isLocationEnabled(ctx.getSystemService(LocationManager::class.java))

    /** App standby bucket: 5 exempt, 10 active, 20 working set, 30 frequent, 40 rare, 45 restricted. */
    fun standbyBucket(ctx: Context) =
        ctx.getSystemService(UsageStatsManager::class.java).appStandbyBucket

    /**
     * Compact flags for the SMS reply (keeps it under 160 chars):
     * z = Doze active, s = screen on, l = keyguard locked, b = battery optimisation ignored,
     * g = background location granted, k = standby bucket.
     */
    fun compact(ctx: Context): String {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        fun Boolean.n() = if (this) 1 else 0
        return "z${pm.isDeviceIdleMode.n()} s${pm.isInteractive.n()} l${km.isKeyguardLocked.n()} " +
            "b${ignoresBatteryOptimizations(ctx).n()} g${hasBackground(ctx).n()} k${standbyBucket(ctx)}"
    }
}
