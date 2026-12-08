package com.afreon.vlocator.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/**
 * Everything that can stop this phone from answering automatically, with the place to fix it.
 * Shown during setup and in Settings, per the spec's "clear setup and permission status".
 */
object SetupChecks {

    enum class Fix { REQUEST_BASE_PERMISSIONS, REQUEST_BACKGROUND_LOCATION, OPEN_INTENT }

    data class Check(
        val title: String,
        val explanation: String,
        /** null = can't be detected automatically; the user has to check it. */
        val ok: Boolean?,
        val fix: Fix,
        val intent: Intent? = null,
    )

    fun has(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val basePermissions: Array<String>
        get() = buildList {
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    /** True when nothing detectable blocks automatic replies. */
    fun allDetectableOk(context: Context) = checks(context).all { it.ok != false }

    @SuppressLint("BatteryLife")
    fun checks(context: Context): List<Check> {
        val pkg = Uri.parse("package:${context.packageName}")
        val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        val pm = context.getSystemService(PowerManager::class.java)
        val lm = context.getSystemService(LocationManager::class.java)

        return buildList {
            add(Check("SMS", "Send and receive location messages. If greyed out: App info → ⋮ → Allow restricted settings.",
                has(context, Manifest.permission.SEND_SMS) && has(context, Manifest.permission.RECEIVE_SMS),
                Fix.REQUEST_BASE_PERMISSIONS))
            add(Check("Precise location", "Needed to send an accurate position.",
                has(context, Manifest.permission.ACCESS_FINE_LOCATION), Fix.REQUEST_BASE_PERMISSIONS))
            add(Check("Location: Allow all the time", "Lets the app answer while you aren't using it.",
                has(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION), Fix.REQUEST_BACKGROUND_LOCATION))
            add(Check("Notifications", "You're notified every time your location is shared.",
                NotificationManagerCompat.from(context).areNotificationsEnabled(), Fix.REQUEST_BASE_PERMISSIONS))
            add(Check("Battery: unrestricted", "Stops Android from delaying replies to save battery.",
                pm.isIgnoringBatteryOptimizations(context.packageName), Fix.OPEN_INTENT,
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)))
            add(Check("Location services on", "Location must be turned on in quick settings.",
                LocationManagerCompat.isLocationEnabled(lm), Fix.OPEN_INTENT,
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
            manufacturerCheck(context, appSettings)?.let(::add)
        }
    }

    /** Phone makers whose own battery managers stop apps; can't be detected, so ask the user. */
    private fun manufacturerCheck(context: Context, appSettings: Intent): Check? {
        val maker = Build.MANUFACTURER.lowercase()
        return when {
            maker in setOf("xiaomi", "redmi", "poco") -> Check(
                "Xiaomi: Autostart",
                "Required on Xiaomi phones. Without it, closing the app stops all replies. Turn on Autostart for V Locator.",
                null, Fix.OPEN_INTENT,
                Intent().setComponent(ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"))
                    .takeIf { it.resolveActivity(context.packageManager) != null } ?: appSettings,
            )
            maker in setOf("oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor") -> Check(
                "${Build.MANUFACTURER}: background activity",
                "This phone maker may stop apps in the background. In App info → Battery, allow background activity / auto-launch.",
                null, Fix.OPEN_INTENT, appSettings,
            )
            else -> null
        }
    }
}
