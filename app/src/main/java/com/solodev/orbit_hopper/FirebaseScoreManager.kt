package com.solodev.orbit_hopper

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions

object FirebaseScoreManager {
    private const val TAG = "FirebaseScoreManager"
    private const val COLLECTION_SCORES = "user_scores"

    private val db: FirebaseFirestore? by lazy {
        try {
            FirebaseFirestore.getInstance()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize FirebaseFirestore", e)
            null
        }
    }

    /**
     * Saves user profile and high score to Firebase Firestore using unique mobile device ID.
     * No user login required!
     */
    fun saveProfileAndScore(profile: UserProfile, onResult: ((Boolean, String?) -> Unit)? = null) {
        val firestore = db ?: run {
            onResult?.invoke(false, "Firebase not initialized")
            return
        }

        val scoreData = hashMapOf(
            "deviceId" to profile.deviceId,
            "name" to profile.name,
            "iconId" to profile.iconId,
            "bestScore" to profile.bestScore,
            "totalStars" to profile.totalStars,
            "updatedAt" to Timestamp.now()
        )

        firestore.collection(COLLECTION_SCORES)
            .document(profile.deviceId)
            .set(scoreData, SetOptions.merge())
            .addOnSuccessListener {
                Log.d(TAG, "Successfully synced score to Firebase for device ${profile.deviceId}")
                onResult?.invoke(true, null)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Error syncing score to Firebase", e)
                onResult?.invoke(false, e.localizedMessage)
            }
    }

    /**
     * Fetches global leaderboard scores from Firebase.
     */
    fun fetchLeaderboard(limit: Long = 20, onResult: (List<UserProfile>) -> Unit) {
        val firestore = db ?: run {
            onResult(emptyList())
            return
        }

        firestore.collection(COLLECTION_SCORES)
            .orderBy("bestScore", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .addOnSuccessListener { snapshot ->
                val list = snapshot.documents.mapNotNull { doc ->
                    val deviceId = doc.getString("deviceId") ?: doc.id
                    val name = doc.getString("name") ?: "Space Hopper"
                    val iconId = doc.getString("iconId") ?: "rocket"
                    val bestScore = (doc.getLong("bestScore") ?: 0L).toInt()
                    val totalStars = (doc.getLong("totalStars") ?: 0L).toInt()

                    UserProfile(
                        deviceId = deviceId,
                        name = name,
                        iconId = iconId,
                        bestScore = bestScore,
                        totalStars = totalStars
                    )
                }
                onResult(list)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Error fetching leaderboard", e)
                onResult(emptyList())
            }
    }
}
