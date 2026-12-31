package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.RepositoryManager
import com.example.model.SuggestedUser
import com.example.utils.SoundManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverPeopleScreen(
    onNavigateToProfile: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var suggestedUsers by remember { mutableStateOf<List<SuggestedUser>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }

    fun loadSuggestions() {
        scope.launch {
            try {
                val list = RepositoryManager.socialRepository.getModularRecommendations(limit = 40)
                suggestedUsers = list
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadSuggestions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Discover People",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        SoundManager.playClickSound()
                        onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val prefs = remember { context.getSharedPreferences("si_contacts_prefs", android.content.Context.MODE_PRIVATE) }
                    var contactsConnected by remember { mutableStateOf(prefs.getBoolean("contacts_connected", false)) }
                    var showContactsConsent by remember { mutableStateOf(false) }
                    var isSyncingContacts by remember { mutableStateOf(false) }

                    fun syncContactsHashed() {
                        if (isSyncingContacts) return
                        isSyncingContacts = true
                        scope.launch {
                            try {
                                val hashes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    val set = mutableSetOf<String>()
                                    val cursor = context.contentResolver.query(
                                        android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                        arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
                                        null,
                                        null,
                                        null
                                    )
                                    cursor?.use { c ->
                                        val idx = c.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER)
                                        while (c.moveToNext() && set.size < 300) {
                                            val raw = if (idx >= 0) c.getString(idx).orEmpty() else ""
                                            com.example.utils.ContactHashHelper.normalizeAndHashPhone(raw)?.let { set.add(it) }
                                        }
                                    }
                                    set.toList()
                                }
                                var matchedCount = 0
                                if (hashes.isNotEmpty()) {
                                    val matchedIds = mutableSetOf<String>()
                                    hashes.chunked(30).take(5).forEach { chunk ->
                                        try {
                                            val snap = RepositoryManager.firestore.collection("users")
                                                .whereIn("phoneHash", chunk)
                                                .get()
                                                .await()
                                            snap.documents.forEach { matchedIds.add(it.id) }
                                        } catch (_: Exception) {}
                                    }
                                    matchedCount = matchedIds.size
                                }
                                prefs.edit().putBoolean("contacts_connected", true).apply()
                                contactsConnected = true
                                android.widget.Toast.makeText(
                                    context,
                                    if (matchedCount > 0) "Contacts connected — $matchedCount matches found" else "Contacts connected — 0 matches found yet",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } catch (_: Exception) {
                                android.widget.Toast.makeText(context, "Could not read contacts", android.widget.Toast.LENGTH_SHORT).show()
                            } finally {
                                isSyncingContacts = false
                            }
                        }
                    }

                    val contactsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        if (granted) {
                            syncContactsHashed()
                        } else {
                            android.widget.Toast.makeText(context, "Contacts sync skipped", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    if (showContactsConsent) {
                        AlertDialog(
                            onDismissRequest = { showContactsConsent = false },
                            title = {
                                Text(
                                    if (contactsConnected) "Contacts connected" else "Connect contacts",
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            text = {
                                Text(
                                    if (contactsConnected) {
                                        "Contacts sync is enabled. Phone numbers are hashed on your device and never stored in plain text. You can disconnect anytime."
                                    } else {
                                        "Allow Social India to check hashed phone numbers from your contacts to find friends who already use the app. Raw phone numbers are never uploaded."
                                    },
                                    fontSize = 13.5.sp
                                )
                            },
                            confirmButton = {
                                if (contactsConnected) {
                                    Button(onClick = {
                                        showContactsConsent = false
                                        syncContactsHashed()
                                    }) {
                                        Text("Sync again")
                                    }
                                } else {
                                    Button(onClick = {
                                        showContactsConsent = false
                                        contactsPermLauncher.launch(android.Manifest.permission.READ_CONTACTS)
                                    }) {
                                        Text("Allow access")
                                    }
                                }
                            },
                            dismissButton = {
                                if (contactsConnected) {
                                    TextButton(onClick = {
                                        showContactsConsent = false
                                        prefs.edit().putBoolean("contacts_connected", false).apply()
                                        contactsConnected = false
                                        android.widget.Toast.makeText(context, "Contacts disconnected", android.widget.Toast.LENGTH_SHORT).show()
                                    }) {
                                        Text("Disconnect", color = MaterialTheme.colorScheme.error)
                                    }
                                } else {
                                    TextButton(onClick = { showContactsConsent = false }) {
                                        Text("Don't allow access")
                                    }
                                }
                            }
                        )
                    }
                    IconButton(onClick = { showContactsConsent = true }, enabled = !isSyncingContacts) {
                        Icon(
                            Icons.Default.Contacts,
                            contentDescription = "Connect Contacts",
                            tint = if (contactsConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(onClick = {
                        SoundManager.playClickSound()
                        isRefreshing = true
                        loadSuggestions()
                    }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        val discoverPullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            state = discoverPullState,
            indicator = {
                com.example.ui.components.SocialIndiaBrandPullToRefreshIndicator(
                    state = discoverPullState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            onRefresh = {
                isRefreshing = true
                loadSuggestions()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.TikTokOrbitLoadingSpinner()
                }
            } else if (suggestedUsers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.GroupAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No new suggestions right now",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "You're connected with all top creators! Pull down to refresh.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                isRefreshing = true
                                loadSuggestions()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Refresh People", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        Text(
                            text = "Suggested for you",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }

                    items(suggestedUsers, key = { it.user.id }) { item ->
                        DiscoverPeopleUserRow(
                            suggestedUser = item,
                            onNavigateToProfile = onNavigateToProfile,
                            onDismissUser = { userId ->
                                scope.launch {
                                    RepositoryManager.socialRepository.dismissSuggestion(userId)
                                    suggestedUsers = suggestedUsers.filter { it.user.id != userId }
                                }
                            }
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 80.dp, end = 16.dp)
                        )
                    }
                }
            }
        }
    }
}
