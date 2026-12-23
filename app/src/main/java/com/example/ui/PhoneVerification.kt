package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

internal fun validInternationalNumber(text: String): Boolean =
    Regex("^\\+[1-9][0-9]{7,14}$").matches(text)

internal fun validVerificationCode(text: String): Boolean =
    text.length == 6 && text.all { it in '0'..'9' }

private tailrec fun Context.findPhoneActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findPhoneActivity()
    else -> null
}

@Composable
internal fun PhoneVerificationRow(user: FirebaseUser) {
    val uid = user.uid
    var linked by remember(uid) { mutableStateOf(!user.phoneNumber.isNullOrBlank()) }
    var open by remember(uid) { mutableStateOf(false) }

    SettingsActionRow(
        icon = Icons.Outlined.Phone,
        title = "Phone verification",
        subtitle = if (linked) "Verified" else "Link your number by SMS",
        onClick = { open = true }
    )

    if (!open) return

    if (linked) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text("Done")
                }
            },
            title = { Text("Phone verified") },
            text = { Text("This account has a verified phone number.") }
        )
        return
    }

    val activity = LocalContext.current.findPhoneActivity()
    val scope = rememberCoroutineScope()
    val auth = FirebaseAuth.getInstance()
    var number by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }

    DisposableEffect(uid) {
        onDispose { generation++ }
    }

    fun link(credential: PhoneAuthCredential) {
        if (linking) return
        if (auth.currentUser?.uid != uid) return
        linking = true
        feedback = null
        scope.launch {
            try {
                val result = user.linkWithCredential(credential).await()
                linked = result.user?.uid == uid && !result.user?.phoneNumber.isNullOrBlank()
                if (!linked) {
                    feedback = "Verification could not be confirmed."
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: FirebaseAuthUserCollisionException) {
                feedback = "This phone number cannot be linked to this account."
            } catch (_: Exception) {
                feedback = "Couldn\u2019t link this number. Check the code or request a new one."
            } finally {
                linking = false
                busy = false
                code = ""
            }
        }
    }

    fun send() {
        val hostActivity = activity ?: return
        if (auth.currentUser?.uid != uid || busy || linking) return
        busy = true
        feedback = null
        generation++
        val attempt = generation
        try {
            PhoneAuthProvider.verifyPhoneNumber(
                PhoneAuthOptions.newBuilder(auth)
                    .setActivity(hostActivity)
                    .setPhoneNumber(number)
                    .setTimeout(60L, TimeUnit.SECONDS)
                    .setCallbacks(object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                        override fun onCodeSent(
                            id: String,
                            token: PhoneAuthProvider.ForceResendingToken
                        ) {
                            if (attempt != generation) return
                            request = id
                            busy = false
                        }

                        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                            if (attempt == generation) {
                                link(credential)
                            }
                        }

                        override fun onVerificationFailed(error: FirebaseException) {
                            if (attempt != generation) return
                            busy = false
                            feedback = "Couldn\u2019t send SMS. Check the number or try later."
                        }
                    })
                    .build()
            )
        } catch (_: Exception) {
            busy = false
            feedback = "Phone verification is unavailable."
        }
    }

    AlertDialog(
        onDismissRequest = { if (!linking) open = false },
        confirmButton = {
            val id = request
            if (id == null) {
                TextButton(
                    onClick = { send() },
                    enabled = !busy && !linking && activity != null && validInternationalNumber(number)
                ) {
                    Text("Send SMS")
                }
            } else {
                TextButton(
                    onClick = { link(PhoneAuthProvider.getCredential(id, code)) },
                    enabled = !linking && validVerificationCode(code)
                ) {
                    Text("Verify and link")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { open = false }, enabled = !linking) {
                Text("Cancel")
            }
        },
        title = { Text("Verify phone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (request == null) {
                    Text("Enter your number with country code. Firebase may verify it automatically or send an SMS. Carrier rates may apply.")
                    OutlinedTextField(
                        value = number,
                        onValueChange = { input ->
                            number = input.filter { it == '+' || it in '0'..'9' }.take(16)
                        },
                        label = { Text("Phone with + and country code") },
                        enabled = !busy && !linking,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { input ->
                            code = input.filter { it in '0'..'9' }.take(6)
                        },
                        label = { Text("6-digit SMS code") },
                        enabled = !linking,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    TextButton(
                        onClick = {
                            generation++
                            request = null
                            code = ""
                            feedback = null
                        },
                        enabled = !linking
                    ) {
                        Text("Change number or retry")
                    }
                }
                if (busy || linking) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                feedback?.let { message ->
                    Text(text = message, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}
