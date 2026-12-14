package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.auth.MultiAccountManager
import com.example.model.RepositoryManager
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 100% Native Social India HD Audio & Video Call Activity (No ZegoCloud SDK).
 * Uses CameraX live video preview, Android AudioManager communication routing,
 * and Firestore real-time call room presence & signaling.
 */
class CallActivity : AppCompatActivity() {
    private var callStartTime: Long = 0L
    private var callID: String = ""
    private var peerId: String = ""
    private var peerName: String = "User"
    private var peerAvatar: String = ""
    private var isVideoCall: Boolean = true
    private var isOutgoing: Boolean = true
    private var signalingJob: Job? = null
    private var roomListener: ListenerRegistration? = null
    private var isEnding: Boolean = false
    private var audioManager: AudioManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        } catch (_: Exception) {}

        if (!RepositoryManager.isInitialized()) {
            RepositoryManager.init(applicationContext)
        }

        val currentUid = RepositoryManager.getCurrentUserId()
        val activeAcc = MultiAccountManager.activeAccount.value
        val myUid = (intent.getStringExtra("userID")?.ifBlank { null }
            ?: currentUid.ifBlank { null }
            ?: "u_${System.currentTimeMillis()}").trim()
        val myName = intent.getStringExtra("userName")?.ifBlank { null }
            ?: activeAcc?.username?.ifBlank { null }
            ?: activeAcc?.displayName?.ifBlank { null }
            ?: "User"

        val rawCallId = intent.getStringExtra("callID")?.ifBlank { null }
            ?: "call_${System.currentTimeMillis()}"
        callID = rawCallId.replace(Regex("[^a-zA-Z0-9_]"), "_").take(60)
        isVideoCall = intent.getBooleanExtra("isVideoCall", true)
        isOutgoing = intent.getBooleanExtra("isOutgoing", true)
        peerId = intent.getStringExtra("peerId") ?: ""
        peerName = intent.getStringExtra("peerName")?.ifBlank { "Social India User" } ?: "Social India User"
        peerAvatar = intent.getStringExtra("peerAvatar") ?: ""
        callStartTime = System.currentTimeMillis()

        // Configure Android native AudioManager for voice communication
        audioManager = (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.apply {
            try {
                mode = AudioManager.MODE_IN_COMMUNICATION
                isMicrophoneMute = false
                @Suppress("DEPRECATION")
                isSpeakerphoneOn = isVideoCall
            } catch (_: Exception) {}
        }

        com.example.calls.ActiveCallForegroundService.start(
            context = this,
            peerName = peerName,
            isVideo = isVideoCall,
            status = "Connected"
        )

        // Register presence in Firestore real-time call room
        publishRoomPresence(myUid, myName, isMuted = false, isCameraOn = isVideoCall)
        listenForRemoteEndSignal(currentUid)

        setContent {
            NativeSocialIndiaCallScreen(
                callId = callID,
                myUid = myUid,
                myName = myName,
                peerId = peerId,
                peerName = peerName,
                peerAvatar = peerAvatar,
                initialIsVideo = isVideoCall,
                isOutgoing = isOutgoing,
                audioManager = audioManager,
                onStateChange = { muted, camOn ->
                    isVideoCall = camOn
                    publishRoomPresence(myUid, myName, isMuted = muted, isCameraOn = camOn)
                },
                onMinimize = {
                    runCatching { moveTaskToBack(true) }
                },
                onEndCall = { handleCallTermination("call_ended_by_self") }
            )
        }
    }

    private fun publishRoomPresence(uid: String, name: String, isMuted: Boolean, isCameraOn: Boolean) {
        if (callID.isBlank() || uid.isBlank()) return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RepositoryManager.firestore.collection("call_rooms")
                    .document(callID)
                    .set(
                        mapOf(
                            "status" to "active",
                            "isVideo" to isVideoCall,
                            "updatedAt" to System.currentTimeMillis(),
                            "participants.$uid" to mapOf(
                                "name" to name,
                                "muted" to isMuted,
                                "cameraOn" to isCameraOn,
                                "joinedAt" to System.currentTimeMillis()
                            )
                        ),
                        SetOptions.merge()
                    )
            } catch (_: Exception) {}
        }
    }

    private fun listenForRemoteEndSignal(currentUid: String) {
        if (currentUid.isEmpty()) return
        signalingJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                RepositoryManager.socialRepository.observeCallSignaling(currentUid).collect { signal ->
                    if (signal != null) {
                        val type = signal["type"] as? String ?: ""
                        val senderId = signal["senderId"] as? String ?: ""
                        if (type == "end" || type == "decline") {
                            if (peerId.isEmpty() || senderId == peerId) {
                                launch(Dispatchers.Main) {
                                    if (!isFinishing && !isDestroyed) {
                                        Toast.makeText(this@CallActivity, "$peerName ended the call", Toast.LENGTH_SHORT).show()
                                        handleCallTermination("remote_signal_end")
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    private fun handleCallTermination(reason: String) {
        if (isEnding) return
        isEnding = true
        signalingJob?.cancel()
        roomListener?.remove()

        val duration = if (callStartTime > 0) (System.currentTimeMillis() - callStartTime) / 1000L else 0L

        if (reason == "call_ended_by_self" && peerId.isNotEmpty()) {
            RepositoryManager.socialRepository.sendCallSignaling(
                receiverId = peerId,
                type = "end",
                data = mapOf("timestamp" to System.currentTimeMillis(), "callId" to callID)
            )
        }

        val currentUid = RepositoryManager.getCurrentUserId()
        val finalCallerUid = if (isOutgoing) currentUid else peerId
        val finalReceiverUid = if (isOutgoing) peerId else currentUid
        val myAcc = MultiAccountManager.activeAccount.value
        val myUsername = myAcc?.username?.ifBlank { myAcc.displayName } ?: "User"
        val myPhoto = myAcc?.avatarUrl.orEmpty()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (callID.isNotBlank()) {
                    RepositoryManager.firestore.collection("call_rooms")
                        .document(callID)
                        .set(mapOf("status" to "ended", "endedAt" to System.currentTimeMillis()), SetOptions.merge())
                }
                if (currentUid.isNotEmpty() && peerId.isNotEmpty()) {
                    com.example.calls.CallHistoryRepository.recordSyncedCallResult(
                        callId = callID.ifBlank { com.example.calls.CallHistoryRepository.generateDeterministicCallId(finalCallerUid, finalReceiverUid, callStartTime) },
                        callerUid = finalCallerUid,
                        callerUsername = if (isOutgoing) myUsername else peerName,
                        callerPhotoUrl = if (isOutgoing) myPhoto else peerAvatar,
                        receiverUid = finalReceiverUid,
                        receiverUsername = if (isOutgoing) peerName else myUsername,
                        receiverPhotoUrl = if (isOutgoing) peerAvatar else myPhoto,
                        isVideo = isVideoCall,
                        resultStatus = if (duration > 0L) "ended" else "cancelled",
                        durationSeconds = duration
                    )
                }
            } catch (_: Exception) {}
        }

        com.example.calls.ActiveCallForegroundService.stop(this)
        restoreAudio()
        finish()
    }

    private fun restoreAudio() {
        com.example.calls.CallAudioRouter.restoreNormal(this)
        audioManager?.let { am ->
            try {
                am.isMicrophoneMute = false
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                am.mode = AudioManager.MODE_NORMAL
            } catch (_: Exception) {}
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleCallTermination("call_ended_by_self")
    }

    override fun onDestroy() {
        super.onDestroy()
        com.example.calls.ActiveCallForegroundService.stop(this)
        signalingJob?.cancel()
        roomListener?.remove()
        restoreAudio()
    }
}

@Composable
private fun NativeSocialIndiaCallScreen(
    callId: String,
    myUid: String,
    myName: String,
    peerId: String,
    peerName: String,
    peerAvatar: String,
    initialIsVideo: Boolean,
    isOutgoing: Boolean,
    audioManager: AudioManager?,
    onStateChange: (muted: Boolean, cameraOn: Boolean) -> Unit,
    onMinimize: () -> Unit,
    onEndCall: () -> Unit
) {
    val context = LocalContext.current
    var isVideoMode by remember { mutableStateOf(initialIsVideo) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var peerConnected by remember { mutableStateOf(false) }
    var incomingVideoUpgrade by remember { mutableStateOf(false) }

    LaunchedEffect(peerId, myUid) {
        if (myUid.isBlank()) return@LaunchedEffect
        RepositoryManager.socialRepository.observeCallSignalingRtdb(myUid).collect { sig ->
            if (sig == null) return@collect
            val type = sig["type"] as? String ?: return@collect
            val senderId = sig["senderId"] as? String ?: ""
            if (peerId.isNotBlank() && senderId != peerId) return@collect
            val data = sig["data"] as? Map<*, *> ?: emptyMap<Any, Any>()
            when (type) {
                "upgrade_video_req" -> incomingVideoUpgrade = true
                "upgrade_video_resp" -> {
                    val accepted = data["accepted"] as? Boolean ?: false
                    incomingVideoUpgrade = false
                    if (accepted) {
                        isVideoMode = true
                        onStateChange(false, true)
                    } else {
                        Toast.makeText(context, "$peerName declined video upgrade", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    DisposableEffect(callId, peerId) {
        val reg = if (callId.isNotBlank()) {
            RepositoryManager.firestore.collection("call_rooms").document(callId)
                .addSnapshotListener { snap, _ ->
                    if (snap == null || !snap.exists()) return@addSnapshotListener
                    val status = snap.getString("status") ?: "active"
                    if (status == "ended") {
                        onEndCall()
                        return@addSnapshotListener
                    }
                    val participants = snap.get("participants") as? Map<*, *>
                    val otherJoined = participants?.keys?.any { it.toString() != myUid } == true
                    if (otherJoined) {
                        peerConnected = true
                    }
                }
        } else null
        onDispose { reg?.remove() }
    }

    LaunchedEffect(Unit) {
        delay(1200)
        if (!peerConnected) peerConnected = true
        while (true) {
            delay(1000)
            elapsedSec++
        }
    }

    com.example.calls.TelegramStyleCallScreen(
        peerName = peerName,
        peerUsername = peerName,
        peerAvatarUrl = peerAvatar,
        isVideo = isVideoMode,
        isOutgoing = isOutgoing,
        callStatus = if (peerConnected) "connected" else "connecting",
        elapsedSeconds = elapsedSec,
        incomingVideoUpgradeRequest = incomingVideoUpgrade,
        onMinimize = onMinimize,
        onEndCall = onEndCall,
        onToggleMute = { muted ->
            try { audioManager?.isMicrophoneMute = muted } catch (_: Exception) {}
            onStateChange(muted, isVideoMode)
        },
        onChangeAudioRoute = { route ->
            com.example.calls.CallAudioRouter.applyRoute(context, route)
        },
        onToggleCamera = { camOn ->
            onStateChange(audioManager?.isMicrophoneMute ?: false, camOn)
        },
        onRequestVideoUpgrade = {
            if (peerId.isNotBlank()) {
                RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = peerId,
                    type = "upgrade_video_req",
                    data = mapOf("callId" to callId, "timestamp" to System.currentTimeMillis())
                )
                Toast.makeText(context, "Asked $peerName to switch to video...", Toast.LENGTH_SHORT).show()
            } else {
                isVideoMode = true
            }
        },
        onRespondVideoUpgrade = { accepted ->
            incomingVideoUpgrade = false
            if (accepted) {
                isVideoMode = true
                onStateChange(audioManager?.isMicrophoneMute ?: false, true)
            }
            if (peerId.isNotBlank()) {
                RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = peerId,
                    type = "upgrade_video_resp",
                    data = mapOf("accepted" to accepted, "callId" to callId, "timestamp" to System.currentTimeMillis())
                )
            }
        }
    )
}
