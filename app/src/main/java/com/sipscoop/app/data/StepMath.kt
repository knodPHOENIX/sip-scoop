package com.sipscoop.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * The step counting rules. Nothing here touches Android, so it can be tested on its own.
 *
 * Two sources work together:
 *  - the phone's step counter: exact and instant, but it only says "this many since the phone
 *    started". A restart or a missed midnight leaves a hole in what the app knows.
 *  - the phone's own step record (see StepRecorder): it knows when steps happened, also while
 *    the app was not running, but arrives a few minutes late.
 * The counter leads; the record fills the holes.
 */

/** At most this many steps a minute are believed (fast running is about 200). */
const val STEPS_PER_MIN_MAX = 250

/** The record is trusted as complete once no step has been taken for this long. */
const val RECORD_SETTLE_MS = 45 * 60_000L

val HEIGHT_RANGE = 100..230
val WEIGHT_RANGE = 25..250

/** Steps the phone recorded between two moments (milliseconds). */
data class StepSpan(val start: Long, val end: Long, val steps: Int)

private fun dateOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
fun dayStart(day: LocalDate, zone: ZoneId): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

/** Today's steps by the counter alone (without the live extras shown while walking). */
val AppState.stepsCounted: Int
    get() = if (stepBase < 0 || stepLast < 0) steps
    else (stepPrior + (stepLast - stepBase)).toInt().coerceIn(0, STEP_DAY_MAX)

/**
 * Takes a fresh reading from the phone's step counter (steps since the phone last started)
 * and works out today's steps from it. Handles a new day, a phone restart, long gaps between
 * readings and impossible jumps.
 *
 * [boot] is the phone's start-up number and [bootAt] when it started. They reveal a restart
 * even when the counter has already passed its old value (0 = not known).
 */
fun AppState.withStepReading(
    total: Long,
    now: Long = System.currentTimeMillis(),
    boot: Int = 0,
    bootAt: Long = 0,
    zone: ZoneId = ZoneId.systemDefault()
): AppState {
    if (total < 0) return this
    val today = dateOf(now, zone)
    val midnight = dayStart(today, zone)
    val known = stepLast >= 0 && stepLastAt in 1..now
    fun believable(since: Long) = STEPS_PER_MIN_MAX * ((now - since) / 60_000) + 300

    val newStart = boot > 0 && stepBoot > 0 && boot != stepBoot
    val restarted = stepLast >= 0 && (
        total < stepLast ||
            // A few phones carry the counter over a restart; then the total is far too big to be new.
            (newStart && bootAt in 1..now && total <= believable(bootAt))
        )

    // The new steps, and since when they were taken.
    val since = if (restarted && bootAt in 1..now) maxOf(stepLastAt, bootAt) else stepLastAt
    val fresh = when {
        !known -> 0L
        restarted -> total
        else -> total - stepLast
    }
    val taken = minOf(fresh, believable(since))
    // Only the part that falls on today counts for today; the counter can't say when they were taken.
    val overMidnight = known && since < midnight
    val share = if (!overMidnight) taken else {
        val elapsed = (now - since).coerceAtLeast(1)
        taken * (now - midnight).coerceIn(0, elapsed) / elapsed
    }

    var base = stepBase
    var prior = stepPrior
    when {
        restarted -> {
            prior = steps
            base = total - share
        }
        base < 0 -> {
            prior = 0
            base = total - share
        }
        // Steps that don't count for today (an impossible jump, or yesterday's part) move the start up.
        else -> base += fresh - share
    }
    val count = (prior + (total - base)).toInt().coerceIn(0, STEP_DAY_MAX)

    // The rest of a gap over midnight belongs to yesterday.
    var past = history
    var pastGuess = stepGuessPast
    val late = (taken - share).toInt()
    if (overMidnight && late > 0) {
        val day = dateOf(since, zone)
        val rec = history[day.toString()]
        if (rec != null && day.plusDays(1) == today) {
            past = history + (day.toString() to rec.withSteps(rec.steps + late))
            pastGuess += late
        }
    }

    val unsure = stepUnsure || restarted || !known || taken < fresh || (overMidnight && taken > 0)
    val bootNow = if (boot > 0) boot else stepBoot
    if (count == steps && base == stepBase && prior == stepPrior && total == stepLast && bootNow == stepBoot && unsure == stepUnsure) {
        // Nothing new: only note the time now and then, so gaps are measured correctly.
        return if (now - stepLastAt > 60_000) copy(stepLastAt = now) else this
    }
    return copy(
        steps = count, stepBase = base, stepPrior = prior, stepLast = total, stepLastAt = now,
        stepMovedAt = if (fresh > 0 || stepMovedAt == 0L) now else stepMovedAt,
        stepBoot = bootNow, stepUnsure = unsure,
        stepGuess = stepGuess + if (overMidnight) share.toInt() else 0,
        stepGuessPast = pastGuess, history = past
    )
}

