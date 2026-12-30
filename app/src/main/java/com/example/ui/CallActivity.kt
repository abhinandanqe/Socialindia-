package com.example.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.TextureView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.example.auth.MultiAccountManager
import com.example.calls.ActiveCallForegroundService
import com.example.calls.CallAudioRoute
import com.example.calls.CallAudioRouter
import com.example.calls.CallHistoryRepository
import com.example.calls.TelegramStyleCallScreen
import com.example.model.RepositoryManager
import com.example.zego.SocialIndiaZegoConfig
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import im.zego.zegoexpress.ZegoExpressEngine
import im.zego.zegoexpress.callback.IZegoEventHandler
import im.zego.zegoexpress.constants.ZegoPlayerState
import im.zego.zegoexpress.constants.ZegoPublisherState
import im.zego.zegoexpress.constants.ZegoScenario
import im.zego.zegoexpress.constants.ZegoUpdateType
import im.zego.zegoexpress.constants.ZegoViewMode
import im.zego.zegoexpress.entity.ZegoCanvas
import im.zego.zegoexpress.entity.ZegoEngineProfile
import im.zego.zegoexpress.entity.ZegoRoomConfig
import im.zego.zegoexpress.entity.ZegoStream
import im.zego.zegoexpress.entity.ZegoUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Social India Real-Time HD Audio & Video Call Activity.
 * Powered by the bundled ZegoExpressEngine (shared with Live streaming — zero extra SDK bloat)
 * using SocialIndiaZegoConfig credentials, with Firestore call_rooms presence & signaling.
 */
class CallActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "CallActivity"
    }

    private var callStartTime: Long = 0L
    private var connectedAtMs: Long = 0L
    private var callID: String = ""
    private var myUid: String = ""
    private var myName: String = "User"
    private var peerId: String = ""
    private var peerName: String = "User"
    private var peerAvatar: String = ""
    private var isVideoCall: Boolean = true
    private var isOutgoing: Boolean = true
    private var signalingJob: Job? = null
    private var roomListener: ListenerRegistration? = null
    private var isEnding: Boolean = false
    private var audioManager: AudioManager? = null

    private var zegoEngine: ZegoExpressEngine? = null
    private var localStreamId: String = ""
    private val activeRemoteStreams = mutableStateListOf<String>()
    private val isEngineReadyState = mutableStateOf(false)
    private val isMediaConnectedState = mutableStateOf(false)
    private val mediaErrorState = mutableStateOf<String?>(null)
    private var localTextureView: TextureView? = null
    private var remoteTextureView: TextureView? = null
    private var currentPlayingStreamId: String = ""

    private val endCallReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ActiveCallForegroundService.ACTION_END_CALL_BROADCAST) {
                handleCallTermination("call_ended_by_self")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean("callEnded") == true) {
            finish()
            return
        }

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
        SocialIndiaZegoConfig.startObserving()

        val currentUid = RepositoryManager.getCurrentUserId()
        val activeAcc = MultiAccountManager.activeAccount.value
        myUid = (intent.getStringExtra("userID")?.ifBlank { null }
            ?: currentUid.ifBlank { null }
            ?: "u_${System.currentTimeMillis()}").trim()
        myName = intent.getStringExtra("userName")?.ifBlank { null }
            ?: activeAcc?.username?.ifBlank { null }
            ?: activeAcc?.displayName?.ifBlank { null }
            ?: "User"

        // Preserve full room ID up to 120 chars (keeping the bucket suffix so ended rooms aren't reused)
        val rawCallId = intent.getStringExtra("callID")?.ifBlank { null }
            ?: "call_${System.currentTimeMillis()}"
        val sanitized = rawCallId.replace(Regex("[^a-zA-Z0-9_]"), "_")
        callID = if (sanitized.length <= 120) sanitized else sanitized.take(80) + "_" + sanitized.takeLast(32)

        isVideoCall = intent.getBooleanExtra("isVideoCall", true)
        isOutgoing = intent.getBooleanExtra("isOutgoing", true)
        peerId = intent.getStringExtra("peerId") ?: ""
        peerName = intent.getStringExtra("peerName")?.ifBlank { "Social India User" } ?: "Social India User"
        peerAvatar = intent.getStringExtra("peerAvatar") ?: ""
        callStartTime = System.currentTimeMillis()
        localStreamId = "stream_${callID.take(40)}_${myUid.replace(Regex("[^a-zA-Z0-9_]"), "_").take(28)}"

        audioManager = (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.apply {
            try {
                mode = AudioManager.MODE_IN_COMMUNICATION
                isMicrophoneMute = false
                @Suppress("DEPRECATION")
                isSpeakerphoneOn = isVideoCall
            } catch (_: Exception) {}
        }

        runCatching {
            val filter = IntentFilter(ActiveCallForegroundService.ACTION_END_CALL_BROADCAST)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(endCallReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(endCallReceiver, filter)
            }
        }

        val hasMicAtStart = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCamAtStart = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasMicAtStart || (isVideoCall && hasCamAtStart)) {
            ActiveCallForegroundService.start(
                context = this,
                peerName = peerName,
                isVideo = isVideoCall,
                status = if (isOutgoing) "Calling..." else "Connecting..."
            )
        }

        publishRoomPresence(myUid, myName, isMuted = false, isCameraOn = isVideoCall)
        listenForRemoteEndSignal(currentUid.ifBlank { myUid })
        initAndJoinCallEngine()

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
                isEngineReady = isEngineReadyState.value,
                isMediaConnected = isMediaConnectedState.value,
                hasRemoteStream = activeRemoteStreams.isNotEmpty(),
                mediaError = mediaErrorState.value,
                audioManager = audioManager,
                onStateChange = { muted, camOn ->
                    isVideoCall = camOn
                    publishRoomPresence(myUid, myName, isMuted = muted, isCameraOn = camOn)
                },
                onToggleMuteEngine = { muted ->
                    runCatching { zegoEngine?.muteMicrophone(muted) }
                    runCatching { audioManager?.isMicrophoneMute = muted }
                },
                onToggleCameraEngine = { camOn ->
                    runCatching {
                        zegoEngine?.enableCamera(camOn)
                        if (camOn) {
                            attachLocalPreview()
                        } else {
                            zegoEngine?.stopPreview()
                        }
                    }
                },
                onSwitchCameraEngine = { front ->
                    runCatching { zegoEngine?.useFrontCamera(front) }
                },
                onAudioRouteEngine = { route ->
                    CallAudioRouter.applyRoute(this@CallActivity, route)
                    runCatching {
                        zegoEngine?.setAudioRouteToSpeaker(route == CallAudioRoute.SPEAKER)
                    }
                },
                onAttachRemoteView = { view ->
                    remoteTextureView = view
                    attachRemoteStreamIfReady()
                },
                onAttachLocalView = { view ->
                    localTextureView = view
                    attachLocalPreview()
                },
                onPermissionsGranted = {
                    if (zegoEngine == null) initAndJoinCallEngine() else {
                        runCatching { zegoEngine?.muteMicrophone(false) }
                        if (isVideoCall) {
                            runCatching { zegoEngine?.enableCamera(true) }
                            attachLocalPreview()
                        }
                    }
                    ActiveCallForegroundService.start(
                        context = this@CallActivity,
                        peerName = peerName,
                        isVideo = isVideoCall,
                        status = if (isMediaConnectedState.value) "Connected" else "Connecting..."
                    )
                },
                onMinimize = {
                    runCatching { moveTaskToBack(true) }
                },
                onEndCall = { handleCallTermination("call_ended_by_self") }
            )
        }
    }

    private fun initAndJoinCallEngine() {
        val appId = SocialIndiaZegoConfig.appId.takeIf { it > 0L } ?: SocialIndiaZegoConfig.DEFAULT_APP_ID
        val appSign = SocialIndiaZegoConfig.appSign.replace(Regex("\\s+"), "")
        val hasValidAppSign = SocialIndiaZegoConfig.isValidAppSign(appSign)
        val zegoUserId = SocialIndiaZegoConfig.mapToZegoUserId(myUid)

        lifecycleScope.launch {
            val serverTokenReady = com.example.zego.SocialIndiaZegoTokenService.isServerTokenConfigured()
            val useAppSignAuth = hasValidAppSign && !serverTokenReady
            if (isEnding || isFinishing || isDestroyed) return@launch

            val engine: ZegoExpressEngine = try {
                val profile = ZegoEngineProfile().apply {
                    this.appID = appId
                    if (useAppSignAuth) this.appSign = appSign
                    this.scenario = if (isVideoCall) ZegoScenario.STANDARD_VIDEO_CALL else ZegoScenario.STANDARD_VOICE_CALL
                    this.application = application
                }
                ZegoExpressEngine.createEngine(profile, object : IZegoEventHandler() {
                    override fun onRoomStreamUpdate(
                        roomID: String,
                        updateType: ZegoUpdateType,
                        streamList: ArrayList<ZegoStream>,
                        extendedData: JSONObject?
                    ) {
                        runOnUiThread {
                            if (isEnding || isFinishing || isDestroyed) return@runOnUiThread
                            if (updateType == ZegoUpdateType.ADD) {
                                streamList.forEach { s ->
                                    if (s.streamID != localStreamId && !activeRemoteStreams.contains(s.streamID)) {
                                        activeRemoteStreams.add(s.streamID)
                                    }
                                }
                                if (activeRemoteStreams.isNotEmpty()) {
                                    attachRemoteStreamIfReady()
                                }
                            } else if (updateType == ZegoUpdateType.DELETE) {
                                streamList.forEach { s ->
                                    activeRemoteStreams.remove(s.streamID)
                                    if (currentPlayingStreamId == s.streamID) {
                                        runCatching { zegoEngine?.stopPlayingStream(s.streamID) }
                                        currentPlayingStreamId = ""
                                    }
                                }
                                if (activeRemoteStreams.isEmpty() && isMediaConnectedState.value && !peerId.startsWith("group_")) {
                                    handleCallTermination("remote_stream_ended")
                                }
                            }
                        }
                    }

                    override fun onPublisherStateUpdate(
                        streamID: String,
                        state: ZegoPublisherState,
                        errorCode: Int,
                        extendedData: JSONObject?
                    ) {
                        runOnUiThread {
                            if (state == ZegoPublisherState.PUBLISHING && errorCode == 0) {
                                isEngineReadyState.value = true
                            } else if (state == ZegoPublisherState.NO_PUBLISH && errorCode != 0) {
                                Log.w(TAG, "Publisher error $errorCode on $streamID")
                                mediaErrorState.value = "Audio/video publish error ($errorCode)"
                            }
                        }
                    }

                    override fun onPlayerStateUpdate(
                        streamID: String,
                        state: ZegoPlayerState,
                        errorCode: Int,
                        extendedData: JSONObject?
                    ) {
                        runOnUiThread {
                            if (isEnding || streamID !in activeRemoteStreams) return@runOnUiThread
                            if (state == ZegoPlayerState.PLAYING && errorCode == 0) {
                                markConnected()
                            } else if (state == ZegoPlayerState.NO_PLAY && errorCode != 0) {
                                Log.w(TAG, "Player error $errorCode on $streamID")
                                mediaErrorState.value = "Could not play remote audio or video ($errorCode)"
                            }
                        }
                    }
                }) ?: run {
                    mediaErrorState.value = "Call engine failed to start"
                    return@launch
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to init ZegoExpressEngine for call", t)
                mediaErrorState.value = "Call engine failed to start"
                return@launch
            }

            zegoEngine = engine
            runCatching { engine.enableCamera(isVideoCall) }
            runCatching { engine.muteMicrophone(false) }
            runCatching { engine.setAudioRouteToSpeaker(isVideoCall) }
            // Show local camera preview immediately on video calls instead of a black screen
            if (isVideoCall) attachLocalPreview()

            val zegoToken = if (useAppSignAuth) {
                ""
            } else {
                val res = com.example.zego.SocialIndiaZegoTokenService.fetchToken(
                    roomId = callID,
                    userId = zegoUserId,
                    canPublish = true
                )
                if (res.token.isNullOrBlank()) {
                    mediaErrorState.value = res.errorMessage ?: "Live call server token unavailable"
                    Log.w(TAG, "ZEGO token missing: ${res.errorMessage}")
                    return@launch
                }
                res.token
            }
            if (isEnding || isFinishing || isDestroyed) return@launch

            try {
                val roomConfig = ZegoRoomConfig().apply {
                    isUserStatusNotify = true
                    if (zegoToken.isNotBlank()) token = zegoToken
                }
                val zUser = ZegoUser(zegoUserId, myName)
                engine.loginRoom(callID, zUser, roomConfig) { errorCode, _ ->
                    runOnUiThread {
                        if (isEnding || isFinishing || isDestroyed) return@runOnUiThread
                        if (errorCode == 0) {
                            mediaErrorState.value = null
                            isEngineReadyState.value = true
                            if (isVideoCall) attachLocalPreview()
                            runCatching { engine.startPublishingStream(localStreamId) }
                        } else {
                            Log.w(TAG, "loginRoom failed ($errorCode) authMode=${if (useAppSignAuth) "appSign" else "token04"}")
                            mediaErrorState.value = if (errorCode == 1001005) {
                                "Call auth failed (1001005). Check AppID/AppSign or Render secret."
                            } else {
                                "Could not join call room ($errorCode)"
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Call loginRoom failed", t)
                mediaErrorState.value = "Call connection error"
            }
        }
    }

    private fun attachLocalPreview() {
        val engine = zegoEngine ?: return
        val view = localTextureView ?: return
        if (!isVideoCall) return
        val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!hasCam) return
        runCatching {
            val canvas = ZegoCanvas(view).apply { viewMode = ZegoViewMode.ASPECT_FILL }
            engine.startPreview(canvas)
        }
    }

    private fun attachRemoteStreamIfReady() {
        val engine = zegoEngine ?: return
        val remoteId = activeRemoteStreams.firstOrNull() ?: return
        if (remoteId == currentPlayingStreamId && remoteTextureView == null) return
        runCatching {
            if (isVideoCall && remoteTextureView != null) {
                val canvas = ZegoCanvas(remoteTextureView).apply { viewMode = ZegoViewMode.ASPECT_FILL }
                engine.startPlayingStream(remoteId, canvas)
            } else {
                engine.startPlayingStream(remoteId)
            }
            currentPlayingStreamId = remoteId
        }
    }

    private fun markConnected() {
        if (!isMediaConnectedState.value) {
            isMediaConnectedState.value = true
            connectedAtMs = System.currentTimeMillis()
            ActiveCallForegroundService.start(
                context = this,
                peerName = peerName,
                isVideo = isVideoCall,
                status = "Connected"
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
                            "participants" to mapOf(
                                uid to mapOf(
                                    "name" to name,
                                    "muted" to isMuted,
                                    "cameraOn" to isCameraOn,
                                    "joinedAt" to callStartTime
                                )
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

        val duration = if (connectedAtMs > 0L) {
            ((System.currentTimeMillis() - connectedAtMs) / 1000L).coerceAtLeast(1L)
        } else {
            0L
        }

        // Stop media locally even if the peer is offline or signaling fails.
        destroyCallEngine()
        ActiveCallForegroundService.stop(this)
        restoreAudio()
        if (reason == "call_ended_by_self" && peerId.isNotEmpty() && !peerId.startsWith("group_")) {
            runCatching {
                RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = peerId, type = "end",
                    data = mapOf("timestamp" to System.currentTimeMillis(), "callId" to callID)
                )
            }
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
                if (currentUid.isNotEmpty() && peerId.isNotEmpty() && !peerId.startsWith("group_")) {
                    CallHistoryRepository.recordSyncedCallResult(
                        callId = callID.ifBlank { CallHistoryRepository.generateDeterministicCallId(finalCallerUid, finalReceiverUid, callStartTime) },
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

        if (duration == 0L || callID.isBlank() || currentUid.isBlank() || isFinishing || isDestroyed) {
            finish()
            return
        }
        setContent {
            EndedCallFeedback(peerAvatar, duration, onClose = { finish() }) { rating, failed ->
                RepositoryManager.firestore.collection("call_feedback").add(mapOf(
                    "callId" to callID, "userId" to currentUid, "rating" to rating,
                    "durationSeconds" to duration, "isVideo" to isVideoCall,
                    "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )).addOnSuccessListener(this) { finish() }.addOnFailureListener(this) { failed() }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("callEnded", isEnding)
        super.onSaveInstanceState(outState)
    }

    private fun destroyCallEngine() {
        val engine = zegoEngine ?: return
        zegoEngine = null
        runCatching { engine.stopPreview() }
        runCatching { engine.stopPublishingStream() }
        runCatching {
            activeRemoteStreams.toList().forEach { engine.stopPlayingStream(it) }
        }
        runCatching { engine.logoutRoom(callID) }
        runCatching { ZegoExpressEngine.destroyEngine(null) }
        activeRemoteStreams.clear()
        currentPlayingStreamId = ""
        localTextureView = null
        remoteTextureView = null
    }

    private fun restoreAudio() {
        CallAudioRouter.restoreNormal(this)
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
        if (isEnding) return finish()
        handleCallTermination("call_ended_by_self")
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(endCallReceiver) }
        destroyCallEngine()
        ActiveCallForegroundService.stop(this)
        signalingJob?.cancel()
        roomListener?.remove()
        restoreAudio()
        super.onDestroy()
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
    isEngineReady: Boolean,
    isMediaConnected: Boolean,
    hasRemoteStream: Boolean,
    mediaError: String?,
    audioManager: AudioManager?,
    onStateChange: (muted: Boolean, cameraOn: Boolean) -> Unit,
    onToggleMuteEngine: (Boolean) -> Unit,
    onToggleCameraEngine: (Boolean) -> Unit,
    onSwitchCameraEngine: (Boolean) -> Unit,
    onAudioRouteEngine: (CallAudioRoute) -> Unit,
    onAttachRemoteView: (TextureView) -> Unit,
    onAttachLocalView: (TextureView) -> Unit,
    onPermissionsGranted: () -> Unit,
    onMinimize: () -> Unit,
    onEndCall: () -> Unit
) {
    val context = LocalContext.current
    var isVideoMode by remember { mutableStateOf(initialIsVideo) }
    var peerPresent by remember(callId, peerId) { mutableStateOf(false) }
    var incomingVideoUpgrade by remember { mutableStateOf(false) }
    var elapsedSeconds by remember(callId) { mutableIntStateOf(0) }

    LaunchedEffect(mediaError) {
        if (!mediaError.isNullOrBlank()) {
            Toast.makeText(context, mediaError, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(isMediaConnected) {
        if (isMediaConnected) {
            while (true) {
                delay(1000L)
                elapsedSeconds++
            }
        }
    }

    // Notify engine once permissions are granted inside TelegramStyleCallScreen
    LaunchedEffect(isVideoMode) {
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasMic) onPermissionsGranted()
    }

    LaunchedEffect(peerId, myUid) {
        if (myUid.isBlank() || peerId.startsWith("group_")) return@LaunchedEffect
        val rawUid = RepositoryManager.getCurrentUserId().ifBlank { myUid }
        RepositoryManager.socialRepository.observeCallSignalingRtdb(rawUid).collect { sig ->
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
                        onToggleCameraEngine(true)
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
                    peerPresent = participants?.keys?.any { it.toString() != myUid } == true
                }
        } else null
        onDispose { reg?.remove() }
    }

    // Only time out if media never connects within 60s
    LaunchedEffect(callId, isMediaConnected) {
        if (!isMediaConnected) {
            delay(60_000L)
            if (!isMediaConnected) {
                Toast.makeText(context, "Could not connect audio or video", Toast.LENGTH_SHORT).show()
                onEndCall()
            }
        }
    }

    val statusText = when {
        isMediaConnected -> "connected"
        hasRemoteStream || peerPresent -> "connecting"
        isEngineReady && isOutgoing -> "ringing"
        else -> "connecting"
    }

    Box(modifier = Modifier.fillMaxSize()) {
    TelegramStyleCallScreen(
        peerName = peerName,
        peerUsername = peerName,
        peerAvatarUrl = peerAvatar,
        isVideo = isVideoMode,
        isOutgoing = isOutgoing,
        callStatus = statusText,
        elapsedSeconds = elapsedSeconds,
        incomingVideoUpgradeRequest = incomingVideoUpgrade,
        onMinimize = onMinimize,
        onEndCall = onEndCall,
        onToggleMute = { muted ->
            onToggleMuteEngine(muted)
            onStateChange(muted, isVideoMode)
        },
        onChangeAudioRoute = { route ->
            onAudioRouteEngine(route)
        },
        onToggleCamera = { camOn ->
            onToggleCameraEngine(camOn)
            onStateChange(audioManager?.isMicrophoneMute ?: false, camOn)
        },
        onSwitchCamera = { front ->
            onSwitchCameraEngine(front)
        },
        onRequestVideoUpgrade = {
            if (peerId.isNotBlank() && !peerId.startsWith("group_")) {
                RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = peerId,
                    type = "upgrade_video_req",
                    data = mapOf("callId" to callId, "timestamp" to System.currentTimeMillis())
                )
                Toast.makeText(context, "Asked $peerName to switch to video...", Toast.LENGTH_SHORT).show()
            } else {
                isVideoMode = true
                onToggleCameraEngine(true)
            }
        },
        onRespondVideoUpgrade = { accepted ->
            incomingVideoUpgrade = false
            if (accepted) {
                isVideoMode = true
                onToggleCameraEngine(true)
                onStateChange(audioManager?.isMicrophoneMute ?: false, true)
            }
            if (peerId.isNotBlank() && !peerId.startsWith("group_")) {
                RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = peerId,
                    type = "upgrade_video_resp",
                    data = mapOf("accepted" to accepted, "callId" to callId, "timestamp" to System.currentTimeMillis())
                )
            }
        },
        remoteVideoContent = if (isVideoMode) {
            {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { tv -> onAttachRemoteView(tv) }
                    },
                    update = { tv -> onAttachRemoteView(tv) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else null,
        localPreviewContent = if (isVideoMode) {
            {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { tv -> onAttachLocalView(tv) }
                    },
                    update = { tv -> onAttachLocalView(tv) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else null
    )

    if (!mediaError.isNullOrBlank()) {
        Surface(
            color = Color(0xD9991B1B),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 16.dp, end = 16.dp)
        ) {
            Text(
                text = "Your audio/video may not be working: $mediaError",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    }

    }
}

@Composable
internal fun EndedCallFeedback(
    avatar: String,
    duration: Long,
    onClose: () -> Unit,
    onRate: (String, () -> Unit) -> Unit
) {
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        if (avatar.isNotBlank()) {
            coil.compose.AsyncImage(model = avatar, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(96.dp).clip(CircleShape))
        }
        Spacer(Modifier.height(16.dp))
        Text("Call ended", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
        Text(String.format(java.util.Locale.US, "%d:%02d", duration / 60, duration % 60),
            color = Color.LightGray, fontSize = 15.sp)
        Spacer(Modifier.weight(1f))
        Text("How was the quality of your call?", color = Color.White, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            for ((rating, label) in listOf("good" to "Good", "not_good" to "Not good")) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(enabled = !submitting, onClick = {
                        submitting = true
                        error = false
                        onRate(rating) { submitting = false; error = true }
                    }) {
                        Icon(if (rating == "good") Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
                            contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    Text(label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
        if (error) Text("Couldn't send feedback. Try again.", color = Color(0xFFFF859A))
        if (submitting) Text("Sending…", color = Color.LightGray)
        TextButton(onClick = onClose) { Text("Close", color = Color.White) }
    }
}
