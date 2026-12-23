package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.model.Presence
import com.example.model.RepositoryManager
import com.example.model.SavedPostItem
import com.google.firebase.firestore.SetOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal fun inviteCode(value: String): String? {
    val clean = value.trim()
        .removePrefix("socialindia://invite/")
        .removePrefix("https://socialindia.app/invite/")
        .trim()
    return clean.takeIf { it.length in 4..64 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' } }
}

internal fun inviteBitmap(code: String): Bitmap {
    val size = 512
    val matrix = QRCodeWriter().encode("socialindia://invite/$code", BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

internal fun readInvite(b: Bitmap): String? {
    val width = b.width
    val height = b.height
    val pixels = IntArray(width * height)
    b.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    return runCatching {
        val decoded = QRCodeReader().decode(bitmap).text
        inviteCode(decoded)
    }.getOrNull()
}

@Composable
fun GroupInvite(group: String) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var open by remember(group) { mutableStateOf(false) }
    var code by remember(group) { mutableStateOf("") }
    val (busy, run) = rememberAction()

    TextButton(onClick = { open = true }) {
        Text("Invite QR & link")
    }

    if (!open) return

    ToolWindow(title = "Group invite", onDismiss = { open = false }) {
        if (code.isBlank()) {
            Text("Generate an invite code so friends can join with the QR code or link.")
            Button(
                onClick = {
                    run {
                        val res = service151("invite", "group" to group)
                        code = res["code"] as? String ?: ""
                    }
                },
                enabled = !busy
            ) {
                Text("Create invite")
            }
        } else {
            val bmp = remember(code) { inviteBitmap(code) }
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Group invite QR code",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .padding(8.dp)
            )
            Text("Code: $code", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString("socialindia://invite/$code"))
                        ctx.notice("Invite link copied")
                    }
                ) {
                    Text("Copy link")
                }
                TextButton(
                    onClick = {
                        run {
                            service151("revoke", "code" to code)
                            code = ""
                        }
                    },
                    enabled = !busy
                ) {
                    Text("Revoke")
                }
            }
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun RedeemInvite(close: () -> Unit) {
    val ctx = LocalContext.current
    var value by remember { mutableStateOf("") }
    val (busy, run) = rememberAction()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            run {
                val found = withContext(Dispatchers.Default) {
                    val bmp = boundedImage(ctx, uri)
                    readInvite(bmp)
                }
                if (found != null) {
                    value = found
                } else {
                    ctx.notice("No Social India invite found")
                }
            }
        }
    }

    ToolWindow(title = "Join group by invite", onDismiss = close) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text("Invite code or link") },
            modifier = Modifier.fillMaxWidth()
        )
        TextButton(
            onClick = { picker.launch("image/*") },
            enabled = !busy
        ) {
            Text("Scan QR from gallery")
        }
        Button(
            onClick = {
                val clean = inviteCode(value)
                if (clean == null) {
                    ctx.notice("Enter a valid invite code")
                    return@Button
                }
                run {
                    service151("join", "code" to clean)
                    ctx.notice("Joined group")
                    close()
                }
            },
            enabled = !busy && value.isNotBlank()
        ) {
            Text("Join group")
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun SharedCollectionPicker(
    saved: List<SavedPostItem>,
    onOpen: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var peer by remember { mutableStateOf("") }
    var boardId by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<Map<*, *>>>(emptyList()) }
    val (busy, run) = rememberAction()

    suspend fun reload() {
        entries = rows(service151("boards"))
    }

    TextButton(onClick = { open = true }) {
        Text("Shared collections")
    }

    if (!open) return

    LaunchedEffect(open) {
        run { reload() }
    }

    ToolWindow(title = "Shared collections", onDismiss = { open = false }) {
        if (boardId.isBlank()) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(40) },
                label = { Text("Collection title") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = peer,
                onValueChange = { peer = it.take(40) },
                label = { Text("Collaborator @username (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    run {
                        service151(
                            "createBoard",
                            "title" to title.trim(),
                            "username" to peer.trim().removePrefix("@")
                        )
                        title = ""
                        peer = ""
                        reload()
                    }
                },
                enabled = !busy && title.isNotBlank()
            ) {
                Text("Create board")
            }
            if (entries.isEmpty() && !busy) {
                TextButton(onClick = { run { reload() } }) {
                    Text("Refresh boards")
                }
            }
            entries.forEach { board ->
                val id = board["id"]?.toString() ?: return@forEach
                val boardTitle = board["title"]?.toString() ?: "Untitled"
                Text(
                    text = boardTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { boardId = id }
                        .padding(vertical = 8.dp)
                )
            }
        } else {
            val current = entries.firstOrNull { it["id"]?.toString() == boardId }
            val postIds = (current?.get("posts") as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { boardId = "" }) {
                    Text("All boards")
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        run {
                            service151("leaveBoard", "id" to boardId)
                            boardId = ""
                            reload()
                        }
                    },
                    enabled = !busy
                ) {
                    Text("Leave")
                }
            }
            postIds.forEach { postId ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = postId,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpen(postId) }
                    )
                    TextButton(
                        onClick = {
                            run {
                                service151("boardRemove", "id" to boardId, "post" to postId)
                                reload()
                            }
                        },
                        enabled = !busy
                    ) {
                        Text("Remove")
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Add from saved", style = MaterialTheme.typography.titleSmall)
            saved.filterNot { postIds.contains(it.postId) }.take(20).forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.caption.ifBlank { item.postId },
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    TextButton(
                        onClick = {
                            run {
                                service151("boardAdd", "id" to boardId, "post" to item.postId)
                                reload()
                            }
                        },
                        enabled = !busy
                    ) {
                        Text("Add")
                    }
                }
            }
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

