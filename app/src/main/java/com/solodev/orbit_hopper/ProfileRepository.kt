package com.solodev.orbit_hopper

import android.content.Context
import androidx.core.content.edit
import java.util.UUID

class ProfileRepository(context: Context) {
    private val prefs = context.getSharedPreferences("orbit_profile", Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences("orbit", Context.MODE_PRIVATE)

    fun getProfile(): UserProfile {
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrEmpty()) {
            deviceId = "mob_" + UUID.randomUUID().toString().replace("-", "").take(12)
            prefs.edit { putString(KEY_DEVICE_ID, deviceId) }
        }

        var name = prefs.getString(KEY_NAME, null)
        if (name.isNullOrEmpty()) {
            name = RandomProfileGenerator.generateName()
            prefs.edit { putString(KEY_NAME, name) }
        }

        var iconId = prefs.getString(KEY_ICON_ID, null)
        if (iconId.isNullOrEmpty()) {
            iconId = ProfileIconPresets.getRandomIcon().id
            prefs.edit { putString(KEY_ICON_ID, iconId) }
        }

        // Get score from legacy or profile prefs
        val legacyBest = legacyPrefs.getInt("best", 0)
        val bestScore = maxOf(prefs.getInt(KEY_BEST_SCORE, 0), legacyBest)
        val totalStars = prefs.getInt(KEY_TOTAL_STARS, 0)

        // Make sure both prefs stay in sync
        if (legacyBest != bestScore) {
            legacyPrefs.edit { putInt("best", bestScore) }
        }

        return UserProfile(
            deviceId = deviceId,
            name = name,
            iconId = iconId,
            bestScore = bestScore,
            totalStars = totalStars
        )
    }

    fun updateName(newName: String): UserProfile {
        val cleanName = newName.trim().ifEmpty { RandomProfileGenerator.generateName() }
        prefs.edit { putString(KEY_NAME, cleanName) }
        return getProfile()
    }

    fun updateIconId(newIconId: String): UserProfile {
        prefs.edit { putString(KEY_ICON_ID, newIconId) }
        return getProfile()
    }

    fun updateScores(bestScore: Int, starsCollected: Int): UserProfile {
        val current = getProfile()
        val newBest = maxOf(current.bestScore, bestScore)
        val newStars = current.totalStars + starsCollected

        prefs.edit {
            putInt(KEY_BEST_SCORE, newBest)
            putInt(KEY_TOTAL_STARS, newStars)
        }
        legacyPrefs.edit { putInt("best", newBest) }

        return getProfile()
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_NAME = "profile_name"
        private const val KEY_ICON_ID = "profile_icon_id"
        private const val KEY_BEST_SCORE = "best_score"
        private const val KEY_TOTAL_STARS = "total_stars"
    }
}
