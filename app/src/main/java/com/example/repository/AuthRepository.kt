package com.example.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) {
    companion object {
        private val USERNAME_REGEX = Regex("^[a-zA-Z0-9._]{3,30}$")

        fun normalizeUsername(username: String): String = username.trim().lowercase()

        fun isValidUsernameFormat(username: String): Boolean =
            USERNAME_REGEX.matches(username.trim())
    }

    private fun validateUsernameFormatOrThrow(username: String) {
        val trimmed = username.trim()
        if (trimmed.length < 3) {
            throw IllegalArgumentException("Username must be at least 3 characters.")
        }
        if (trimmed.length > 30) {
            throw IllegalArgumentException("Username must be 30 characters or less.")
        }
        if (!USERNAME_REGEX.matches(trimmed)) {
            throw IllegalArgumentException("Only letters, numbers, dots, and underscores allowed.")
        }
    }

    private fun unwrapUsernameConflict(e: Throwable): IllegalStateException? {
        var cur: Throwable? = e
        while (cur != null) {
            if (cur is IllegalStateException) return cur
            cur = cur.cause
        }
        return null
    }

    private suspend fun hasLegacyUserConflict(
        trimmed: String,
        normalized: String,
        excludeUserId: String? = null
    ): Boolean {
        val usersCol = firestore.collection("users")
        val normalizedSnap = usersCol
            .whereEqualTo("normalizedUsername", normalized)
            .limit(5)
            .get()
            .await()
        if (normalizedSnap.documents.any { excludeUserId.isNullOrBlank() || it.id != excludeUserId }) {
            return true
        }

        val exactSnap = usersCol
            .whereEqualTo("username", trimmed)
            .limit(5)
            .get()
            .await()
        if (exactSnap.documents.any { excludeUserId.isNullOrBlank() || it.id != excludeUserId }) {
            return true
        }

        if (trimmed != normalized) {
            val lowerSnap = usersCol
                .whereEqualTo("username", normalized)
                .limit(5)
                .get()
                .await()
            if (lowerSnap.documents.any { excludeUserId.isNullOrBlank() || it.id != excludeUserId }) {
                return true
            }
        }
        return false
    }

    private suspend fun ensureNoUsernameConflict(
        trimmed: String,
        normalized: String,
        excludeUserId: String? = null
    ) {
        try {
            val registryDoc = firestore.collection("usernames").document(normalized).get().await()
            if (registryDoc.exists()) {
                val holderId = registryDoc.getString("userId").orEmpty()
                if (excludeUserId.isNullOrBlank() || holderId != excludeUserId) {
                    throw IllegalStateException("Username @$normalized is already taken. Please choose another.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AuthRepository", "Username registry pre-check failed: ${e.message}")
            throw IllegalStateException("Couldn't verify username availability right now. Please try again.")
        }

        if (hasLegacyUserConflict(trimmed, normalized, excludeUserId)) {
            throw IllegalStateException("Username @$normalized is already taken. Please choose another.")
        }
    }

    private suspend fun claimUsernameAndWriteUser(
        uid: String,
        trimmedUsername: String,
        normalized: String,
        userData: Map<String, Any>
    ) {
        val usernameRef = firestore.collection("usernames").document(normalized)
        val userRef = firestore.collection("users").document(uid)
        val now = System.currentTimeMillis()
        val usernameClaim = hashMapOf(
            "userId" to uid,
            "username" to trimmedUsername,
            "createdAt" to now
        )

        firestore.runTransaction { transaction ->
            val existing = transaction.get(usernameRef)
            if (existing.exists()) {
                val holderId = existing.getString("userId").orEmpty()
                if (holderId != uid) {
                    throw IllegalStateException("Username @$normalized is already taken. Please choose another.")
                }
            }
            transaction.set(usernameRef, usernameClaim)
            transaction.set(userRef, userData)
        }.await()
    }

    suspend fun signUp(email: String, pass: String, username: String) {
        val trimmedEmail = email.trim().lowercase()
        val trimmedUsername = username.trim()
        val normalized = normalizeUsername(trimmedUsername)
        validateUsernameFormatOrThrow(trimmedUsername)
        ensureNoUsernameConflict(trimmedUsername, normalized)

        val result = auth.createUserWithEmailAndPassword(trimmedEmail, pass).await()
        val uid = result.user?.uid ?: throw IllegalStateException("Account created but user ID is unavailable")

        val user = hashMapOf<String, Any>(
            "uid" to uid,
            "username" to trimmedUsername,
            "normalizedUsername" to normalized,
            "profilePicUrl" to "",
            "bio" to ""
        )

        try {
            if (hasLegacyUserConflict(trimmedUsername, normalized, excludeUserId = uid)) {
                throw IllegalStateException("Username @$normalized is already taken. Please choose another.")
            }
            claimUsernameAndWriteUser(uid, trimmedUsername, normalized, user)
            com.example.model.DatabaseInitializer.initializeUserSchemaSafe(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val conflict = unwrapUsernameConflict(e)
            if (conflict != null) {
                runCatching { result.user?.delete()?.await() }
                throw conflict
            }
            android.util.Log.e("AuthRepository", "Failed to save user profile due to rules", e)
            throw e
        }
    }

    suspend fun isEmailRegistered(email: String): Boolean {
        val trimmed = email.trim().lowercase()
        if (trimmed.isEmpty()) return false
        return try {
            val result = auth.fetchSignInMethodsForEmail(trimmed).await()
            val methods = result.signInMethods
            methods != null && methods.isNotEmpty()
        } catch (e: Exception) {
            android.util.Log.w("AuthRepository", "fetchSignInMethodsForEmail check failed: ${e.message}")
            false
        }
    }

    suspend fun isUsernameAvailable(username: String, excludeUserId: String? = null): Boolean {
        val trimmed = username.trim()
        val normalized = normalizeUsername(trimmed)
        if (!isValidUsernameFormat(trimmed)) return false

        try {
            val registryDoc = firestore.collection("usernames").document(normalized).get().await()
            if (registryDoc.exists()) {
                val ownerId = registryDoc.getString("userId").orEmpty()
                if (excludeUserId.isNullOrBlank() || ownerId != excludeUserId) {
                    return false
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AuthRepository", "Error checking usernames registry: ${e.message}")
        }

        return !hasLegacyUserConflict(trimmed, normalized, excludeUserId)
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim().lowercase()).await()
    }

    suspend fun signUpWithFullProfile(
        email: String,
        pass: String,
        username: String,
        fullName: String,
        photoUrl: String,
        bio: String,
        gender: String
    ): String {
        val trimmedEmail = email.trim().lowercase()
        val trimmedUsername = username.trim()
        val normalized = normalizeUsername(trimmedUsername)
        validateUsernameFormatOrThrow(trimmedUsername)
        ensureNoUsernameConflict(trimmedUsername, normalized)

        val result = auth.createUserWithEmailAndPassword(trimmedEmail, pass).await()
        val uid = result.user?.uid ?: throw IllegalStateException("Account created but user ID is unavailable")

        val user = hashMapOf<String, Any>(
            "uid" to uid,
            "id" to uid,
            "email" to trimmedEmail,
            "username" to trimmedUsername,
            "normalizedUsername" to normalized,
            "name" to fullName.trim(),
            "displayName" to fullName.trim(),
            "profilePicUrl" to photoUrl,
            "avatarUrl" to photoUrl,
            "bio" to bio.trim(),
            "gender" to gender,
            "createdAt" to System.currentTimeMillis(),
            "followerCount" to 0,
            "followingCount" to 0,
            "isVerified" to false,
            "isAdmin" to false,
            "status" to "online"
        )

        try {
            if (hasLegacyUserConflict(trimmedUsername, normalized, excludeUserId = uid)) {
                throw IllegalStateException("Username @$normalized is already taken. Please choose another.")
            }
            claimUsernameAndWriteUser(uid, trimmedUsername, normalized, user)
            com.example.model.DatabaseInitializer.initializeUserSchemaSafe(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val conflict = unwrapUsernameConflict(e)
            if (conflict != null) {
                runCatching { result.user?.delete()?.await() }
                throw conflict
            }
            android.util.Log.e("AuthRepository", "Failed to save user profile due to rules", e)
            throw e
        }
        return uid
    }

    suspend fun updateUsernameTransaction(
        userId: String,
        newUsername: String,
        oldUsername: String? = null,
        extraUserUpdates: Map<String, Any> = emptyMap()
    ) {
        if (userId.isBlank()) throw IllegalArgumentException("User ID is required.")
        val trimmedNew = newUsername.trim()
        val newNormalized = normalizeUsername(trimmedNew)
        validateUsernameFormatOrThrow(trimmedNew)

        if (hasLegacyUserConflict(trimmedNew, newNormalized, excludeUserId = userId)) {
            throw IllegalStateException("Username @$newNormalized is already taken. Please choose another.")
        }

        val newUsernameRef = firestore.collection("usernames").document(newNormalized)
        val userRef = firestore.collection("users").document(userId)
        val oldParamNormalized = oldUsername?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val oldParamRef = if (oldParamNormalized != null && oldParamNormalized != newNormalized) {
            firestore.collection("usernames").document(oldParamNormalized)
        } else {
            null
        }
        val now = System.currentTimeMillis()

        try {
            firestore.runTransaction { transaction ->
                val existingNew = transaction.get(newUsernameRef)
                val userDoc = transaction.get(userRef)
                val oldParamSnap = oldParamRef?.let { transaction.get(it) }

                val docOldNormalized = (userDoc.getString("normalizedUsername")
                    ?: userDoc.getString("username"))
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.isNotEmpty() && it != newNormalized && it != oldParamNormalized }
                val docOldRef = docOldNormalized?.let { firestore.collection("usernames").document(it) }
                val docOldSnap = docOldRef?.let { transaction.get(it) }

                if (existingNew.exists()) {
                    val holderId = existingNew.getString("userId").orEmpty()
                    if (holderId != userId) {
                        throw IllegalStateException("Username @$newNormalized is already taken. Please choose another.")
                    }
                }

                if (!existingNew.exists()) {
                    transaction.set(
                        newUsernameRef,
                        hashMapOf(
                            "userId" to userId,
                            "username" to trimmedNew,
                            "createdAt" to now
                        )
                    )
                }

                if (oldParamRef != null && oldParamSnap != null && oldParamSnap.exists()) {
                    val holderId = oldParamSnap.getString("userId").orEmpty()
                    if (holderId == userId) {
                        transaction.delete(oldParamRef)
                    }
                }
                if (docOldRef != null && docOldSnap != null && docOldSnap.exists()) {
                    val holderId = docOldSnap.getString("userId").orEmpty()
                    if (holderId == userId) {
                        transaction.delete(docOldRef)
                    }
                }

                val userUpdates = HashMap<String, Any>(extraUserUpdates).apply {
                    put("username", trimmedNew)
                    put("normalizedUsername", newNormalized)
                }
                if (userDoc.exists()) {
                    transaction.update(userRef, userUpdates)
                } else {
                    userUpdates["uid"] = userId
                    userUpdates["id"] = userId
                    transaction.set(userRef, userUpdates, SetOptions.merge())
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            unwrapUsernameConflict(e)?.let { throw it }
            throw e
        }
    }

    suspend fun claimUniqueUsernameAndSaveUser(
        uid: String,
        preferredSeed: String,
        buildUserData: (username: String, normalizedUsername: String) -> Map<String, Any>
    ): String {
        val baseRaw = preferredSeed.trim().lowercase()
            .replace(Regex("[^a-z0-9._]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
            .ifEmpty { "user" }
        val base = (if (baseRaw.length < 3) "${baseRaw}_user" else baseRaw).take(22)

        val candidates = mutableListOf(base)
        for (i in 1..5) {
            candidates.add("${base}_$i".take(30))
        }
        repeat(5) {
            val suffix = (1000..9999).random()
            candidates.add("${base.take(24)}_$suffix")
        }
        val uidSuffix = uid.lowercase().replace(Regex("[^a-z0-9]"), "").take(6).ifEmpty { "01" }
        candidates.add("${base.take(22)}_$uidSuffix")
        candidates.add("user_${System.currentTimeMillis().toString().takeLast(8)}")

        for (candidate in candidates.distinct()) {
            if (!isValidUsernameFormat(candidate)) continue
            val normalized = normalizeUsername(candidate)
            val available = try {
                isUsernameAvailable(candidate, excludeUserId = uid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!available) continue

            try {
                val userData = buildUserData(candidate, normalized)
                claimUsernameAndWriteUser(uid, candidate, normalized, userData)
                return candidate
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (unwrapUsernameConflict(e) != null) {
                    continue
                }
                throw e
            }
        }
        throw IllegalStateException("Could not allocate a unique username. Please try again.")
    }

    suspend fun signInAsGuest() {
        val context = try { com.example.myAppInstance } catch (_: Exception) { null }
            ?: throw IllegalStateException("App context unavailable for guest login")

        val prefs = context.getSharedPreferences("guest_auth", android.content.Context.MODE_PRIVATE)
        var guestEmail = prefs.getString("guest_email", null)
        var guestPass = prefs.getString("guest_pass", null)

        if (guestEmail.isNullOrBlank() || guestPass.isNullOrBlank()) {
            val androidId = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID
            ) ?: java.util.UUID.randomUUID().toString().take(8)
            guestEmail = "guest_${androidId.take(8)}@socialindia.com"
            guestPass = "guestPass_${androidId.take(8)}"
            prefs.edit()
                .putString("guest_email", guestEmail)
                .putString("guest_pass", guestPass)
                .apply()
        }

        try {
            val result = try {
                auth.signInWithEmailAndPassword(guestEmail, guestPass).await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                auth.createUserWithEmailAndPassword(guestEmail, guestPass).await()
            }

            val userId = result.user?.uid ?: throw IllegalStateException("Guest login succeeded without user ID")
            try {
                val doc = firestore.collection("users").document(userId).get().await()
                if (!doc.exists()) {
                    val guestUsername = "Guest_${userId.take(5)}"
                    val normalizedGuest = normalizeUsername(guestUsername)
                    val user = hashMapOf<String, Any>(
                        "uid" to userId,
                        "username" to guestUsername,
                        "normalizedUsername" to normalizedGuest,
                        "profilePicUrl" to "",
                        "bio" to "Exploring the app as a guest."
                    )
                    try {
                        claimUsernameAndWriteUser(userId, guestUsername, normalizedGuest, user)
                    } catch (_: Exception) {
                        val fallbackName = "guest_${userId.take(8).lowercase()}"
                        claimUsernameAndWriteUser(userId, fallbackName, fallbackName, user + ("username" to fallbackName) + ("normalizedUsername" to fallbackName))
                    }
                    com.example.model.DatabaseInitializer.initializeUserSchemaSafe(userId)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AuthRepository", "Guest profile initialization skipped: ${e.message}")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (finalEx: Exception) {
            android.util.Log.e("AuthRepository", "Guest login failed", finalEx)
            throw finalEx
        }
    }

    fun isLoggedIn(): Boolean = auth.currentUser != null

    fun getCurrentUserId(): String = auth.currentUser?.uid ?: ""

    suspend fun deactivateAccount(userId: String) {
        if (userId.isEmpty()) return
        try {
            firestore.collection("users").document(userId).update(
                mapOf(
                    "isDeactivated" to true,
                    "status" to "offline",
                    "deactivatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: Exception) {
            android.util.Log.e("AuthRepository", "Error deactivating account", e)
        }
        try {
            auth.signOut()
        } catch (e: Exception) {
            // ignore
        }
    }

    suspend fun reactivateAccount(userId: String) {
        if (userId.isEmpty()) return
        try {
            firestore.collection("users").document(userId).update(
                mapOf(
                    "isDeactivated" to false,
                    "status" to "online",
                    "deactivatedAt" to null
                )
            ).await()
        } catch (e: Exception) {
            android.util.Log.e("AuthRepository", "Error reactivating account", e)
        }
    }

    suspend fun isAccountDeactivated(userId: String): Boolean {
        if (userId.isEmpty()) return false
        return try {
            val doc = firestore.collection("users").document(userId).get().await()
            doc.getBoolean("isDeactivated") ?: false
        } catch (e: Exception) {
            false
        }
    }
}