private fun DayRecord.withSteps(n: Int): DayRecord {
    val v = n.coerceIn(0, STEP_DAY_MAX)
    return copy(steps = v, stepMet = stepGoal > 0 && v >= stepGoal)
}

/** Steps recorded between [from] and [to]; a span that crosses an edge is split by time. */
fun recordedBetween(spans: List<StepSpan>, from: Long, to: Long): Int {
    var sum = 0.0
    for (s in spans) {
        val a = maxOf(s.start, from)
        val b = minOf(s.end, to)
        if (s.end <= s.start) {
            if (s.start in from until to) sum += s.steps
        } else if (b > a) {
            sum += s.steps.toDouble() * (b - a) / (s.end - s.start)
        }
    }
    return Math.round(sum).toInt()
}

/**
 * Fills holes using the phone's own step record. [recordedSince] is when recording began;
 * days before that are left alone.
 *
 *  - Today: only when the count has a hole or an estimate in it. Missing steps are added as soon
 *    as they show up. An estimate that was too high is lowered (never by more than was
 *    estimated), and only once the record has caught up.
 *  - Past days: late-evening steps the app missed are added, and days on which the app never ran
 *    get their steps. Yesterday's own estimate can also be lowered.
 */
fun AppState.withRecorded(
    spans: List<StepSpan>,
    recordedSince: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): AppState {
    if (recordedSince <= 0 || spans.isEmpty()) return this
    val today = dateOf(now, zone)
    if (date != today.toString()) return this
    var next = this

    val midnight = dayStart(today, zone)
    val counted = stepsCounted
    val recorded = recordedBetween(spans, midnight, now + 1)
    if (stepUnsure && stepBase >= 0 && recorded > 0) {
        val settled = recordedSince <= midnight && now - stepMovedAt >= RECORD_SETTLE_MS
        // A record that has only a fraction of the steps isn't working properly here: leave it.
        val trusted = recorded * 2 >= counted
        if (recorded > counted) {
            next = next.copy(stepPrior = stepPrior + recorded - counted, steps = maxOf(steps, recorded))
            if (settled) next = next.copy(stepUnsure = false, stepGuess = 0)
        } else if (settled && trusted) {
            val drop = minOf(counted - recorded, stepGuess)
            next = next.copy(stepBase = stepBase + drop, steps = counted - drop, stepUnsure = false, stepGuess = 0)
        }
    }

    val begin = runCatching { LocalDate.parse(this.since) }.getOrElse { today }
    var past = next.history
    for (back in 1..9L) {
        val day = today.minusDays(back)
        val from = dayStart(day, zone)
        if (from < recordedSince || day < begin) break
        val n = recordedBetween(spans, from, dayStart(day.plusDays(1), zone)).coerceAtMost(STEP_DAY_MAX)
        val rec = past[day.toString()]
        if (rec == null) {
            if (n > 0) past = past + (day.toString() to DayRecord(
                waterGoal = waterGoal, proteinGoal = proteinGoal, steps = n, stepGoal = stepGoal,
                stepMet = n >= stepGoal, kcalGoal = kcalGoal
            ))
        } else if (n > rec.steps) {
            past = past + (day.toString() to rec.withSteps(n))
            if (back == 1L) next = next.copy(stepGuessPast = 0)
        } else if (back == 1L && stepGuessPast > 0 && n * 2 >= rec.steps && now - midnight >= RECORD_SETTLE_MS) {
            // Yesterday's estimate was too high: take back at most what was estimated.
            past = past + (day.toString() to rec.withSteps(rec.steps - minOf(rec.steps - n, stepGuessPast)))
            next = next.copy(stepGuessPast = 0)
        }
    }
    if (past !== next.history) next = next.copy(history = past.toSortedMap())
    return next
}

