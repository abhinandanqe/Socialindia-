package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.model.RepositoryManager
import com.example.studio.StudioClient
import com.example.studio.data
import com.example.studio.list
import com.example.utils.MapLocationVisibility as Audience
import com.google.android.gms.location.*
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt
import org.json.JSONObject

internal fun Context.hasMapPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal fun mapCell(lat: Double, lon: Double): Pair<Int,Int>? =
    if (lat in -85.0..85.0 && lon in -180.0..180.0) (lat * 50).roundToInt() to (lon * 50).roundToInt() else null

internal suspend fun Context.freshMapCell(): Pair<Int,Int>? {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) !=
        PackageManager.PERMISSION_GRANTED) return null
    val token = CancellationTokenSource()
    try {
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setGranularity(Granularity.GRANULARITY_COARSE)
            .setMaxUpdateAgeMillis(30_000).setDurationMillis(12_000).build()
        val fix = LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(request, token.token).await() ?: return null
        if (!hasMapPermission() || (SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos) !in 0..30_000_000_000L) return null
        return mapCell(fix.latitude, fix.longitude)
    } catch (_: SecurityException) {
        // The grant can be withdrawn while the location request is pending.
        return null
    } finally {
        token.cancel()
    }
}

internal data class MapPeer(val uid:String, val name:String, val close:Boolean, val pin:WorldMapUserMarker?, val until:Long)

@Stable
internal class MapSession(val uid:String) {
    var peers by mutableStateOf(emptyList<MapPeer>())
    var pins by mutableStateOf(emptyList<WorldMapUserMarker>())
    var sharing by mutableStateOf(false)
    var allowed by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var problem by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var revision by mutableLongStateOf(-1L)
    var refresh by mutableIntStateOf(0)
    var expires = 0L
    var stopping = false

    fun update(response:JSONObject, start:Long) {
        val serverTime = response.getLong("now")
        revision = response.getLong("revision")
        expires = start + (response.optLong("until") - serverTime).coerceIn(0L,60000L)
        allowed = response.optBoolean("allowed",allowed)
        peers = response.list().map { row ->
            val name = row.getString("name")
            val id = row.getString("uid")
            val deadline = start + (row.optLong("until") - serverTime).coerceIn(0L,60000L)
            val pin = if (deadline > SystemClock.elapsedRealtime())
                WorldMapUserMarker(id,name,name,"","","Approximate",row.getInt("x")/50.0,
                    row.getInt("y")/50.0,false,0L) else null
            MapPeer(id,name,row.getBoolean("close"),pin,deadline)
        }
        expire()
        problem = false
    }

    fun expire() {
        val now = SystemClock.elapsedRealtime()
        sharing = expires > now
        if (peers.any { it.pin != null && it.until <= now })
            peers = peers.map { if (it.until <= now) it.copy(pin=null) else it }
        pins = peers.mapNotNull { it.pin }
    }

    suspend fun stop() {
        if (stopping) return
        stopping = true
        try {
            if (StudioClient.enabled) {
                val result = StudioClient.call("mapStop", expectedUid=uid)
                revision = result.getLong("revision")
            } else {
                check(uid.isNotBlank() && RepositoryManager.getCurrentUserId() == uid)
                RepositoryManager.firestore.collection("users").document(uid).update(
                    mapOf("shareLocationOnMap" to false,"locationVisibility" to "no_one","locationExpiresAt" to 0L)
                ).await()
            }
            expires = 0
            sharing = false
            problem = false
            refresh++
        } finally { stopping = false }
    }
}

@Composable
internal fun ObserveMap(session:MapSession, context:Context, choosing:Boolean, onBackground:()->Unit) {
    val owner = LocalLifecycleOwner.current
    val clear by rememberUpdatedState(onBackground)
    LaunchedEffect(owner,session) {
        if (session.uid.isBlank()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (isActive) {
                    session.expire()
                    if (session.sharing && !context.hasMapPermission() && !session.saving) {
                        try { session.stop() } catch (e:CancellationException) { throw e }
                        catch (_:Exception) { session.problem = true; delay(5000) }
                    }
                    delay(500)
                }
            } finally {
                session.peers = emptyList()
                session.pins = emptyList()
                session.allowed = false
                clear()
                if (session.sharing || session.saving) withContext(NonCancellable) {
                    try { session.stop() } catch (_:Exception) { session.problem = true }
                }
            }
        }
    }
    LaunchedEffect(owner,session,session.refresh,session.saving,choosing) {
        if (!StudioClient.enabled || session.uid.isBlank() || session.saving) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                session.loading = true
                try {
                    val start = SystemClock.elapsedRealtime()
                    val result = StudioClient.call("mapRead", data("pinsOnly" to !choosing),session.uid)
                    ensureActive()
                    session.update(result,start)
                } catch (e:CancellationException) { throw e }
                catch (_:Exception) {
                    session.peers = emptyList()
                    session.pins = emptyList()
                    session.allowed = false
                    session.problem = true
                } finally { session.loading = false }
                if (!session.allowed || choosing) break
                delay(20000L)
            }
        }
    }
}

