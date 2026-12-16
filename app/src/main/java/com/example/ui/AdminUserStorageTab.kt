package com.example.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AdminDriveAccount
import com.example.model.RepositoryManager
import com.example.utils.AdminDriveStoragePoolManager
import com.example.utils.GoogleDriveOAuthHelper
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminUserStorageTab() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var accounts by remember { mutableStateOf<List<AdminDriveAccount>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showServerConfigDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AdminDriveAccount?>(null) }
    var realUploadedMediaCount by remember { mutableIntStateOf(0) }
    var isConnectingGoogle by remember { mutableStateOf(false) }

    val driveScope = remember { Scope("https://www.googleapis.com/auth/drive.file") }
    var pendingRecoveryEmail by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryDisplayName by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryRetryAction by remember { mutableStateOf<((String, String?, Boolean) -> Unit)?>(null) }

    fun refreshAccounts() {
        isLoading = true
        coroutineScope.launch {
            accounts = AdminDriveStoragePoolManager.getAllAccounts()
            isLoading = false
        }
    }

    val authRecoveryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val emailToRetry = pendingRecoveryEmail
        val nameToRetry = pendingRecoveryDisplayName
        val retryAction = pendingRecoveryRetryAction
        pendingRecoveryEmail = null
        pendingRecoveryDisplayName = null
        pendingRecoveryRetryAction = null
        if (res.resultCode == android.app.Activity.RESULT_OK && !emailToRetry.isNullOrBlank() && retryAction != null) {
            retryAction(emailToRetry, nameToRetry, true)
        } else {
            isConnectingGoogle = false
            if (res.resultCode == android.app.Activity.RESULT_OK) {
                refreshAccounts()
            }
        }
    }

    fun formatDisplayNameFromEmail(email: String): String {
        val localPart = email.substringBefore("@").trim()
        if (localPart.isEmpty()) return "Google Drive Node"
        val cleaned = localPart
            .replace(Regex("[0-9]+$"), "")
            .replace(".", " ")
            .replace("_", " ")
            .trim()
            .ifEmpty { localPart }
        return cleaned.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { it.uppercase() }
            }
            .ifEmpty { email }
    }

    var isConnectingBrowser by remember { mutableStateOf(false) }

    fun linkDriveViaBrowserOAuth(explicitClientId: String = "", explicitClientSecret: String = "") {
        val savedClient = GoogleDriveOAuthHelper.getDefaultOAuthAppClient(context)
        val poolClient = accounts.firstOrNull { it.clientId.isNotBlank() && it.clientSecret.isNotBlank() }
        val cid = explicitClientId.ifBlank { savedClient?.clientId ?: poolClient?.clientId.orEmpty() }.trim()
        val csec = explicitClientSecret.ifBlank { savedClient?.clientSecret ?: poolClient?.clientSecret.orEmpty() }.trim()
        if (cid.isBlank() || csec.isBlank()) {
            editingAccount = null
            showAddDialog = true
            Toast.makeText(
                context,
                "Paste a Google Cloud 'Desktop app' OAuth Client JSON (with GOCSPX- secret), then tap Browser OAuth!",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        coroutineScope.launch {
            isConnectingBrowser = true
            val res = GoogleDriveOAuthHelper.authorizeViaBrowserLoopback(context, cid, csec)
            if (!res.success || res.email.isBlank()) {
                isConnectingBrowser = false
                Toast.makeText(context, res.message.ifBlank { "Browser OAuth did not complete" }, Toast.LENGTH_LONG).show()
                return@launch
            }
            val cleanEmail = res.email.trim()
            val existing = accounts.firstOrNull { it.email.trim().equals(cleanEmail, ignoreCase = true) }
            val deterministicId = existing?.id?.takeIf { it.isNotBlank() }
                ?: ("drive_" + cleanEmail.lowercase().replace(Regex("[^a-z0-9]"), "_"))
            val newAcc = (existing ?: AdminDriveAccount()).copy(
                id = deterministicId,
                email = cleanEmail,
                displayName = res.displayName.ifBlank { formatDisplayNameFromEmail(cleanEmail) },
                clientId = cid,
                clientSecret = csec,
                refreshToken = res.refreshToken.ifBlank { existing?.refreshToken ?: res.accessToken },
                accessToken = res.accessToken,
                tokenExpiry = res.expiresAtMs,
                folderId = res.folderId.ifBlank { existing?.folderId.orEmpty() },
                totalStorageBytes = res.totalStorageBytes,
                usedStorageBytes = res.usedStorageBytes,
                priorityOrder = existing?.priorityOrder ?: (accounts.size + 1),
                isActive = true,
                isFull = res.usedStorageBytes >= (res.totalStorageBytes - 100L * 1024L * 1024L)
            )
            val saved = AdminDriveStoragePoolManager.linkOrUpdateAccount(newAcc)
            isConnectingBrowser = false
            if (saved) {
                Toast.makeText(context, "✅ ${res.message}", Toast.LENGTH_LONG).show()
                refreshAccounts()
            } else {
                Toast.makeText(context, "Failed saving Drive account to Firestore", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun linkSelectedGoogleAccount(
        email: String,
        explicitDisplayName: String? = null,
        idTokenFallback: String? = null,
        triedConsentFallback: Boolean = false
    ) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) return
        val existing = accounts.firstOrNull { it.email.trim().equals(cleanEmail, ignoreCase = true) }
        val displayName = explicitDisplayName?.takeIf { it.isNotBlank() }
            ?: existing?.displayName?.takeIf { it.isNotBlank() }
            ?: formatDisplayNameFromEmail(cleanEmail)

        coroutineScope.launch {
            isConnectingGoogle = true
            val accountObj = android.accounts.Account(cleanEmail, "com.google")
            var recoverableIntent: android.content.Intent? = null
            var lastAuthError: String? = null

            val scopesToTry = listOf(
                "oauth2:https://www.googleapis.com/auth/drive.file",
                "oauth2:https://www.googleapis.com/auth/drive"
            )
            var resolvedToken = ""
            for (scopeStr in scopesToTry) {
                try {
                    val tok = withContext(Dispatchers.IO) {
                        existing?.accessToken?.takeIf { it.isNotBlank() && !it.startsWith("pool_linked_") }?.let { stale ->
                            runCatching { GoogleAuthUtil.clearToken(context, stale) }
                        }
                        GoogleAuthUtil.getToken(context, accountObj, scopeStr)
                    }
                    if (!tok.isNullOrBlank() && !tok.startsWith("pool_linked_")) {
                        resolvedToken = tok
                        break
                    }
                } catch (e: com.google.android.gms.auth.UserRecoverableAuthException) {
                    if (recoverableIntent == null) recoverableIntent = e.intent
                    lastAuthError = e.message
                } catch (e: Throwable) {
                    lastAuthError = e.message
                }
            }

            // If Google Drive consent screen is needed, launch it and resume linking cleanly in authRecoveryLauncher!
            if (resolvedToken.isBlank() && recoverableIntent != null && !triedConsentFallback) {
                pendingRecoveryEmail = cleanEmail
                pendingRecoveryDisplayName = displayName
                pendingRecoveryRetryAction = { retryEmail, retryName, tried ->
                    linkSelectedGoogleAccount(
                        email = retryEmail,
                        explicitDisplayName = retryName,
                        idTokenFallback = idTokenFallback,
                        triedConsentFallback = tried
                    )
                }
                withContext(Dispatchers.Main) {
                    try {
                        authRecoveryLauncher.launch(recoverableIntent!!)
                    } catch (_: Throwable) {
                        isConnectingGoogle = false
                        pendingRecoveryEmail = null
                        Toast.makeText(context, "Could not open Google Drive permission dialog", Toast.LENGTH_SHORT).show()
                    }
                }
                return@launch
            }

            // If non-recoverable via AccountManager alone, try GoogleSignIn Drive consent once before giving up
            if (resolvedToken.isBlank() && !triedConsentFallback) {
                val gAccount = GoogleSignIn.getLastSignedInAccount(context)
                if (gAccount != null && gAccount.email.equals(cleanEmail, ignoreCase = true) && !GoogleSignIn.hasPermissions(gAccount, driveScope)) {
                    pendingRecoveryEmail = cleanEmail
                    pendingRecoveryDisplayName = displayName
                    pendingRecoveryRetryAction = { retryEmail, retryName, tried ->
                        linkSelectedGoogleAccount(
                            email = retryEmail,
                            explicitDisplayName = retryName,
                            idTokenFallback = idTokenFallback,
                            triedConsentFallback = tried
                        )
                    }
                    withContext(Dispatchers.Main) {
                        try {
                            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                .requestEmail()
                                .requestScopes(driveScope)
                                .build()
                            authRecoveryLauncher.launch(GoogleSignIn.getClient(context, gso).signInIntent)
                        } catch (_: Throwable) {
                            isConnectingGoogle = false
                            pendingRecoveryEmail = null
                        }
                    }
                    return@launch
                }
            }

            val token = resolvedToken.ifBlank {
                idTokenFallback?.takeIf { it.isNotBlank() && !it.startsWith("pool_linked_") }.orEmpty()
            }

            if (token.isBlank() || token.startsWith("pool_linked_")) {
                isConnectingGoogle = false
                val savedClient = GoogleDriveOAuthHelper.getDefaultOAuthAppClient(context)
                    ?: accounts.firstOrNull { it.clientId.isNotBlank() && it.clientSecret.isNotBlank() }?.let {
                        com.example.utils.ParsedOAuthClient(it.clientId, it.clientSecret)
                    }
                if (savedClient != null && savedClient.clientId.isNotBlank() && savedClient.clientSecret.isNotBlank()) {
                    Toast.makeText(context, "Opening Browser OAuth to link Drive without Play Services...", Toast.LENGTH_SHORT).show()
                    linkDriveViaBrowserOAuth(savedClient.clientId, savedClient.clientSecret)
                } else {
                    val detail = lastAuthError?.take(60)?.let { " ($it)" } ?: ""
                    Toast.makeText(
                        context,
                        "Play Services blocked$detail — use Browser OAuth or paste Client ID/Secret in Manual Form.",
                        Toast.LENGTH_LONG
                    ).show()
                    editingAccount = AdminDriveAccount(email = cleanEmail, displayName = displayName)
                    showAddDialog = true
                }
                return@launch
            }

            // Ensure dedicated publicly shared SocialIndia_App_Media folder on this Drive account
            val sharedFolderId = withContext(Dispatchers.IO) {
                com.example.utils.GoogleDrivePermissionRepairManager.ensureSharedAppMediaFolder(
                    token,
                    existing?.folderId
                )
            } ?: existing?.folderId.orEmpty()

            // Auto-fetch real Google Drive storage quota (5 TB, 2 TB, 100 GB, 15 GB)
            val quota = AdminDriveStoragePoolManager.fetchAccountStorageQuota(token)

            val realLimit = quota?.first ?: existing?.totalStorageBytes?.takeIf { it > 0L } ?: (15L * 1024 * 1024 * 1024)
            val realUsage = quota?.second ?: existing?.usedStorageBytes ?: 0L
            val isFull = realUsage >= (realLimit - 100L * 1024 * 1024)
            val deterministicId = existing?.id?.takeIf { it.isNotBlank() }
                ?: ("drive_" + cleanEmail.lowercase().replace(Regex("[^a-z0-9]"), "_"))

            val newAccount = AdminDriveAccount(
                id = deterministicId,
                email = cleanEmail,
                displayName = displayName,
                accessToken = token,
                refreshToken = token,
                folderId = sharedFolderId,
                totalStorageBytes = realLimit,
                usedStorageBytes = realUsage,
                priorityOrder = existing?.priorityOrder ?: (accounts.size + 1),
                isActive = true,
                isFull = isFull,
                uploadedFilesCount = existing?.uploadedFilesCount ?: 0
            )

            val success = AdminDriveStoragePoolManager.linkOrUpdateAccount(newAccount)
            if (success) {
                if (realUploadedMediaCount > 0) {
                    AdminDriveStoragePoolManager.syncPoolStatsWithExistingMedia(realUploadedMediaCount)
                }
                val limitGb = realLimit / (1024.0 * 1024.0 * 1024.0)
                val limitLabel = if (limitGb >= 1000) String.format("%.1f TB", limitGb / 1024.0) else "${limitGb.toInt()} GB"
                Toast.makeText(context, "✅ Google Drive Linked: $cleanEmail ($limitLabel Plan)", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Failed to save Drive account", Toast.LENGTH_SHORT).show()
            }
            isConnectingGoogle = false
            refreshAccounts()
        }
    }


    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isConnectingGoogle = false
        try {
            // 1. Check native Android AccountManager chooser result first (Zero SHA-1 / OAuth Error 10)
            val chosenEmail = result.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
            if (!chosenEmail.isNullOrBlank()) {
                linkSelectedGoogleAccount(email = chosenEmail)
                return@rememberLauncherForActivityResult
            }

            // 2. Fallback: Check GoogleSignIn intent result if returned
            val googleAccount = try {
                val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                task.getResult(ApiException::class.java)
            } catch (_: Throwable) {
                GoogleSignIn.getLastSignedInAccount(context)
            }

            if (googleAccount != null && !googleAccount.email.isNullOrBlank()) {
                linkSelectedGoogleAccount(
                    email = googleAccount.email!!,
                    explicitDisplayName = googleAccount.displayName,
                    idTokenFallback = googleAccount.idToken
                )
                return@rememberLauncherForActivityResult
            }

            // 3. If user explicitly cancelled the account chooser, do not show an error toast
            if (result.resultCode == android.app.Activity.RESULT_CANCELED) {
                return@rememberLauncherForActivityResult
            }
        } catch (e: Throwable) {
            Toast.makeText(context, "Could not select account: ${e.localizedMessage ?: "Try Manual Form"}", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchGoogleDriveSignIn() {
        isConnectingGoogle = true
        try {
            // Use Android's native 1-Tap Google Account Picker so choosing any device Google account
            // works immediately without failing on Play Services OAuth DEVELOPER_ERROR (10:).
            val chooseAccountIntent = android.accounts.AccountManager.newChooseAccountIntent(
                null,
                null,
                arrayOf("com.google"),
                null,
                null,
                null,
                null
            )
            googleSignInLauncher.launch(chooseAccountIntent)
        } catch (_: Throwable) {
            try {
                val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestEmail()
                    .requestScopes(driveScope)
                    .build()
                val signInClient = GoogleSignIn.getClient(context, gso)
                signInClient.signOut().addOnCompleteListener {
                    googleSignInLauncher.launch(signInClient.signInIntent)
                }
            } catch (_: Throwable) {
                isConnectingGoogle = false
                editingAccount = null
                showAddDialog = true
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val postsSnapshot = RepositoryManager.firestore.collection("posts").get().await()
            realUploadedMediaCount = postsSnapshot.size()
            if (realUploadedMediaCount > 0) {
                AdminDriveStoragePoolManager.syncPoolStatsWithExistingMedia(realUploadedMediaCount)
            }
        } catch (_: Exception) {}
        refreshAccounts()
    }

    val totalAccountsCount = accounts.size
    val activeAccountsCount = accounts.count { it.isActive && !it.isFull }
    val fullAccountsCount = accounts.count { it.isFull }
    val totalCapacityBytes = accounts.sumOf { if (it.totalStorageBytes > 0) it.totalStorageBytes else 15L * 1024 * 1024 * 1024 }
    val totalUsedBytes = accounts.sumOf { it.usedStorageBytes }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Overview Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4285F4).copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.CloudQueue,
                                    contentDescription = "Cloud Pool",
                                    tint = Color(0xFF4285F4),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Users Storage Store",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Admin Google Drive Pool (Direct 1-Tap Login)",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(onClick = { refreshAccounts() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Admin yahan seedha Google account login karega (1-tap). Koi form bharne ki zaroorat nahi! Normal users bina apna drive link kiye photos/videos upload karenge aur system inhi admin accounts me cascade karega.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Stats grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatPill(
                            title = "Total Uploads",
                            value = "$realUploadedMediaCount Media",
                            color = Color(0xFF9C27B0)
                        )
                        StatPill(
                            title = "Linked Drives",
                            value = "$totalAccountsCount / ${AdminDriveStoragePoolManager.MAX_POOL_ACCOUNTS}+",
                            color = Color(0xFF4285F4)
                        )
                        StatPill(
                            title = "Active Storage",
                            value = "$activeAccountsCount Active",
                            color = Color(0xFF34A853)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Storage Progress Bar
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Total Used: ${formatStorageBytes(totalUsedBytes)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Total Capacity: ${formatStorageBytes(totalCapacityBytes)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val progressFraction = if (totalCapacityBytes > 0) {
                            (totalUsedBytes.toDouble() / totalCapacityBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (progressFraction > 0.85f) Color(0xFFEA4335) else Color(0xFF4285F4)
                        )
                    }
                }
            }
        }

        // Action Buttons Row (Direct Google Sign-in)
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { launchGoogleDriveSignIn() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4285F4)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    if (isConnectingGoogle) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Connecting Google Drive...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Direct Google Login to Link Drive", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }

                Button(
                    onClick = { linkDriveViaBrowserOAuth() },
                    enabled = !isConnectingBrowser,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F9D58)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 11.dp)
                ) {
                    if (isConnectingBrowser) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Waiting for Browser Google Login...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    } else {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link via Browser OAuth (100+ Drives)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showServerConfigDialog = true }
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Server 5TB OAuth", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = {
                            editingAccount = null
                            showAddDialog = true
                        }
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Manual Form", fontSize = 12.sp)
                    }
                }
            }
        }

        // Accounts List Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Connected Drive Accounts (${accounts.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Priority Auto-Switch",
                    fontSize = 12.sp,
                    color = Color(0xFF34A853),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isLoading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (accounts.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No Drive Accounts Linked Yet", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Admin can link up to 100 Google Drive accounts here so users can upload photos/videos continuously without touching their own storage.",
                            fontSize = 12.sp,
                            color = Color.Gray,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(accounts) { account ->
                AdminDriveAccountCard(
                    account = account,
                    onToggleActive = {
                        coroutineScope.launch {
                            val updated = account.copy(isActive = !account.isActive)
                            AdminDriveStoragePoolManager.linkOrUpdateAccount(updated)
                            refreshAccounts()
                        }
                    },
                    onToggleFull = {
                        coroutineScope.launch {
                            val updated = account.copy(isFull = !account.isFull)
                            AdminDriveStoragePoolManager.linkOrUpdateAccount(updated)
                            refreshAccounts()
                        }
                    },
                    onEdit = {
                        editingAccount = account
                        showAddDialog = true
                    },
                    onRefreshToken = {
                        coroutineScope.launch {
                            if (account.clientId.isNotBlank() && account.refreshToken.isNotBlank() && !account.refreshToken.startsWith("ya29.")) {
                                val res = GoogleDriveOAuthHelper.testAndInspectConnection(
                                    clientId = account.clientId,
                                    clientSecret = account.clientSecret,
                                    refreshToken = account.refreshToken,
                                    accessToken = account.accessToken,
                                    folderId = account.folderId
                                )
                                if (res.success) {
                                    AdminDriveStoragePoolManager.linkOrUpdateAccount(
                                        account.copy(
                                            accessToken = res.accessToken,
                                            refreshToken = res.refreshToken.ifBlank { account.refreshToken },
                                            tokenExpiry = res.expiresAtMs,
                                            folderId = res.folderId.ifBlank { account.folderId },
                                            totalStorageBytes = res.totalStorageBytes,
                                            usedStorageBytes = res.usedStorageBytes
                                        )
                                    )
                                    Toast.makeText(context, "✅ ${res.message}", Toast.LENGTH_LONG).show()
                                    refreshAccounts()
                                } else {
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                linkSelectedGoogleAccount(
                                    email = account.email,
                                    explicitDisplayName = account.displayName
                                )
                            }
                        }
                    },
                    onTestConnection = {
                        coroutineScope.launch {
                            val defaultClient = GoogleDriveOAuthHelper.getDefaultOAuthAppClient(context)
                            val cid = account.clientId.ifBlank { defaultClient?.clientId.orEmpty() }
                            val csec = account.clientSecret.ifBlank { defaultClient?.clientSecret.orEmpty() }
                            val res = GoogleDriveOAuthHelper.testAndInspectConnection(
                                clientId = cid,
                                clientSecret = csec,
                                refreshToken = account.refreshToken,
                                accessToken = account.accessToken,
                                folderId = account.folderId
                            )
                            Toast.makeText(context, if (res.success) "✅ ${res.message}" else "❌ ${res.message}", Toast.LENGTH_LONG).show()
                            if (res.success) {
                                AdminDriveStoragePoolManager.linkOrUpdateAccount(
                                    account.copy(
                                        accessToken = res.accessToken,
                                        tokenExpiry = res.expiresAtMs,
                                        folderId = res.folderId.ifBlank { account.folderId },
                                        totalStorageBytes = res.totalStorageBytes,
                                        usedStorageBytes = res.usedStorageBytes
                                    )
                                )
                                refreshAccounts()
                            }
                        }
                    },
                    onDelete = {
                        coroutineScope.launch {
                            AdminDriveStoragePoolManager.removeAccount(account.id)
                            refreshAccounts()
                            Toast.makeText(context, "Account removed from pool", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
    }

    if (showAddDialog) {
        AddEditDriveAccountDialog(
            accountToEdit = editingAccount,
            onDismiss = {
                showAddDialog = false
                editingAccount = null
            },
            onSave = { newOrUpdated ->
                coroutineScope.launch {
                    val success = AdminDriveStoragePoolManager.linkOrUpdateAccount(newOrUpdated)
                    if (success) {
                        Toast.makeText(context, "Drive Account successfully saved to pool!", Toast.LENGTH_SHORT).show()
                        refreshAccounts()
                    } else {
                        Toast.makeText(context, "Error saving account", Toast.LENGTH_SHORT).show()
                    }
                    showAddDialog = false
                    editingAccount = null
                }
            }
        )
    }

    if (showServerConfigDialog) {
        ServerDriveOAuthConfigDialog(
            onDismiss = { showServerConfigDialog = false },
            onSave = { clientId, clientSecret, refreshToken, folderId ->
                coroutineScope.launch {
                    val result = com.example.repository.ServerDriveUploadClient.saveAdminDriveOAuthConfig(
                        clientId = clientId,
                        clientSecret = clientSecret,
                        refreshToken = refreshToken,
                        folderId = folderId
                    )
                    val folder = result.getOrNull()?.optString("folderId").orEmpty()
                    if (result.isSuccess && folder.isNotBlank()) {
                        Toast.makeText(
                            context,
                            "✅ Server Drive configured! Shared folder: $folder",
                            Toast.LENGTH_LONG
                        ).show()
                        showServerConfigDialog = false
                    } else {
                        val err = result.exceptionOrNull()?.message ?: "Failed to verify OAuth credentials on server"
                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun ServerDriveOAuthConfigDialog(
    onDismiss: () -> Unit,
    onSave: (clientId: String, clientSecret: String, refreshToken: String, folderId: String) -> Unit
) {
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }
    var refreshToken by remember { mutableStateOf("") }
    var folderId by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server 5 TB Drive OAuth (Secure)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Stored only in admin_secrets on Cloud Functions — never exposed to user apps. Creates public folder SocialIndia_App_Media.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("OAuth Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clientSecret,
                    onValueChange = { clientSecret = it },
                    label = { Text("OAuth Client Secret") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = refreshToken,
                    onValueChange = { refreshToken = it },
                    label = { Text("OAuth Refresh Token (1//...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = folderId,
                    onValueChange = { folderId = it },
                    label = { Text("Shared Folder ID (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(clientId.trim(), clientSecret.trim(), refreshToken.trim(), folderId.trim()) },
                enabled = clientId.isNotBlank() && clientSecret.isNotBlank() && refreshToken.isNotBlank()
            ) {
                Text("Verify & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StatPill(title: String, value: String, color: Color) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(text = title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

fun formatStorageBytes(bytes: Long): String {
    val tb = bytes / (1024.0 * 1024.0 * 1024.0 * 1024.0)
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        tb >= 1.0 -> String.format("%.2f TB", tb)
        gb >= 1.0 -> String.format("%.2f GB", gb)
        else -> String.format("%.1f MB", mb)
    }
}

@Composable
fun AdminDriveAccountCard(
    account: AdminDriveAccount,
    onToggleActive: () -> Unit,
    onToggleFull: () -> Unit,
    onEdit: () -> Unit,
    onRefreshToken: () -> Unit = {},
    onTestConnection: () -> Unit = {},
    onDelete: () -> Unit
) {
    val fraction = if (account.totalStorageBytes > 0) {
        (account.usedStorageBytes.toDouble() / account.totalStorageBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    } else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (!account.isActive) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
            } else if (account.isFull) {
                Color(0xFFEA4335).copy(alpha = 0.08f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (account.isFull) Color(0xFFEA4335).copy(alpha = 0.2f)
                                else if (!account.isActive) Color.Gray.copy(alpha = 0.2f)
                                else Color(0xFF34A853).copy(alpha = 0.2f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (account.isFull) Icons.Default.Warning else Icons.Default.Cloud,
                            contentDescription = null,
                            tint = if (account.isFull) Color(0xFFEA4335) else if (!account.isActive) Color.Gray else Color(0xFF34A853),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = account.displayName.ifEmpty { "Drive Account" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = account.email,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Status Badge
                AssistChip(
                    onClick = onToggleFull,
                    label = {
                        Text(
                            text = if (account.isFull) "FULL (Auto Rollover)" else if (!account.isActive) "INACTIVE" else "ACTIVE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        labelColor = if (account.isFull) Color(0xFFEA4335) else if (!account.isActive) Color.Gray else Color(0xFF34A853)
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Storage Details
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatStorageBytes(account.usedStorageBytes)} of ${formatStorageBytes(account.totalStorageBytes)} used",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (fraction > 0.85f) Color(0xFFEA4335) else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${account.uploadedFilesCount} files uploaded",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (account.isFull || fraction > 0.85f) Color(0xFFEA4335) else Color(0xFF4285F4)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = account.isActive,
                        onCheckedChange = { onToggleActive() },
                        modifier = Modifier.scale(0.8f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (account.isActive) "Enabled" else "Disabled",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row {
                    IconButton(onClick = onTestConnection) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Test Drive Connection", tint = Color(0xFF0F9D58), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onRefreshToken) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Drive Token", tint = Color(0xFF4285F4), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEA4335), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private fun Modifier.scale(scale: Float): Modifier = this.then(
    Modifier.size((48 * scale).dp, (24 * scale).dp)
)

@Composable
fun AddEditDriveAccountDialog(
    accountToEdit: AdminDriveAccount?,
    onDismiss: () -> Unit,
    onSave: (AdminDriveAccount) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedDefaultClient = remember { GoogleDriveOAuthHelper.getDefaultOAuthAppClient(context) }

    var oauthJsonInput by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(accountToEdit?.email ?: "") }
    var displayName by remember { mutableStateOf(accountToEdit?.displayName ?: "") }
    var clientId by remember {
        mutableStateOf(accountToEdit?.clientId?.ifBlank { savedDefaultClient?.clientId.orEmpty() } ?: savedDefaultClient?.clientId.orEmpty())
    }
    var clientSecret by remember {
        mutableStateOf(accountToEdit?.clientSecret?.ifBlank { savedDefaultClient?.clientSecret.orEmpty() } ?: savedDefaultClient?.clientSecret.orEmpty())
    }
    var tokenOrRefreshInput by remember {
        mutableStateOf(
            accountToEdit?.refreshToken?.takeIf { it.isNotBlank() && !it.startsWith("pool_linked_") }
                ?: accountToEdit?.accessToken.orEmpty()
        )
    }
    var verifiedAccessToken by remember { mutableStateOf(accountToEdit?.accessToken ?: "") }
    var verifiedExpiryMs by remember { mutableStateOf(accountToEdit?.tokenExpiry ?: 0L) }
    var detectedUsedBytes by remember { mutableStateOf(accountToEdit?.usedStorageBytes ?: 0L) }
    var detectedTotalBytes by remember { mutableStateOf(accountToEdit?.totalStorageBytes ?: 0L) }
    var folderId by remember { mutableStateOf(accountToEdit?.folderId ?: "") }
    var priorityText by remember { mutableStateOf((accountToEdit?.priorityOrder ?: 1).toString()) }
    var isTestingOrConnecting by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var selectedPlanIndex by remember {
        val currentBytes = accountToEdit?.totalStorageBytes ?: (15L * 1024 * 1024 * 1024)
        val gb = currentBytes / (1024L * 1024 * 1024)
        mutableIntStateOf(
            when {
                gb >= 4000L -> 3
                gb >= 1800L -> 2
                gb >= 90L -> 1
                else -> 0
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (accountToEdit != null) "Edit Admin Drive Account" else "Link Admin Drive Account",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Add up to 100 Google Drive accounts. Paste your Cloud OAuth JSON once to connect multiple accounts via Browser OAuth, or enter Client ID, Secret & Refresh Token manually and Test.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = oauthJsonInput,
                    onValueChange = { raw ->
                        oauthJsonInput = raw
                        val parsed = GoogleDriveOAuthHelper.parseGoogleOAuthClientJson(raw)
                        if (parsed != null) {
                            clientId = parsed.clientId
                            if (parsed.clientSecret.isNotBlank()) {
                                clientSecret = parsed.clientSecret
                                GoogleDriveOAuthHelper.saveDefaultOAuthAppClient(context, parsed.clientId, parsed.clientSecret)
                                statusText = true to "OAuth Client ID + Secret loaded! Tap Browser OAuth or Test."
                            } else {
                                statusText = false to "Android OAuth JSON loaded (no client_secret). For Browser OAuth, create a 'Desktop app' OAuth Client ID in Google Cloud Console; for 1-Tap Login, update google-services.json in Firebase project socialindia-2cdf0."
                            }
                        }
                    },
                    label = { Text("Optional: Paste Google Cloud OAuth JSON") },
                    placeholder = { Text("{\"installed\":{\"client_id\":\"...\",\"client_secret\":\"...\"}}") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )

                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("OAuth Client ID") },
                    placeholder = { Text("123456-abc.apps.googleusercontent.com") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = clientSecret,
                    onValueChange = { clientSecret = it },
                    label = { Text("OAuth Client Secret") },
                    placeholder = { Text("GOCSPX-...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = tokenOrRefreshInput,
                    onValueChange = { tokenOrRefreshInput = it },
                    label = { Text("Refresh Token (1//...) or Access Token") },
                    placeholder = { Text("1//0g... or use Browser OAuth below") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !isTestingOrConnecting && clientId.isNotBlank(),
                        onClick = {
                            isTestingOrConnecting = true
                            statusText = null
                            scope.launch {
                                val res = GoogleDriveOAuthHelper.authorizeViaBrowserLoopback(
                                    context = context,
                                    clientId = clientId,
                                    clientSecret = clientSecret
                                )
                                isTestingOrConnecting = false
                                if (res.success) {
                                    if (res.email.isNotBlank()) email = res.email
                                    if (displayName.isBlank() && res.displayName.isNotBlank()) displayName = res.displayName
                                    if (res.refreshToken.isNotBlank()) tokenOrRefreshInput = res.refreshToken
                                    verifiedAccessToken = res.accessToken
                                    verifiedExpiryMs = res.expiresAtMs
                                    if (res.folderId.isNotBlank()) folderId = res.folderId
                                    detectedTotalBytes = res.totalStorageBytes
                                    detectedUsedBytes = res.usedStorageBytes
                                    val gb = res.totalStorageBytes / (1024L * 1024 * 1024)
                                    selectedPlanIndex = when {
                                        gb >= 4000L -> 3
                                        gb >= 1800L -> 2
                                        gb >= 90L -> 1
                                        else -> 0
                                    }
                                    statusText = true to "✅ ${res.message}"
                                } else {
                                    statusText = false to "❌ ${res.message}"
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F9D58)),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Text(if (isTestingOrConnecting) "Wait..." else "Browser OAuth", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        enabled = !isTestingOrConnecting && (tokenOrRefreshInput.isNotBlank() || verifiedAccessToken.isNotBlank()),
                        onClick = {
                            isTestingOrConnecting = true
                            scope.launch {
                                if (clientId.isNotBlank()) {
                                    GoogleDriveOAuthHelper.saveDefaultOAuthAppClient(context, clientId, clientSecret)
                                }
                                val res = GoogleDriveOAuthHelper.testAndInspectConnection(
                                    clientId = clientId,
                                    clientSecret = clientSecret,
                                    refreshToken = tokenOrRefreshInput,
                                    accessToken = verifiedAccessToken,
                                    folderId = folderId
                                )
                                isTestingOrConnecting = false
                                if (res.success) {
                                    if (res.email.isNotBlank()) email = res.email
                                    if (displayName.isBlank() && res.displayName.isNotBlank()) displayName = res.displayName
                                    verifiedAccessToken = res.accessToken
                                    verifiedExpiryMs = res.expiresAtMs
                                    if (res.folderId.isNotBlank()) folderId = res.folderId
                                    detectedTotalBytes = res.totalStorageBytes
                                    detectedUsedBytes = res.usedStorageBytes
                                    val gb = res.totalStorageBytes / (1024L * 1024 * 1024)
                                    selectedPlanIndex = when {
                                        gb >= 4000L -> 3
                                        gb >= 1800L -> 2
                                        gb >= 90L -> 1
                                        else -> 0
                                    }
                                    statusText = true to "✅ ${res.message}"
                                } else {
                                    statusText = false to "❌ ${res.message}"
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Text("Test Connection", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                statusText?.let { (ok, msg) ->
                    if (msg.isNotBlank()) {
                        Text(
                            text = msg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (ok) Color(0xFF0F9D58) else Color(0xFFEA4335)
                        )
                    }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Google Drive Email *") },
                    placeholder = { Text("admin1.drive@gmail.com") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Account Label / Name") },
                    placeholder = { Text("Admin Storage Node 1") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = folderId,
                    onValueChange = { folderId = it },
                    label = { Text("Optional Google Drive Folder ID") },
                    placeholder = { Text("Auto-created if empty") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = priorityText,
                    onValueChange = { priorityText = it },
                    label = { Text("Priority Order (1 = First, 2 = Next)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text("Storage Plan Capacity:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val plans = listOf("15 GB", "100 GB", "2 TB", "5 TB")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    plans.forEachIndexed { idx, plan ->
                        FilterChip(
                            selected = selectedPlanIndex == idx,
                            onClick = {
                                selectedPlanIndex = idx
                                detectedTotalBytes = 0L
                            },
                            label = { Text(plan, fontSize = 10.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanEmail = email.trim()
                    if (cleanEmail.isBlank()) return@Button
                    if (clientId.isNotBlank()) {
                        GoogleDriveOAuthHelper.saveDefaultOAuthAppClient(context, clientId, clientSecret)
                    }
                    val prio = priorityText.toIntOrNull() ?: 1
                    val planTotalBytes = when (selectedPlanIndex) {
                        1 -> 100L * 1024 * 1024 * 1024
                        2 -> 2048L * 1024 * 1024 * 1024
                        3 -> 5120L * 1024 * 1024 * 1024
                        else -> 15L * 1024 * 1024 * 1024
                    }
                    val finalTotalBytes = if (detectedTotalBytes > 0L) detectedTotalBytes else planTotalBytes
                    val cleanToken = tokenOrRefreshInput.trim()
                    val accessToSave = verifiedAccessToken.ifBlank {
                        if (cleanToken.startsWith("ya29.")) cleanToken else accountToEdit?.accessToken.orEmpty()
                    }
                    val account = (accountToEdit ?: AdminDriveAccount()).copy(
                        email = cleanEmail,
                        displayName = displayName.trim().ifEmpty { cleanEmail },
                        clientId = clientId.trim(),
                        clientSecret = clientSecret.trim(),
                        refreshToken = cleanToken.ifBlank { accountToEdit?.refreshToken.orEmpty() },
                        accessToken = accessToSave,
                        tokenExpiry = verifiedExpiryMs,
                        folderId = folderId.trim(),
                        totalStorageBytes = finalTotalBytes,
                        usedStorageBytes = detectedUsedBytes,
                        priorityOrder = prio,
                        isActive = true,
                        isFull = detectedUsedBytes >= (finalTotalBytes - 100L * 1024L * 1024L)
                    )
                    onSave(account)
                },
                enabled = email.isNotBlank() && !isTestingOrConnecting
            ) {
                Text("Save to Pool")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
