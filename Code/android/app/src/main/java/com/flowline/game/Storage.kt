package com.flowline.game

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/** Direct port of src/game/storage.ts (localStorage -> SharedPreferences JSON). */
object Storage {

    private const val PREFS = "flowline_native"
    private const val STORAGE_KEY = "flowline_oem_save_v2"

    val ACHIEVEMENTS: List<AchievementDef> = listOf(
        AchievementDef("first_seal", "First Seal", "Seal your first hydraulic chamber."),
        AchievementDef("par_master", "Zero Waste", "Finish any chamber within par moves (3 stars)."),
        AchievementDef("tribute_hero", "Classic Tribute", "Complete Chamber 06: Grand Conduit."),
        AchievementDef("inverter_pro", "Mirror Engineer", "Clear a chamber featuring invertible pipes."),
        AchievementDef("acid_survivor", "Corrosion Proof", "Seal an acid hazard chamber with hull intact."),
        AchievementDef("dual_stream", "Dual Separator", "Route sapphire water & amber oil without mixing."),
        AchievementDef("daily_seal", "Daily Specialist", "Seal a Daily Chamber challenge."),
        AchievementDef("campaign_done", "Hydrovault Master", "Complete all 16 campaign chambers.")
    )

    fun load(context: Context): SaveData {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(STORAGE_KEY, null) ?: return SaveData()
        return try {
            val parsed = JSONObject(raw)
            val save = SaveData()
            val completed = parsed.optJSONObject("completed")
            if (completed != null) {
                val keys = completed.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val id = key.toIntOrNull() ?: continue
                    val rec = completed.optJSONObject(key) ?: continue
                    save.completed[id] = LevelRecord(
                        stars = rec.optInt("stars", 0),
                        bestMoves = rec.optInt("bestMoves", 0),
                        bestTimeSec = rec.optInt("bestTimeSec", 0),
                        bestScore = rec.optInt("bestScore", 0)
                    )
                }
            }
            save.highestUnlocked = 1
            save.endlessCleared = parsed.optInt("endlessCleared", 0)
            save.totalScore = parsed.optInt("totalScore", 0)
            save.dailyCompletedKey = parsed.optString("dailyCompletedKey", "").ifEmpty { null }
            val achievements = parsed.optJSONArray("achievements")
            if (achievements != null) {
                for (i in 0 until achievements.length()) {
                    save.achievements.add(achievements.optString(i))
                }
            }
            // v3+: sequential unlock frontier is stored; older saves rebuild it from records
            val version = parsed.optInt("v", 2)
            val clearedFrontier = (save.completed.keys.maxOrNull() ?: 0) + 1
            save.highestUnlocked = if (version >= 3) {
                maxOf(1, parsed.optInt("highestUnlocked", clearedFrontier), clearedFrontier)
            } else {
                maxOf(1, clearedFrontier)
            }
            save.muted = parsed.optBoolean("muted", false)
            save.haptics = parsed.optBoolean("haptics", true)
            save.liveFlow = parsed.optBoolean("liveFlow", true)
            save.theme = when (parsed.optString("theme", "vault")) {
                "blueprint" -> SurfaceTheme.BLUEPRINT
                "titanium" -> SurfaceTheme.TITANIUM
                else -> SurfaceTheme.VAULT
            }
            save
        } catch (e: Exception) {
            SaveData()
        }
    }

    fun persist(context: Context, data: SaveData) {
        try {
            val json = JSONObject()
            val completed = JSONObject()
            data.completed.forEach { (id, rec) ->
                val o = JSONObject()
                o.put("stars", rec.stars)
                o.put("bestMoves", rec.bestMoves)
                o.put("bestTimeSec", rec.bestTimeSec)
                o.put("bestScore", rec.bestScore)
                completed.put(id.toString(), o)
            }
            json.put("completed", completed)
            json.put("v", 3)
            json.put("highestUnlocked", data.highestUnlocked)
            json.put("endlessCleared", data.endlessCleared)
            json.put("totalScore", data.totalScore)
            if (data.dailyCompletedKey != null) json.put("dailyCompletedKey", data.dailyCompletedKey)
            json.put("achievements", JSONArray(data.achievements))
            json.put("muted", data.muted)
            json.put("haptics", data.haptics)
            json.put("liveFlow", data.liveFlow)
            json.put(
                "theme",
                when (data.theme) {
                    SurfaceTheme.VAULT -> "vault"
                    SurfaceTheme.BLUEPRINT -> "blueprint"
                    SurfaceTheme.TITANIUM -> "titanium"
                }
            )
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(STORAGE_KEY, json.toString()).apply()
        } catch (e: Exception) {
            // ignore storage errors, exactly like the web build
        }
    }

    fun getTodayKey(): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
    }

    class CompletionParams(
        val levelId: Int,
        val isProcedural: Boolean = false,
        val isDaily: Boolean = false,
        val stars: Int,
        val moves: Int,
        val timeSec: Int,
        val scoreEarned: Int,
        val hasAcid: Boolean = false,
        val hasInverters: Boolean = false,
        val hasDualFluid: Boolean = false
    )

    fun recordLevelCompletion(
        context: Context,
        current: SaveData,
        params: CompletionParams
    ): Pair<SaveData, List<AchievementDef>> {
        val next = SaveData(
            completed = current.completed.mapValues { (_, r) ->
                LevelRecord(r.stars, r.bestMoves, r.bestTimeSec, r.bestScore)
            }.toMutableMap(),
            highestUnlocked = current.highestUnlocked,
            endlessCleared = current.endlessCleared,
            totalScore = current.totalScore + params.scoreEarned,
            dailyCompletedKey = current.dailyCompletedKey,
            achievements = current.achievements.toMutableList(),
            muted = current.muted,
            haptics = current.haptics,
            liveFlow = current.liveFlow,
            theme = current.theme
        )

        if (params.isDaily) {
            next.dailyCompletedKey = getTodayKey()
        } else if (params.isProcedural) {
            next.endlessCleared = current.endlessCleared + 1
        } else {
            val prev = current.completed[params.levelId]
            next.completed[params.levelId] = if (prev == null) {
                LevelRecord(params.stars, params.moves, params.timeSec, params.scoreEarned)
            } else {
                LevelRecord(
                    stars = maxOf(prev.stars, params.stars),
                    bestMoves = minOf(prev.bestMoves, params.moves),
                    bestTimeSec = minOf(prev.bestTimeSec, params.timeSec),
                    bestScore = maxOf(prev.bestScore, params.scoreEarned)
                )
            }
            // Sequential progression: sealing a chamber unlocks the next one (forever).
            next.highestUnlocked = maxOf(next.highestUnlocked, params.levelId + 1)
        }

        val newlyUnlocked = mutableListOf<AchievementDef>()
        fun grant(id: String) {
            if (!next.achievements.contains(id)) {
                next.achievements.add(id)
                ACHIEVEMENTS.firstOrNull { it.id == id }?.let { newlyUnlocked.add(it) }
            }
        }

        grant("first_seal")
        if (params.stars == 3) grant("par_master")
        if (params.levelId == 6 && !params.isProcedural) grant("tribute_hero")
        if (params.hasInverters) grant("inverter_pro")
        if (params.hasAcid) grant("acid_survivor")
        if (params.hasDualFluid) grant("dual_stream")
        if (params.isDaily) grant("daily_seal")
        if (next.completed.size >= 16) grant("campaign_done")

        persist(context, next)
        return next to newlyUnlocked
    }
}
