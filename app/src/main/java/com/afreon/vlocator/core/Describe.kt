package com.afreon.vlocator.core

import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.protocol.Fix
import com.afreon.vlocator.protocol.FixStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** User-facing wording, kept in one place so freshness is described consistently. */
object Describe {

    fun age(fromMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val s = ((nowMs - fromMs) / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> "${s}s ago"
            s < 3600 -> "${s / 60} min ago"
            s < 86_400 -> "${s / 3600} h ${(s % 3600) / 60} min ago"
            else -> "${s / 86_400} days ago"
        }
    }

    // "8 Dec, 14:03:21" or "Dec 8, 2:03:21 PM", following the locale. Seconds matter for fix times.
    // (DateUtils.formatDateTime needs a Context on newer Android and crashes without one.)
    private val timeFormat by lazy {
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMdjmmss"), Locale.getDefault())
    }

    fun time(ms: Long): String = synchronized(timeFormat) { timeFormat.format(Date(ms)) }

    fun statusLabel(status: FixStatus?): String = when (status) {
        FixStatus.FRESH -> "Current location"
        FixStatus.STALE -> "Older fix (phone couldn't get a fresh one)"
        FixStatus.CACHED -> "Last known location (cached)"
        FixStatus.NO_FIX -> "No location available"
        FixStatus.NO_PERMISSION -> "Location permission is off on their phone"
        FixStatus.LOCATION_OFF -> "Location is turned off on their phone"
        FixStatus.SHARING_OFF -> "They aren't sharing their location with you"
        FixStatus.RATE_LIMITED -> "Too many requests; try again later"
        null -> "Unknown"
    }

    fun sharedSummary(status: FixStatus, fix: Fix?): String = when {
        fix == null -> "Replied without a location: ${statusLabel(status).lowercase()}"
        status == FixStatus.FRESH -> "Shared current location (±${fix.accuracyM} m)"
        else -> "Shared location from ${age(fix.timeSec * 1000)} (${statusLabel(status).lowercase()})"
    }

    fun receivedSummary(status: FixStatus, fix: Fix?, now: Long): String = when {
        fix == null -> statusLabel(status)
        status == FixStatus.FRESH -> "Current location, ±${fix.accuracyM} m"
        else -> "${statusLabel(status)}, from ${age(fix.timeSec * 1000, now)}"
    }
}

val Transport.label get() = when (this) {
    Transport.DATA -> "data SMS"
    Transport.TEXT -> "text SMS"
}
