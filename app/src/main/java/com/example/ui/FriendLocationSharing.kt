package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.model.RepositoryManager
import com.example.utils.MapLocationPrivacy
import com.example.utils.MapLocationVisibility
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@SuppressLint("MissingPermission")
@Composable
internal fun FriendLocationSharing(uid: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = RepositoryManager.firestore
    if (uid.isBlank()) {
        AlertDialog(onDismissRequest = onDismiss, title = { Text("Sign in to share your location") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
        return
    }
    val owner = db.collection("users").document(uid)
    val pin = db.collection("friendLocations").document(uid)
    val audience = owner.collection("mapPrivacy").document("audience")
    var visibility by remember(uid) { mutableStateOf(MapLocationVisibility.NO_ONE) }
    var approximate by remember(uid) { mutableStateOf(true) }
    var selected by remember(uid) { mutableStateOf(emptySet<String>()) }
    var choices by remember(uid) { mutableStateOf(emptyMap<String, String>()) }
    var saving by remember { mutableStateOf(false) }
    var ready by remember(uid) { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(uid) {
        try {
            val current = pin.get(Source.SERVER).await()
            val stamp = current.getTimestamp("sharedAt")?.toDate()?.time
            if (stamp != null && System.currentTimeMillis() < MapLocationPrivacy.computeExpiryMillis(stamp)) {
                visibility = MapLocationVisibility.fromFirestore(current.getString("visibility"))
                approximate = current.getBoolean("approximate") ?: true
                if (visibility == MapLocationVisibility.CUSTOM) {
                    selected = (audience.get(Source.SERVER).await().get("members") as? List<*>)
                        ?.filterIsInstance<String>()?.toSet().orEmpty()
                }
            }
            ready = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Could not check your sharing settings." }
    }
    LaunchedEffect(visibility, uid) {
        if (visibility != MapLocationVisibility.CUSTOM || choices.isNotEmpty()) return@LaunchedEffect
        try {
            val following = owner.collection("following").get(Source.SERVER).await().documents.map { it.id }
            val followers = owner.collection("followers").get(Source.SERVER).await().documents.map { it.id }.toSet()
            val friends = following.filter { it in followers }
            val names = mutableMapOf<String, String>()
            for (ids in friends.chunked(10)) {
                val people = db.collection("users").whereIn(com.google.firebase.firestore.FieldPath.documentId(), ids)
                    .get(Source.SERVER).await()
                people.documents.forEach { doc -> doc.getString("username")?.let { names[doc.id] = it } }
            }
            choices = names
            selected = selected.intersect(names.keys)
            if (names.isEmpty()) error = "No mutual followers available."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Could not load friends." }
    }

    fun allowed(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun save(mode: MapLocationVisibility) {
        if (saving) return
        saving = true
        error = ""
        scope.launch {
            val token = CancellationTokenSource()
            try {
                val batch = db.batch()
                // Retire the legacy public profile flag. Never put new coordinates on the profile.
                batch.update(owner, "shareLocationOnMap", false, "locationVisibility", "no_one", "locationExpiresAt", 0L)
                if (mode == MapLocationVisibility.NO_ONE) {
                    batch.delete(pin)
                    batch.delete(audience)
                } else {
                    val coarse = approximate || !allowed(Manifest.permission.ACCESS_FINE_LOCATION)
                    check(allowed(Manifest.permission.ACCESS_COARSE_LOCATION) || allowed(Manifest.permission.ACCESS_FINE_LOCATION))
                    val location = LocationServices.getFusedLocationProviderClient(context)
                        .getCurrentLocation(if (coarse) Priority.PRIORITY_BALANCED_POWER_ACCURACY else Priority.PRIORITY_HIGH_ACCURACY,
                            token.token).await() ?: error("Location unavailable")
                    check(RepositoryManager.getCurrentUserId() == uid)
                    if (mode == MapLocationVisibility.CUSTOM) {
                        val members = selected.intersect(choices.keys)
                        check(members.isNotEmpty())
                        batch.set(audience, mapOf("members" to members.toList()))
                    } else batch.delete(audience)
                    batch.set(pin, mapOf(
                        "latitude" to MapLocationPrivacy.applyPrecision(location.latitude, coarse),
                        "longitude" to MapLocationPrivacy.applyPrecision(location.longitude, coarse),
                        "visibility" to mode.firestoreValue, "approximate" to coarse,
                        "sharedAt" to FieldValue.serverTimestamp()
                    ))
                }
                batch.commit().await()
                Toast.makeText(context, if (mode == MapLocationVisibility.NO_ONE) "Sharing stopped"
                    else "Location shared for 24 hours", Toast.LENGTH_SHORT).show()
                onDismiss()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Couldn't update location sharing. Check your connection and try again." }
            finally { token.cancel(); saving = false }
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (allowed(Manifest.permission.ACCESS_COARSE_LOCATION) || allowed(Manifest.permission.ACCESS_FINE_LOCATION)) {
            approximate = approximate || !allowed(Manifest.permission.ACCESS_FINE_LOCATION)
            error = "Permission granted. Confirm sharing below."
        } else error = "Location permission denied. Sharing was not changed."
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Who can see your location") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Share one location for 24 hours with mutual followers. No background tracking.")
                MapLocationVisibility.entries.forEach { choice ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = visibility == choice, enabled = !saving && ready,
                            onClick = { visibility = choice; error = "" })
                        Text(choice.label)
                    }
                }
                if (visibility == MapLocationVisibility.CUSTOM) {
                    choices.forEach { (id, name) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in selected, enabled = !saving, onCheckedChange = {
                                selected = if (it) selected + id else selected - id
                            })
                            Text("@$name")
                        }
                    }
                }
                if (visibility != MapLocationVisibility.NO_ONE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Approximate location", Modifier.weight(1f))
                        Switch(approximate, { approximate = it }, enabled = !saving)
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(enabled = ready && !saving && (visibility != MapLocationVisibility.CUSTOM ||
                selected.any { it in choices }), onClick = {
                val fine = allowed(Manifest.permission.ACCESS_FINE_LOCATION)
                if (visibility == MapLocationVisibility.NO_ONE || fine ||
                    (approximate && allowed(Manifest.permission.ACCESS_COARSE_LOCATION))) save(visibility)
                else permissions.launch(if (approximate) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                    else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }) { Text(if (saving) "Saving…" else if (visibility == MapLocationVisibility.NO_ONE) "Save" else "Share for 24 hours") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { save(MapLocationVisibility.NO_ONE) }) { Text("Stop sharing") }
        }
    )
}