/** Recorded steps in each hour of [day]. */
fun recordedHours(spans: List<StepSpan>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): IntArray =
    IntArray(24) { h ->
        val a = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        recordedBetween(spans, a, a + 3_600_000)
    }

/**
 * Finds the day's walks in recorded pieces of about five minutes: steady walking
 * (40+ steps a minute) without a break longer than [gapMin], [minSteps] or more in total.
 */
fun recordedWalks(
    spans: List<StepSpan>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
    minSteps: Int = 500, gapMin: Int = 6
): List<Walk> {
    val from = dayStart(day, zone)
    val to = dayStart(day.plusDays(1), zone)
    val moving = spans.filter { it.steps > 0 && it.start >= from && it.start < to }.sortedBy { it.start }
    fun steady(s: StepSpan) = s.steps >= 40 * maxOf(1.0, (s.end - s.start) / 60_000.0)
    fun touching(a: StepSpan, b: StepSpan) = b.start - a.end <= 90_000L

    val out = mutableListOf<Walk>()
    var used = -1 // the last piece that already belongs to a walk
    var i = 0
    while (i < moving.size) {
        if (!steady(moving[i])) { i++; continue }
        var first = i
        var last = i
        var j = i + 1
        while (j < moving.size && moving[j].start - moving[last].end <= gapMin * 60_000L) {
            if (steady(moving[j])) last = j
            j++
        }
        // The pieces right before and after hold the walk's first and last minutes.
        val prev = moving.getOrNull(first - 1)
        if (prev != null && first - 1 > used && touching(prev, moving[first]) && prev.steps >= 60) first--
        val after = moving.getOrNull(last + 1)
        if (after != null && touching(moving[last], after) && after.steps >= 60) last++
        val steps = (first..last).sumOf { moving[it].steps }
        // An edge piece was only partly walking: at a normal pace, that many steps take this long.
        fun trim(s: StepSpan) = if (steady(s)) s.end - s.start else minOf(s.end - s.start, s.steps * 600L)
        val a = moving[first].end - trim(moving[first])
        val b = moving[last].start + trim(moving[last])
        if (steps >= minSteps) {
            out += Walk(((a - from) / 60_000).toInt(), minOf(1439, ((b - from) / 60_000).toInt()), steps)
        }
        used = last
        i = last + 1
    }
    return out
}

/**
 * Distance in km. With a height, a step is about 41.4% of it; without one, 0.76 m.
 */
fun stepsKm(steps: Int, heightCm: Int = 0): Double =
    steps * (if (heightCm in HEIGHT_RANGE) heightCm * 0.414 / 100_000 else 0.00076)

/** Calories for walking [steps]: about 0.75 kcal per kg per km, for 70 kg if no weight is given. */
fun stepsKcal(steps: Int, heightCm: Int = 0, weightKg: Int = 0): Int =
    (stepsKm(steps, heightCm) * 0.75 * (if (weightKg in WEIGHT_RANGE) weightKg else 70)).toInt()

fun AppState.kmOf(steps: Int): Double = stepsKm(steps, heightCm)
fun AppState.kcalOf(steps: Int): Int = stepsKcal(steps, heightCm, weightKg)

/** One stretch of walking: minutes after midnight, so 7:10 AM is 430. */
data class Walk(val startMin: Int, val endMin: Int, val steps: Int) {
    val minutes: Int get() = maxOf(1, endMin - startMin)
}
