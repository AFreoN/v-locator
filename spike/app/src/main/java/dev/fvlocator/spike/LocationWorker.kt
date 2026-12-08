package dev.fvlocator.spike

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Gets one location fix and replies by SMS. This is the behaviour the spike measures:
 * how long the job waits to start, and whether a fresh fix arrives while the phone is locked / idle.
 */
class LocationWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    private data class Outcome(val status: String, val location: Location?, val source: String)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val startedAt = System.currentTimeMillis()
        val sender = inputData.getString(K_SENDER)
        val id = inputData.getString(K_ID) ?: return Result.failure()
        val mode = Protocol.Mode.valueOf(inputData.getString(K_MODE) ?: Protocol.Mode.FUSED.name)
        val transport = Protocol.Transport.valueOf(inputData.getString(K_TRANSPORT) ?: Protocol.Transport.TEXT.name)
        val queueMs = startedAt - inputData.getLong(K_RECEIVED_AT, startedAt)
        val diag = "${Diagnostics.compact(ctx)} q$queueMs"

        EventLog.add("JOB $id started ${queueMs}ms after SMS, mode $mode, attempt $runAttemptCount [$diag]")

        // Experiment: background apps only get throttled/cached locations. A location foreground
        // service gets live GPS. Android 12+ only allows starting one from the background in some
        // cases (e.g. battery optimisation turned off), so record whether it worked.
        val fgs = try {
            setForeground(getForegroundInfo())
            "fgs1"
        } catch (e: Exception) {
            EventLog.add("JOB $id could not start foreground service: ${e.javaClass.simpleName}: ${e.message}")
            "fgs0"
        }

        val outcome = acquire(ctx, mode)
        val tookMs = System.currentTimeMillis() - startedAt
        val loc = outcome.location
        val reply = buildString {
            append("FVLR $id ${outcome.status} ")
            if (loc != null) {
                append(String.format(Locale.US, "%.6f %.6f %d %d ", loc.latitude, loc.longitude,
                    loc.accuracy.toInt(), loc.time / 1000))
            } else {
                append("- - - - ")
            }
            append("${outcome.source} $tookMs $diag $fgs")
        }
        val fixAge = loc?.let { "fix age ${(System.currentTimeMillis() - it.time) / 1000}s" } ?: "no location"
        EventLog.add("JOB $id ${outcome.status} via ${outcome.source} in ${tookMs}ms, $fixAge")

        if (sender == null) {
            EventLog.add("JOB $id was a local test: no SMS sent")
        } else {
            SmsSender.send(ctx, sender, reply, transport, "reply $id")
            Notifier.post(ctx, "Location shared with $sender",
                "${outcome.status} (${outcome.source}), $fixAge. Request $id.")
        }
        return Result.success()
    }

    @SuppressLint("MissingPermission")
    private suspend fun acquire(ctx: Context, mode: Protocol.Mode): Outcome {
        if (!Diagnostics.hasFine(ctx)) return Outcome("NOPERM", null, "none")
        if (!Diagnostics.locationEnabled(ctx)) return Outcome("LOCOFF", null, "none")

        val deadline = System.currentTimeMillis() + FIX_TIMEOUT_MS
        fun remaining() = (deadline - System.currentTimeMillis()).coerceAtLeast(0)
        fun isFresh(l: Location?) = l != null && System.currentTimeMillis() - l.time <= MAX_FRESH_AGE_MS

        // Providers can hand back an old fix even when asked for a fresh one, so every result is
        // judged by its own timestamp. A stale fused result falls through to raw GPS.
        var best: Pair<Location, String>? = null
        if (mode == Protocol.Mode.FUSED) {
            val fused = withTimeoutOrNull(remaining() + 5_000) { fusedCurrent(ctx) }
            if (fused != null) best = fused to "fused"
            if (!isFresh(fused) && remaining() > 0) {
                EventLog.add("Fused gave ${fused?.let { "a ${(System.currentTimeMillis() - it.time) / 1000}s-old fix" } ?: "nothing"}; trying raw GPS for ${remaining() / 1000}s")
            }
        }
        if (!isFresh(best?.first) && remaining() > 0) {
            val gps = withTimeoutOrNull(remaining()) { gpsCurrent(ctx) }
            if (gps != null && (best == null || gps.time > best.first.time)) {
                best = gps to (if (mode == Protocol.Mode.FUSED) "fused>gps" else "gps")
            }
        }
        best?.let { (loc, src) -> return Outcome(if (isFresh(loc)) "OK" else "STALE", loc, src) }

        val cached = lastKnown(ctx)
        return if (cached != null) Outcome("CACHED", cached, "last") else Outcome("NOFIX", null, "none")
    }

    @SuppressLint("MissingPermission")
    private suspend fun fusedCurrent(ctx: Context): Location? = suspendCancellableCoroutine { cont ->
        val cts = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(0) // force a fresh fix, never a cached one
            .setDurationMillis(FIX_TIMEOUT_MS)
            .build()
        LocationServices.getFusedLocationProviderClient(ctx)
            .getCurrentLocation(request, cts.token)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener {
                EventLog.add("Fused location failed: ${it.javaClass.simpleName}: ${it.message}")
                cont.resume(null)
            }
        cont.invokeOnCancellation { cts.cancel() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun gpsCurrent(ctx: Context): Location? = suspendCancellableCoroutine { cont ->
        val lm = ctx.getSystemService(LocationManager::class.java)
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            EventLog.add("GPS provider is disabled")
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val signal = CancellationSignal()
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            lm.getCurrentLocation(LocationManager.GPS_PROVIDER, signal, ContextCompat.getMainExecutor(ctx)) {
                cont.resume(it)
            }
        } else {
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, { cont.resume(it) }, android.os.Looper.getMainLooper())
        }
        cont.invokeOnCancellation { signal.cancel() }
    }

    @SuppressLint("MissingPermission")
    private suspend fun lastKnown(ctx: Context): Location? {
        val fused = suspendCancellableCoroutine { cont ->
            LocationServices.getFusedLocationProviderClient(ctx).lastLocation
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
        }
        return fused ?: ctx.getSystemService(LocationManager::class.java)
            .getLastKnownLocation(LocationManager.GPS_PROVIDER)
    }

    /** Used by setForeground() above, and by WorkManager itself on Android 10/11 for expedited work. */
    override suspend fun getForegroundInfo() = ForegroundInfo(
        Notifier.FOREGROUND_ID,
        Notifier.foreground(applicationContext, "Getting a location fix"),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
    )

    companion object {
        const val FIX_TIMEOUT_MS = 45_000L
        const val MAX_FRESH_AGE_MS = 30_000L
        private const val K_SENDER = "sender"
        private const val K_ID = "id"
        private const val K_MODE = "mode"
        private const val K_TRANSPORT = "transport"
        private const val K_RECEIVED_AT = "received_at"

        /** [sender] null means a local test: get a fix but send no SMS. */
        fun input(
            sender: String?, id: String, mode: Protocol.Mode, transport: Protocol.Transport, receivedAt: Long,
        ): Data = workDataOf(
            K_SENDER to sender, K_ID to id, K_MODE to mode.name,
            K_TRANSPORT to transport.name, K_RECEIVED_AT to receivedAt,
        )
    }
}
