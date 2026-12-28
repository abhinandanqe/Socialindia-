package com.example.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

// Local UI restriction only. No remote switch or connection to Studio support.
internal object PublicAccess {
    val transactionsPaused: Boolean get() = true
}

@Composable
internal fun PausedTransactions(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Transactions paused") },
        text = {
            Text("Payments, paid gifts, rewards and withdrawals are unavailable in this version. Your existing records are unchanged.")
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
