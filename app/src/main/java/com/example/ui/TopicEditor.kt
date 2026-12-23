package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.FeedTopics
import com.example.model.RepositoryManager
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
internal fun TopicEditor(uid: String, dismiss: () -> Unit) {
    var more by remember(uid) { mutableStateOf("") }
    var less by remember(uid) { mutableStateOf("") }
    var loaded by remember(uid) { mutableStateOf(false) }
    var saving by remember(uid) { mutableStateOf(false) }
    var failure by remember(uid) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ref = remember(uid) {
        if (uid.isBlank()) {
            null
        } else {
            RepositoryManager.firestore
                .collection("users")
                .document(uid)
                .collection("settings")
                .document("privacy")
        }
    }

    LaunchedEffect(uid) {
        try {
            if (ref != null) {
                val topics = FeedTopics.from(ref.get().await().data)
                more = topics.more.joinToString(", ")
                less = topics.less.joinToString(", ")
                loaded = true
            } else {
                failure = "Sign in to manage topics."
            }
        } catch (_: Exception) {
            failure = "Couldn\u2019t load topics. Check your connection and permissions."
        }
    }

    val preferred = FeedTopics.parse(more)
    val reduced = FeedTopics.parse(less)
    val overlap = preferred.intersect(reduced.toSet())
    val tooLong = listOf(more, less).any { raw ->
        val items = raw.split(',', '\n', '\uFF0C').filter { it.isNotBlank() }
        items.size > 20 || items.any { it.trim().length > 48 }
    }

    AlertDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            Button(
                onClick = {
                    if (uid == RepositoryManager.getCurrentUserId() && ref != null) {
                        saving = true
                        failure = ""
                        scope.launch {
                            try {
                                ref.set(
                                    mapOf(
                                        "moreTopics" to preferred,
                                        "lessTopics" to reduced
                                    ),
                                    SetOptions.merge()
                                ).await()
                                dismiss()
                            } catch (_: Exception) {
                                failure = "Couldn\u2019t save your topics."
                            } finally {
                                saving = false
                            }
                        }
                    } else {
                        failure = "Sign in again to save."
                    }
                },
                enabled = loaded && !saving && !tooLong && overlap.isEmpty()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(if (saving) "Close" else "Cancel")
            }
        },
        title = { Text("Your algorithm") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Reorder For You posts and Reels by words in captions, tags, music and places. Following stays unchanged.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (loaded) {
                    Text(
                        text = "Separate topics with commas. Up to 20 per list, 48 characters each.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = more,
                        onValueChange = { more = it },
                        label = { Text("Show more") },
                        enabled = !saving,
                        maxLines = 3
                    )
                    OutlinedTextField(
                        value = less,
                        onValueChange = { less = it },
                        label = { Text("Show less") },
                        enabled = !saving,
                        maxLines = 3
                    )
                    if (overlap.isNotEmpty()) {
                        Text(
                            text = "Choose one list for ${overlap.first()}",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (tooLong) {
                        Text(
                            text = "Shorten your topic list to save.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TextButton(
                        onClick = {
                            more = ""
                            less = ""
                        },
                        enabled = !saving
                    ) {
                        Text("Clear both lists")
                    }
                }
                if (failure.isNotEmpty()) {
                    Text(text = failure, color = MaterialTheme.colorScheme.error)
                }
                if ((!loaded && failure.isEmpty()) || saving) {
                    LinearProgressIndicator()
                }
            }
        }
    )
}