internal fun safetyPreferences(): Map<String, Any> = mapOf(
    "isPrivate" to true,
    "allowMessagesFrom" to "FOLLOWING",
    "storySharingEnabled" to false,
    "locationMapEnabled" to false,
    "sensitiveContentLevel" to "LESS",
    "hideOffensiveComments" to true,
    "dailyLimitMinutes" to 60
)

@Composable
fun FamilyControls(uid: String, close: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<Map<*, *>>>(emptyList()) }
    var confirmed by remember { mutableStateOf(false) }
    val (busy, run) = rememberAction()

    suspend fun reload() {
        rows = rows(service151("family"))
    }

    LaunchedEffect(uid) {
        run { reload() }
    }

    ToolWindow(title = "Family supervision & defaults", onDismiss = close) {
        Text("Apply safer account defaults on this account or link a guardian for supervision invites.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
            Text("Enable conservative privacy & limit defaults", modifier = Modifier.weight(1f))
        }
        Button(
            onClick = {
                run {
                    check(!uid.isBlank() && RepositoryManager.getCurrentUserId() == uid)
                    val db = RepositoryManager.firestore
                    val userDoc = db.collection("users").document(uid)
                    val batch = db.batch()
                    batch.update(userDoc, Presence.preferences(false) + ("isPrivate" to true))
                    batch.set(
                        userDoc.collection("privacy").document("settings"),
                        safetyPreferences(),
                        SetOptions.merge()
                    )
                    batch.commit().await()
                    ctx.notice("Privacy preferences saved")
                }
            },
            enabled = !busy && confirmed
        ) {
            Text("Apply defaults")
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text("Guardian or teen @username") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    run {
                        service151("familyInvite", "username" to name.trim().removePrefix("@"))
                        name = ""
                        reload()
                    }
                },
                enabled = !busy && name.isNotBlank()
            ) {
                Text("Send invite")
            }
            TextButton(onClick = { run { reload() } }, enabled = !busy) {
                Text("Refresh")
            }
        }
        rows.forEach { row ->
            val id = row["id"]?.toString() ?: return@forEach
            val peerName = row["username"]?.toString() ?: id
            val status = row["status"]?.toString() ?: "pending"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("@$peerName ($status)", modifier = Modifier.weight(1f))
                if (status == "pending") {
                    TextButton(
                        onClick = {
                            run {
                                service151("familyAccept", "id" to id)
                                reload()
                            }
                        },
                        enabled = !busy
                    ) {
                        Text("Accept")
                    }
                }
                TextButton(
                    onClick = {
                        run {
                            service151("familyEnd", "id" to id)
                            reload()
                        }
                    },
                    enabled = !busy
                ) {
                    Text("End")
                }
            }
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}