@Composable
internal fun MapPrivacyDialog(session: MapSession, context:Context, requestPermission:()->Unit, close:()->Unit) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var audience by remember { mutableStateOf(Audience.NO_ONE) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    val recipients = session.peers.filter { when (audience) {
        Audience.NO_ONE -> false
        Audience.FRIENDS -> true
        Audience.CLOSE_FRIENDS -> it.close
        Audience.CUSTOM -> it.uid in selected
    } }
    fun submit(stop:Boolean) {
        if (session.saving) return
        if (!stop && !context.hasMapPermission()) { requestPermission(); return }
        val ids = recipients.joinToString(",") { it.uid }
        val rev = session.revision
        session.saving = true
        error = false
        scope.launch {
            try {
                if (stop) session.stop() else {
                    val (x,y) = checkNotNull(context.freshMapCell())
                    ensureActive()
                    check(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && context.hasMapPermission())
                    val start = SystemClock.elapsedRealtime()
                    val result = StudioClient.call("mapShare",data("x" to x,"y" to y,"revision" to rev,
                        "to" to ids,"audience" to audience.firestoreValue),session.uid)
                    session.update(result,start)
                }
                close()
            } catch (e:CancellationException) { throw e }
            catch (_:Exception) { error = true }
            finally { session.saving = false }
        }
    }
    AlertDialog(onDismissRequest={ if(!session.saving) close() },
        title={ Text("Who can see your location") },
        text={ Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("One approximate pin (about 2 km) for up to one minute. Share only with people you know and trust.")
            TextButton(onClick={details = !details}) { Text(if(details) "Hide details" else "Learn more") }
            if(details) Text("Leaving the map requests removal. If offline the pin expires automatically. People can save what they see. Tagged places on posts are separate.")
            if (!StudioClient.enabled) Text("Private sharing needs the Social India map service.")
            else if(session.problem) TextButton(onClick={session.refresh++}) { Text("Could not check sharing. Retry") }
            else if(session.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(!session.allowed) Text("Sharing requires age and supervision clearance.")
            else if(session.peers.isEmpty()) Text("No eligible mutual followers.")
            for (mode in listOf(Audience.FRIENDS,Audience.CLOSE_FRIENDS,Audience.CUSTOM,Audience.NO_ONE)) {
                val enabled = !session.saving && (mode == Audience.NO_ONE || session.allowed && session.peers.any { mode != Audience.CLOSE_FRIENDS || it.close })
                Row(Modifier.fillMaxWidth().clickable(enabled=enabled) { audience = mode },verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=mode==audience,onClick={audience=mode},enabled=enabled,modifier=Modifier.testTag("map_"+mode.firestoreValue))
                    Text(mode.label)
                }
            }
            if(audience==Audience.CUSTOM) session.peers.forEach { peer ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(peer.uid in selected,{selected=if(it) selected+peer.uid else selected-peer.uid},enabled=!session.saving)
                    Text("@"+peer.name)
                }
            } else if(recipients.isNotEmpty()) Text(recipients.joinToString { "@"+it.name })
            if(error) Text("Change not confirmed. Check location and connection, then retry.",color=MaterialTheme.colorScheme.error)
        }},
        confirmButton={ Button(enabled=!session.saving && (audience==Audience.NO_ONE || recipients.isNotEmpty()),
            onClick={submit(audience==Audience.NO_ONE)}) {
            Text(if(session.saving) "Saving…" else if(audience==Audience.NO_ONE) "Done" else "Share location")
        } },
        dismissButton={ TextButton(enabled=!session.saving,onClick={submit(true)}) { Text("Stop sharing") } }
    )
}
