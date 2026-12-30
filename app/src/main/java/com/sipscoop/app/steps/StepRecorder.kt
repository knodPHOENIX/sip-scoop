package com.sipscoop.app.steps

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import com.sipscoop.app.data.AppState
import com.sipscoop.app.data.StepSpan
import com.sipscoop.app.data.dayStart
import com.sipscoop.app.data.recordedBetween
import com.sipscoop.app.data.stepsCounted
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Asks the phone (Google Play services) to keep its own record of steps with their times,
 * even while this app is closed or the phone restarts. Nothing leaves the phone and no Google
 * account is needed. Phones without Play services simply go on with the step counter alone.
 */
object StepRecorder {
    /** What the phone recorded: [hourly] pieces for past days, [fine] five-minute pieces for the last two. */
    class Recorded(val hourly: List<StepSpan>, val fine: List<StepSpan>, val since: Long) {
        /** One gap-free list: hours for older days, five-minute pieces from yesterday on. */
        fun all(fineFrom: Long): List<StepSpan> = hourly.filter { it.end <= fineFrom } + fine.filter { it.start >= fineFrom }
    }

    private const val PREFS = "step_recorder"
    private const val SINCE = "since"
    private const val TIMEOUT_MS = 4000L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun usable(context: Context): Boolean = runCatching {
        StepSensor.hasPermission(context) && GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(
            context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE
        ) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    /** Starts recording, once. [renew] starts it again if it seems to have stopped. */
    @SuppressLint("MissingPermission")
    fun start(context: Context, renew: Boolean = false) {
        val app = context.applicationContext
        if (!renew && prefs(app).getLong(SINCE, 0) > 0) return
        if (!usable(app)) return
        runCatching {
            FitnessLocal.getLocalRecordingClient(app)
                .subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA)
                .addOnSuccessListener { prefs(app).edit().putLong(SINCE, System.currentTimeMillis()).apply() }
        }
    }

    fun clear(context: Context) = prefs(context).edit().clear().apply()

    /** Reads the record; [onDone] gets null when there is none. Always answers, on the main thread. */
    fun read(context: Context, state: AppState, onDone: (Recorded?) -> Unit) {
        val app = context.applicationContext
        val since = prefs(app).getLong(SINCE, 0)
        if (since <= 0 || !usable(app)) {
            start(app)
            onDone(null)
            return
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val fineFrom = dayStart(today.minusDays(1), zone)
        val handler = Handler(Looper.getMainLooper())
        var finished = false
        val finish = { r: Recorded? ->
            if (!finished) {
                finished = true
                handler.removeCallbacksAndMessages(null)
                onDone(r)
            }
        }
        handler.postDelayed({ finish(null) }, TIMEOUT_MS)
        load(app, dayStart(today.minusDays(9), zone), now, 1, TimeUnit.HOURS) { hourly ->
            if (hourly == null) finish(null)
            else load(app, fineFrom, now, 5, TimeUnit.MINUTES) { fine ->
                if (fine == null) finish(null)
                else {
                    // Steps were counted for hours but nothing was recorded: recording has stopped.
                    val midnight = dayStart(today, zone)
                    val quiet = now - maxOf(since, midnight) > 3 * 3_600_000L
                    if (quiet && state.stepsCounted > 500 && recordedBetween(fine, midnight, now + 1) == 0) start(app, renew = true)
                    finish(Recorded(hourly, fine, since))
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun load(app: Context, from: Long, to: Long, size: Int, unit: TimeUnit, onDone: (List<StepSpan>?) -> Unit) {
        runCatching {
            val request = LocalDataReadRequest.Builder()
                .aggregate(LocalDataType.TYPE_STEP_COUNT_DELTA)
                .bucketByTime(size, unit)
                .setTimeRange(from / 1000, to / 1000, TimeUnit.SECONDS)
                .build()
            FitnessLocal.getLocalRecordingClient(app).readData(request)
                .addOnSuccessListener { response ->
                    val spans = runCatching {
                        response.buckets.mapNotNull { bucket ->
                            val steps = bucket.dataSets.sumOf { set ->
                                set.dataPoints.sumOf { p -> p.getValue(LocalField.FIELD_STEPS).toString().toIntOrNull() ?: 0 }
                            }
                            if (steps <= 0) null
                            else StepSpan(bucket.getStartTime(TimeUnit.MILLISECONDS), bucket.getEndTime(TimeUnit.MILLISECONDS), steps)
                        }
                    }.getOrNull()
                    onDone(spans)
                }
                .addOnFailureListener { onDone(null) }
        }.onFailure { onDone(null) }
    }
}
