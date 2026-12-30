package com.sipscoop.app.data

import java.time.LocalDate

data class Entry(val id: Long, val time: String, val amount: Int)

data class Food(val name: String, val grams: Int)

/** What happened on one finished day. Older saves only know [met]. */
data class DayRecord(
    val water: Int = 0,
    val protein: Int = 0,
    val waterGoal: Int = 0,
    val proteinGoal: Int = 0,
    /** Water and protein both reached (the diet streak). */
    val met: Boolean = false,
    val steps: Int = 0,
    val stepGoal: Int = 0,
    val stepMet: Boolean = false,
    val kcal: Int = 0,
    val kcalGoal: Int = 0
)

val DEFAULT_FOODS = listOf(
    Food("Boiled egg", 6),
    Food("Paneer 100 g", 18),
    Food("Dal, 1 bowl", 9),
    Food("Whey scoop", 24)
)

val AVATAR_IDS = listOf("m1", "m2", "m3", "f1", "f2", "f3")

data class AppState(
    val onboarded: Boolean = false,
    val name: String = "",
    val age: Int = 22,
    val avatar: String = "m1",
    val since: String = LocalDate.now().toString(),
    val waterGoal: Int = 3000,
    val proteinGoal: Int = 100,
    val waterQuick: List<Int> = listOf(250, 500, 100),
    val proteinQuick: List<Int> = listOf(10, 20, 30),
    /** The amount the water slider is set to. */
    val waterPour: Int = 250,
    /** The water slider has been moved at least once, so its hint is no longer needed. */
    val pourLearned: Boolean = false,
    val foods: List<Food> = DEFAULT_FOODS,
    val date: String = LocalDate.now().toString(),
    val water: List<Entry> = emptyList(),
    val protein: List<Entry> = emptyList(),
    /** Today's calories: from food search, or typed in with "+ kcal". */
    val kcal: List<Entry> = emptyList(),
    val kcalGoal: Int = 2000,
    /** The newest "What's new" pop-up this user has seen (an app versionCode). */
    val seenWhatsNew: Int = 0,
    val history: Map<String, DayRecord> = emptyMap(),
    /** "light", "dark" or "system" */
    val themeMode: String = "system",
    val remindWater: Boolean = true,
    val remindEveryHours: Int = 2,
    val quietStart: Int = 22,
    val quietEnd: Int = 7,
    val remindProtein: Boolean = true,
    val streakAlert: Boolean = false,
    /** Built-in foods picked from search, newest first. */
    val recentFoods: List<String> = emptyList(),
    val stepGoal: Int = 8000,
    /** Steps counted today. */
    val steps: Int = 0,
    /** Phone step-counter value that today's count starts from (-1 = not known yet). */
    val stepBase: Long = -1,
    /** Steps counted earlier today before the phone restarted. */
    val stepPrior: Int = 0,
    /** Last raw value read from the phone's step counter. */
    val stepLast: Long = -1,
    /** When [stepLast] was read (milliseconds; 0 = not known). */
    val stepLastAt: Long = 0,
    /** When the step counter last went up (milliseconds; 0 = not known). */
    val stepMovedAt: Long = 0,
    /** Which start-up of the phone [stepLast] belongs to (0 = not known). */
    val stepBoot: Int = 0,
    /** Today's count may have a hole or an estimate in it (a restart, a missed midnight). */
    val stepUnsure: Boolean = false,
    /** How many of today's steps are an estimate, split over midnight by time. */
    val stepGuess: Int = 0,
    /** The same for yesterday: steps added to it by estimate after midnight. */
    val stepGuessPast: Int = 0,
    /** Height and weight for distance and calories (0 = not given). */
    val heightCm: Int = 0,
    val weightKg: Int = 0,
    val remindSteps: Boolean = true,
    /** A thin, silent notification with today's steps. */
    val stepNotify: Boolean = true,
    /** The app's own text size (0.85 to 1.2). Used unless followPhoneText is on. */
    val textScale: Float = 1f,
    /** Use the phone's text size setting instead of textScale. */
    val followPhoneText: Boolean = false
) {
    val waterTotal: Int get() = water.sumOf { it.amount }
    val proteinTotal: Int get() = protein.sumOf { it.amount }
    val kcalTotal: Int get() = kcal.sumOf { it.amount }
    val todayMet: Boolean get() = waterTotal >= waterGoal && proteinTotal >= proteinGoal
    val stepsMet: Boolean get() = steps >= stepGoal

    /** Diet streak: days in a row with water and protein both reached, counting today once it is. */
    val streak: Int get() = daysInARow(todayMet) { it.met }

    /** Step streak: days in a row with the step goal reached. */
    val stepStreak: Int get() = daysInARow(stepsMet) { it.stepMet }

    private fun daysInARow(today: Boolean, ok: (DayRecord) -> Boolean): Int {
        var count = if (today) 1 else 0
        var day = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() }.minusDays(1)
        while (history[day.toString()]?.let(ok) == true) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    val firstName: String
        get() = name.trim().split(" ").firstOrNull()?.takeIf { it.isNotBlank() } ?: "friend"
}

/** The most anyone can log in one day. */
const val WATER_DAY_MAX = 10000
const val PROTEIN_DAY_MAX = 400

val AppState.waterRoom: Int get() = (WATER_DAY_MAX - waterTotal).coerceAtLeast(0)
val AppState.proteinRoom: Int get() = (PROTEIN_DAY_MAX - proteinTotal).coerceAtLeast(0)

/** Adds water, but never past the daily maximum (only the part that fits is logged). */
fun AppState.addWater(ml: Int): AppState {
    val add = minOf(ml, waterRoom)
    return if (add <= 0) this else copy(water = water + Store.newEntry(add))
}

fun AppState.addProtein(g: Int): AppState {
    val add = minOf(g, proteinRoom)
    return if (add <= 0) this else copy(protein = protein + Store.newEntry(add))
}

/** Trims a list of entries from the newest end so its total stays within [max]. */
fun capEntries(list: List<Entry>, max: Int): List<Entry> {
    var left = max
    val out = ArrayList<Entry>()
    for (e in list) {
        if (left <= 0) break
        val a = minOf(e.amount, left)
        if (a > 0) out.add(if (a == e.amount) e else e.copy(amount = a))
        left -= a
    }
    return out
}

/** Keeps today's totals within the daily maximums (fixes anything logged by older versions). */
fun AppState.withinDailyLimits(): AppState {
    val w = if (waterTotal > WATER_DAY_MAX) capEntries(water, WATER_DAY_MAX) else water
    val p = if (proteinTotal > PROTEIN_DAY_MAX) capEntries(protein, PROTEIN_DAY_MAX) else protein
    return if (w === water && p === protein) this else copy(water = w, protein = p)
}

fun AppState.resetToday(): AppState = copy(water = emptyList(), protein = emptyList(), kcal = emptyList())

const val STEP_GOAL_MAX = 50000
const val KCAL_GOAL_MIN = 800
const val KCAL_GOAL_MAX = 6000
/** Most calories one "+ kcal" entry may add, and a day may hold. */
const val KCAL_ENTRY_MAX = 5000
const val KCAL_DAY_MAX = 20000

/** Adds calories to today, keeping the day within a sensible limit. */
fun AppState.addKcal(amount: Int): AppState {
    val add = minOf(amount, KCAL_DAY_MAX - kcalTotal)
    return if (add <= 0) this else copy(kcal = kcal + Store.newEntry(add))
}
const val STEP_DAY_MAX = 100000
