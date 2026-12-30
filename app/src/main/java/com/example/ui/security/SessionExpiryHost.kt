package com.example.ui.security

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.example.auth.MultiAccountManager
import com.example.security.AccountSecurityRepository
import com.example.security.LoginRiskEngine
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.tasks.await

/** Client sign-out for registered devices. A missing document or network error is not a revocation. */
@Composable
internal fun SessionExpiryHost() {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    var account by remember { mutableStateOf(auth.currentUser) }
    var expired by remember { mutableStateOf(false) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            account = it.currentUser
            if (it.currentUser != null) expired = false
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = account?.takeUnless { it.isAnonymous }
    if (user != null) {
        var authSeconds by remember(user.uid) { mutableLongStateOf(0L) }
        LaunchedEffect(user.uid) {
            try {
                val token = user.getIdToken(false).await()
                if (auth.currentUser?.uid == user.uid && token.authTimestamp > 0L) {
                    authSeconds = token.authTimestamp
                    AccountSecurityRepository.registerCurrentSession(context, user.uid, authSeconds)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: com.google.firebase.FirebaseException) {
                // Offline startup cannot establish session freshness.
            }
        }
        if (authSeconds > 0L) {
            DisposableEffect(user.uid, authSeconds) {
                val device = LoginRiskEngine.getDeviceId(context)
                val ref = FirebaseFirestore.getInstance().collection("users").document(user.uid)
                    .collection("security_sessions").document("sess_${device.take(8)}")
                val registration = ref.addSnapshotListener(MetadataChanges.INCLUDE) { doc, _ ->
                    if (doc == null || doc.metadata.isFromCache || doc.metadata.hasPendingWrites() ||
                        doc.getString("deviceId") != device || auth.currentUser?.uid != user.uid
                    ) return@addSnapshotListener
                    val revoked = doc.getTimestamp("revokedAt") ?: return@addSnapshotListener
                    if (revoked.seconds >= authSeconds) {
                        MultiAccountManager.logoutCurrentAccount(context)
                        expired = true
                    }
                }
                onDispose { registration.remove() }
            }
        }
    }
    if (expired) {
        AlertDialog(
            onDismissRequest = { expired = false },
            title = { Text("Error", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            text = {
                Text("You've been logged out of Social India. Please sign in again.",
                    color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            },
            confirmButton = {
                TextButton(onClick = { expired = false }, modifier = Modifier.fillMaxWidth()) { Text("OK") }
            }
        )
    }
}
