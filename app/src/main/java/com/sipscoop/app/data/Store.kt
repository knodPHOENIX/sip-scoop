package com.sipscoop.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object Store {
    private const val PREFS = "sip_scoop"
    private const val KEY = "state"
    private const val BACKUP_KEY = "state_backup_before_sqlite"
    private var counter = 0L

    fun newEntry(amount: Int): Entry {
        counter++
        return Entry(System.currentTimeMillis() * 1000 + (counter % 1000), now(), amount)
    }

    fun now(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

    fun load(context: Context): AppState {
        val state = runCatching { readDb(context) }.getOrNull() ?: AppState()
        val rolled = rollOver(state).withinDailyLimits()
        if (rolled !== state) save(context, rolled)
        return rolled
    }

    fun save(context: Context, state: AppState) {
        runCatching { writeDb(context, state) }
    }

    fun update(context: Context, change: (AppState) -> AppState): AppState {
        val next = change(load(context))
        save(context, next)
        return next
    }

    /** Removes everything saved on this phone. */
    fun clear(context: Context) {
        val db = SipDatabase.get(context).writableDatabase
        db.inTransaction {
            delete("settings", null, null)
            delete("day", null, null)
            delete("entry", null, null)
            delete("food", null, null)
        }
        savedDays = null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ------------------------------------------------------------------ SQLite

    /** Days already written, so a save only touches the rows that changed. */
    private var savedDays: Map<String, DayRecord>? = null

    /** Lists and the day log live in their own tables; everything else is a settings row. */
    private val TABLE_KEYS = setOf("water", "protein", "kcal", "history", "foods")

    private fun readDb(context: Context): AppState? {
        val db = SipDatabase.get(context).writableDatabase
        val o = JSONObject()
        db.query("settings", arrayOf("key", "value"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                runCatching { o.put(c.getString(0), JSONObject(c.getString(1)).opt("v")) }
            }
        }
        if (o.length() == 0) return migrateFromPrefs(context)

        val date = o.optString("date", LocalDate.now().toString())
        val water = JSONArray()
        val protein = JSONArray()
        val kcal = JSONArray()
        db.query("entry", arrayOf("id", "kind", "time", "amount"), "date = ?", arrayOf(date), null, null, "id").use { c ->
            while (c.moveToNext()) {
                val e = JSONObject().put("id", c.getLong(0)).put("t", c.getString(2)).put("a", c.getInt(3))
                when (c.getString(1)) {
                    "water" -> water.put(e)
                    "kcal" -> kcal.put(e)
                    else -> protein.put(e)
                }
            }
        }
        val hist = JSONObject()
        val days = mutableMapOf<String, DayRecord>()
        db.query(
            "day", arrayOf("date", "water", "protein", "water_goal", "protein_goal", "met", "steps", "step_goal", "step_met", "kcal", "kcal_goal"),
            null, null, null, null, "date"
        ).use { c ->
            while (c.moveToNext()) {
                val r = DayRecord(
                    c.getInt(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getInt(5) == 1,
                    c.getInt(6), c.getInt(7), c.getInt(8) == 1, c.getInt(9), c.getInt(10)
                )
                days[c.getString(0)] = r
                hist.put(
                    c.getString(0),
                    JSONObject().put("w", r.water).put("p", r.protein).put("wg", r.waterGoal).put("pg", r.proteinGoal)
                        .put("m", r.met).put("s", r.steps).put("sg", r.stepGoal).put("sm", r.stepMet)
                        .put("k", r.kcal).put("kg", r.kcalGoal)
                )
            }
        }
        val foods = JSONArray()
        db.query("food", arrayOf("name", "grams"), null, null, null, null, "position").use { c ->
            while (c.moveToNext()) foods.put(JSONObject().put("n", c.getString(0)).put("g", c.getInt(1)))
        }
        o.put("water", water).put("protein", protein).put("kcal", kcal).put("history", hist).put("foods", foods)
        savedDays = days
        return fromJson(o)
    }

    private fun writeDb(context: Context, s: AppState) {
        val db = SipDatabase.get(context).writableDatabase
        val json = toJson(s)
        db.inTransaction {
            // Settings: one row each.
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k in TABLE_KEYS) continue
                val row = ContentValues().apply {
                    put("key", k)
                    put("value", JSONObject().put("v", json.get(k)).toString())
                }
                insertWithOnConflict("settings", null, row, SQLiteDatabase.CONFLICT_REPLACE)
            }

            // Today's log: rewrite only today's entries; earlier days stay as they are.
            delete("entry", "date = ?", arrayOf(s.date))
            fun putEntries(kind: String, list: List<Entry>) = list.forEach { e ->
                insertWithOnConflict("entry", null, ContentValues().apply {
                    put("id", e.id); put("date", s.date); put("kind", kind); put("time", e.time); put("amount", e.amount)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            putEntries("water", s.water)
            putEntries("protein", s.protein)
            putEntries("kcal", s.kcal)

            // Finished days: only rows that are new or changed.
            val before = savedDays
            s.history.forEach { (date, r) ->
                if (before?.get(date) != r) insertWithOnConflict("day", null, dayValues(date, r), SQLiteDatabase.CONFLICT_REPLACE)
            }
            val oldest = s.history.keys.minOrNull()
            if (oldest != null) {
                delete("day", "date < ?", arrayOf(oldest))
                delete("entry", "date < ?", arrayOf(oldest))
                delete("step_hour", "date < ?", arrayOf(oldest))
                delete("walk", "date < ?", arrayOf(oldest))
            } else if (s.history.isEmpty() && !before.isNullOrEmpty()) {
                delete("day", null, null)
            }

            // Quick foods, in order.
            delete("food", null, null)
            s.foods.forEachIndexed { i, f ->
                insert("food", null, ContentValues().apply { put("position", i); put("name", f.name); put("grams", f.grams) })
            }
        }
        savedDays = s.history
    }

    /**
     * First start after updating from a version that kept everything in one saved block:
     * copy it into the database. The old block is kept as a backup.
     */
    private fun migrateFromPrefs(context: Context): AppState? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return null
        val old = runCatching { fromJson(JSONObject(raw)) }.getOrNull() ?: return null
        savedDays = null
        writeDb(context, old)
        prefs.edit().putString(BACKUP_KEY, raw).remove(KEY).commit()
        return old
    }

    /** Starts a fresh day when the date has changed, keeping a record of the old one. */
    private fun rollOver(state: AppState): AppState {
        val today = LocalDate.now().toString()
        if (state.date == today) return state
        val record = DayRecord(
            water = state.waterTotal,
            protein = state.proteinTotal,
            waterGoal = state.waterGoal,
            proteinGoal = state.proteinGoal,
            met = state.todayMet,
            steps = state.steps,
            stepGoal = state.stepGoal,
            stepMet = state.stepsMet,
            kcal = state.kcalTotal,
            kcalGoal = state.kcalGoal
        )
        val history = (state.history + (state.date to record))
            .toSortedMap()
            .entries
            .toList()
            .takeLast(400)
            .associate { it.key to it.value }
        return state.copy(
            date = today, water = emptyList(), protein = emptyList(), kcal = emptyList(), history = history,
            steps = 0, stepBase = -1, stepPrior = 0, stepUnsure = false, stepGuess = 0,
            // An estimate not yet checked against the phone's record gets checked as yesterday's.
            stepGuessPast = if (LocalDate.now().minusDays(1).toString() == state.date) state.stepGuess else 0
        )
    }

    private fun entriesToJson(list: List<Entry>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("t", it.time).put("a", it.amount)) }
    }

    private fun entriesFromJson(arr: JSONArray?): List<Entry> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Entry(o.optLong("id"), o.optString("t"), o.optInt("a"))
        }
    }

    private fun intsToJson(list: List<Int>) = JSONArray().apply { list.forEach { put(it) } }

    private fun intsFromJson(arr: JSONArray?, fallback: List<Int>): List<Int> {
        if (arr == null || arr.length() == 0) return fallback
        return (0 until arr.length()).map { arr.optInt(it) }
    }

    private fun toJson(s: AppState): JSONObject {
        val foods = JSONArray().apply {
            s.foods.forEach { put(JSONObject().put("n", it.name).put("g", it.grams)) }
        }
        val hist = JSONObject()
        s.history.forEach { (day, r) ->
            hist.put(
                day,
                JSONObject().put("w", r.water).put("p", r.protein)
                    .put("wg", r.waterGoal).put("pg", r.proteinGoal).put("m", r.met)
                    .put("s", r.steps).put("sg", r.stepGoal).put("sm", r.stepMet)
                    .put("k", r.kcal).put("kg", r.kcalGoal)
            )
        }
        return JSONObject()
            .put("onboarded", s.onboarded)
            .put("name", s.name)
            .put("age", s.age)
            .put("avatar", s.avatar)
            .put("since", s.since)
            .put("waterGoal", s.waterGoal)
            .put("proteinGoal", s.proteinGoal)
            .put("waterQuick", intsToJson(s.waterQuick))
            .put("proteinQuick", intsToJson(s.proteinQuick))
            .put("waterPour", s.waterPour)
            .put("pourLearned", s.pourLearned)
            .put("foods", foods)
            .put("date", s.date)
            .put("water", entriesToJson(s.water))
            .put("protein", entriesToJson(s.protein))
            .put("kcal", entriesToJson(s.kcal))
            .put("kcalGoal", s.kcalGoal)
            .put("seenWhatsNew", s.seenWhatsNew)
            .put("history", hist)
            .put("themeMode", s.themeMode)
            .put("remindWater", s.remindWater)
            .put("remindEveryHours", s.remindEveryHours)
            .put("quietStart", s.quietStart)
            .put("quietEnd", s.quietEnd)
            .put("remindProtein", s.remindProtein)
            .put("streakAlert", s.streakAlert)
            .put("recentFoods", JSONArray().apply { s.recentFoods.forEach { put(it) } })
            .put("stepGoal", s.stepGoal)
            .put("steps", s.steps)
            .put("stepBase", s.stepBase)
            .put("stepPrior", s.stepPrior)
            .put("stepLast", s.stepLast)
            .put("stepLastAt", s.stepLastAt)
            .put("remindSteps", s.remindSteps)
            .put("stepMovedAt", s.stepMovedAt)
            .put("stepBoot", s.stepBoot)
            .put("stepUnsure", s.stepUnsure)
            .put("stepGuess", s.stepGuess)
            .put("stepGuessPast", s.stepGuessPast)
            .put("heightCm", s.heightCm)
            .put("weightKg", s.weightKg)
            .put("stepNotify", s.stepNotify)
            .put("textScale", s.textScale.toDouble())
            .put("followPhoneText", s.followPhoneText)
    }

    private fun fromJson(o: JSONObject): AppState {
        val def = AppState()
        val foodsArr = o.optJSONArray("foods")
        val foods = if (foodsArr == null || foodsArr.length() == 0) DEFAULT_FOODS else
            (0 until foodsArr.length()).map {
                val f = foodsArr.getJSONObject(it)
                Food(f.optString("n"), f.optInt("g"))
            }
        val histObj = o.optJSONObject("history")
        val history = mutableMapOf<String, DayRecord>()
        if (histObj != null) {
            val keys = histObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val rec = histObj.optJSONObject(k)
                history[k] = if (rec != null) {
                    DayRecord(
                        rec.optInt("w"), rec.optInt("p"), rec.optInt("wg"), rec.optInt("pg"), rec.optBoolean("m"),
                        rec.optInt("s"), rec.optInt("sg"), rec.optBoolean("sm"),
                        rec.optInt("k"), rec.optInt("kg")
                    )
                } else {
                    // saves from version 1 only stored whether the day was a success
                    DayRecord(met = histObj.optBoolean(k))
                }
            }
        }
        val avatar = o.optString("avatar", def.avatar).takeIf { it in AVATAR_IDS || it == "photo" } ?: def.avatar
        return AppState(
            onboarded = o.optBoolean("onboarded", false),
            name = o.optString("name", ""),
            age = o.optInt("age", def.age),
            avatar = avatar,
            since = o.optString("since", o.optString("date", def.since)),
            waterGoal = o.optInt("waterGoal", def.waterGoal).coerceIn(1, 10000),
            proteinGoal = o.optInt("proteinGoal", def.proteinGoal).coerceIn(1, 400),
            waterQuick = intsFromJson(o.optJSONArray("waterQuick"), def.waterQuick),
            proteinQuick = intsFromJson(o.optJSONArray("proteinQuick"), def.proteinQuick),
            waterPour = o.optInt("waterPour", def.waterPour).coerceIn(50, 500),
            pourLearned = o.optBoolean("pourLearned", false),
            foods = foods,
            date = o.optString("date", def.date),
            water = entriesFromJson(o.optJSONArray("water")),
            protein = entriesFromJson(o.optJSONArray("protein")),
            kcal = entriesFromJson(o.optJSONArray("kcal")),
            kcalGoal = o.optInt("kcalGoal", def.kcalGoal).coerceIn(KCAL_GOAL_MIN, KCAL_GOAL_MAX),
            seenWhatsNew = o.optInt("seenWhatsNew", 0),
            history = history,
            themeMode = o.optString("themeMode", def.themeMode),
            remindWater = o.optBoolean("remindWater", def.remindWater),
            remindEveryHours = o.optInt("remindEveryHours", def.remindEveryHours).coerceIn(1, 3),
            quietStart = o.optInt("quietStart", def.quietStart),
            quietEnd = o.optInt("quietEnd", def.quietEnd),
            remindProtein = o.optBoolean("remindProtein", def.remindProtein),
            streakAlert = o.optBoolean("streakAlert", def.streakAlert),
            recentFoods = o.optJSONArray("recentFoods")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            stepGoal = o.optInt("stepGoal", def.stepGoal).coerceIn(500, STEP_GOAL_MAX),
            steps = o.optInt("steps", 0).coerceIn(0, STEP_DAY_MAX),
            stepBase = o.optLong("stepBase", -1),
            stepPrior = o.optInt("stepPrior", 0),
            stepLast = o.optLong("stepLast", -1),
            stepLastAt = o.optLong("stepLastAt", 0),
            remindSteps = o.optBoolean("remindSteps", def.remindSteps),
            stepMovedAt = o.optLong("stepMovedAt", 0),
            stepBoot = o.optInt("stepBoot", 0),
            stepUnsure = o.optBoolean("stepUnsure", false),
            stepGuess = o.optInt("stepGuess", 0),
            stepGuessPast = o.optInt("stepGuessPast", 0),
            heightCm = o.optInt("heightCm", 0).let { if (it in HEIGHT_RANGE) it else 0 },
            weightKg = o.optInt("weightKg", 0).let { if (it in WEIGHT_RANGE) it else 0 },
            stepNotify = o.optBoolean("stepNotify", def.stepNotify),
            textScale = o.optDouble("textScale", def.textScale.toDouble()).toFloat().coerceIn(0.85f, 1.2f),
            followPhoneText = o.optBoolean("followPhoneText", def.followPhoneText)
        )
    }
}
