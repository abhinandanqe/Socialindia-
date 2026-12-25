package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.RepositoryManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

interface EmailVerification {
    val verified: Boolean
    suspend fun send()
    suspend fun refresh(): Boolean
}

class FirebaseEmail(private val uid: String) : EmailVerification {
    private fun user(): FirebaseUser {
        return FirebaseAuth.getInstance().currentUser
            ?.takeIf { it.uid == uid }
            ?: error("Required value was null.")
    }

    override val verified: Boolean
        get() = FirebaseAuth.getInstance().currentUser
            ?.takeIf { it.uid == uid }
            ?.isEmailVerified == true

    override suspend fun send() {
        user().sendEmailVerification().await()
    }

    override suspend fun refresh(): Boolean {
        user().reload().await()
        if (verified) {
            user().getIdToken(true).await()
        }
        return verified
    }
}

@Composable
fun EmailVerificationRow(client: EmailVerification) {
    var open by remember(client) { mutableStateOf(false) }
    var verified by remember(client) { mutableStateOf(client.verified) }
    var busy by remember(client) { mutableStateOf(false) }
    var sent by remember(client) { mutableStateOf(false) }
    var error by remember(client) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun runCheck(send: Boolean) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                if (send) {
                    client.send()
                    sent = true
                } else {
                    verified = client.refresh()
                    if (!verified) {
                        error = "Verification pending. Open the link in your email first."
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = "Couldn’t reach Firebase. Check your connection and try again later."
            } finally {
                busy = false
            }
        }
    }

    SettingsActionRow(
        icon = Icons.Outlined.Email,
        title = "Email verification",
        subtitle = if (verified) "Verified" else "Verify your sign-in email",
        onClick = { open = true }
    )

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Email verification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            verified -> "Your sign-in email is verified."
                            sent -> "Open the link we sent to your sign-in email, then check again."
                            else -> "Send a verification link to the email you use to sign in."
                        }
                    )
                    if (busy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    error?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error)
                    }
                    if (!verified) {
                        TextButton(onClick = { runCheck(false) }, enabled = !busy) {
                            Text("Check verification")
                        }
                    }
                }
            },
            dismissButton = {
                if (!verified) {
                    TextButton(onClick = { runCheck(true) }, enabled = !busy) {
                        Text(if (sent) "Resend link" else "Send link")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun AccountActions(uid: String) {
    val user = FirebaseAuth.getInstance().currentUser
    if (uid.isBlank() || user == null || user.uid != uid || user.isAnonymous) return

    var open by remember(uid) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!user.email.isNullOrBlank()) {
            val firebaseEmail = remember(user) { FirebaseEmail(uid) }
            EmailVerificationRow(firebaseEmail)
        }
        PhoneVerificationRow(user)

        SettingsActionRow(
            icon = Icons.Outlined.Group,
            title = "Follow requests",
            subtitle = "Review requests to follow your account",
            onClick = { open = true }
        )
    }
    if (open) {
        FollowRequests(uid = uid, close = { open = false })
    }
}

@Composable
private fun FollowRequests(uid: String, close: () -> Unit) {
    var requests by remember(uid) { mutableStateOf<List<String>?>(null) }
    var failure by remember(uid) { mutableStateOf<String?>(null) }
    var pending by remember(uid) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val users: CollectionReference = RepositoryManager.firestore.collection("users")

    DisposableEffect(uid) {
        val listener = users.document(uid).collection("followRequests")
            .limit(50L)
            .addSnapshotListener { data, err ->
                if (err != null) {
                    failure = "Couldn’t load requests. Reopen to retry."
                }
                requests = data?.documents
                    ?.filter { it.getString("status") == "PENDING" }
                    ?.map { it.id }
                    ?: emptyList()
            }
        onDispose { listener.remove() }
    }

    fun respond(id: String, accept: Boolean) {
        if (pending != null) return
        pending = id
        failure = null
        scope.launch {
            try {
                if (RepositoryManager.getCurrentUserId() != uid) {
                    error("Account mismatch")
                }
                if (accept) {
                    RepositoryManager.socialRepository.followUser(id, uid)
                }
                RepositoryManager.socialRepository.cancelFollowRequest(id, uid)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failure = "Couldn’t update this request. Try again."
            } finally {
                pending = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Follow requests") },
        text = {
            Column {
                failure?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error)
                }
                when {
                    requests == null -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    requests!!.isEmpty() && failure == null -> Text("No pending requests")
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(requests ?: emptyList(), key = { it }) { id ->
                        val name by produceState<String?>(initialValue = null, id) {
                            value = try {
                                users.document(id).get().await()
                                    .getString("username")
                                    ?.takeUnless { it.isBlank() }
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                null
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = name?.let { "@$it" } ?: id,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { respond(id, true) },
                                    enabled = pending == null && name != null
                                ) {
                                    Text("Accept")
                                }
                                TextButton(
                                    onClick = { respond(id, false) },
                                    enabled = pending == null
                                ) {
                                    Text("Decline")
                                }
                            }
                            if (pending == id) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = close) {
                Text("Close")
            }
        }
    )
}
