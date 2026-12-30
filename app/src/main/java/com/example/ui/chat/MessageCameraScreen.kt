package com.example.ui.chat

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.*

private val gradients = listOf(
    listOf(Color(0xFF5C27AD),Color(0xFFBF1768)), listOf(Color(0xFF152F80),Color(0xFF04766C)),
    listOf(Color(0xFF1E2230),Color(0xFF543B82))
)

@Composable
fun MessageCameraOverlay(
    peerName: String,
    onDismiss: () -> Unit,
    onGallery: () -> Unit,
    onProfile: (String) -> Unit,
    onPhotoCaptured: (File, String) -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = ContextCompat.getMainExecutor(context)
    val scope = rememberCoroutineScope()
    var lens by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var retry by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf("Photo") }
    var flash by remember { mutableStateOf(false) }
    var flashSupported by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var video by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var profile by remember { mutableStateOf<String?>(null) }
    var cardText by remember { mutableStateOf("") }
    var palette by remember { mutableIntStateOf(0) }
    val tiles = remember { mutableStateListOf<Bitmap>() }
    val preview = remember(context) { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var active by remember { mutableStateOf(true) }
    fun close() {
        active = false
        recording?.stop()
        onDismiss()
    }
    BackHandler { close() }
    DisposableEffect(Unit) {
        onDispose { active = false; recording?.close() }
    }
    DisposableEffect(owner, lens, retry, mode == "Create") {
        var disposed = false
        var provider: ProcessCameraProvider? = null
        val owned = mutableListOf<UseCase>()
        failed = false
        capture = null
        video = null
        flash = false
        flashSupported = false
        if (mode != "Create") {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (disposed) return@addListener
                try {
                    val service = future.get()
                    provider = service
                    val selector = CameraSelector.Builder().requireLensFacing(lens).build()
                    val surface = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                    val photo = ImageCapture.Builder().build()
                    val movie = VideoCapture.withOutput(Recorder.Builder().build())
                    owned.addAll(listOf(surface,photo,movie))
                    val camera = try {
                        service.bindToLifecycle(owner, selector, surface, photo, movie).also { video = movie }
                    } catch (_: IllegalArgumentException) {
                        service.unbind(surface,photo,movie)
                        service.bindToLifecycle(owner,selector,surface,photo)
                    }
                    capture = photo
                    flashSupported = camera.cameraInfo.hasFlashUnit()
                } catch (_: Exception) {
                    failed = true
                }
            }, executor)
        }
        onDispose {
            disposed = true
            if (owned.isNotEmpty()) provider?.unbind(*owned.toTypedArray())
        }
    }

    fun result(file: File, kind: String) {
        busy = false
        if (active) {
            onPhotoCaptured(file,kind)
            close()
        } else file.delete()
    }
    fun errorMessage(text: String) {
        busy = false
        if (active) Toast.makeText(context,text,Toast.LENGTH_SHORT).show()
    }
    fun frame() = preview.bitmap ?: error("Camera not ready")
    fun snap() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                when (mode) {
                    "Create" -> {
                        val colors = gradients[palette].map { android.graphics.Color.rgb(
                            (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }.toIntArray()
                        val caption = cardText.trim()
                        result(withContext(Dispatchers.IO) { writePhoto(context,gradientCard(caption,colors)) }, mode)
                    }
                    "Layout" -> {
                        val current = frame()
                        val tile = withContext(Dispatchers.Default) { centerCrop(current,480,640) }
                        current.recycle()
                        tiles.add(tile)
                        if (tiles.size == 4) {
                            val images = tiles.toList()
                            result(withContext(Dispatchers.IO) { writePhoto(context,montage(images)) }, mode)
                        }
                        busy = false
                    }
                    "Boomerang" -> {
                        val frames = mutableListOf<File>()
                        try {
                            repeat(10) {
                                val start = android.os.SystemClock.elapsedRealtime()
                                val current = frame()
                                frames.add(withContext(Dispatchers.IO) { writePhoto(context,centerCrop(current,480,854)) })
                                current.recycle()
                                delay((100 - android.os.SystemClock.elapsedRealtime() + start).coerceAtLeast(0))
                            }
                            result(withTimeout(30000) { exportLoop(context,frames) }, "Video")
                        } finally { frames.forEach { it.delete() } }
                    }
                    "QR" -> {
                        val current = frame()
                        profile = withContext(Dispatchers.Default) { readProfileQr(current) }
                        current.recycle()
                        if (profile == null) errorMessage("No Social India profile QR found. Try again.")
                        busy = false
                    }
                    else -> {
                        val photo = checkNotNull(capture)
                        photo.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                        photo.targetRotation = preview.display?.rotation ?: android.view.Surface.ROTATION_0
                        val file = File.createTempFile("photo_",".jpg",context.cacheDir)
                        photo.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(),executor,
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) = result(file,"Photo")
                                override fun onError(exception: ImageCaptureException) {
                                    file.delete()
                                    errorMessage("Photo unavailable. Try again.")
                                }
                            })
                    }
                }
            } catch (_: TimeoutCancellationException) {
                errorMessage("Export timed out. Try again.")
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                if (tiles.size == 4) tiles.removeAt(3)
                errorMessage("Could not capture. Check camera and storage.")
            }
        }
    }
    fun record() {
        if (busy || mode != "Photo") return
        val movie = video ?: return
        busy = true
        try {
            val file = File.createTempFile("movie_",".mp4",context.cacheDir)
            val options = FileOutputOptions.Builder(file).setDurationLimitMillis(30000L).build()
            val pending = movie.output.prepareRecording(context,options)
            if (ContextCompat.checkSelfPermission(context,android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED) pending.withAudioEnabled()
            recording = pending.start(executor) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    recording = null
                    if (!event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED) {
                        result(file,"Video")
                    } else {
                        file.delete()
                        errorMessage("Recording failed. Try again.")
                    }
                }
            }
        } catch (_: Exception) { errorMessage("Video unavailable") }
    }
    val ready = if (mode == "Create") cardText.isNotBlank() else capture != null && !failed
    val canSnap by rememberUpdatedState(ready && !busy)
    val takePhoto by rememberUpdatedState({ snap() })
    val startVideo by rememberUpdatedState({ record() })
    Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        if (mode == "Create") {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(gradients[palette])), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    OutlinedTextField(cardText, { if (it.length <= 220 && it.count { c -> c == '\n' } < 14) cardText = it },
                        placeholder = { Text("Type a message…",color=Color.White) },
                        textStyle = MaterialTheme.typography.titleLarge.copy(color=Color.White), maxLines=5)
                    TextButton(onClick = { palette = (palette+1)%gradients.size }) { Text("Change colour",color=Color.White) }
                }
            }
        } else {
            AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
            if (failed) Button(onClick = { retry++ }, modifier=Modifier.align(Alignment.Center)) { Text("Camera unavailable · Retry") }
            if (mode == "QR") Box(Modifier.align(Alignment.Center).size(220.dp).border(2.dp,Color.White,RoundedCornerShape(20.dp)))
            if (mode == "Layout") Row(Modifier.align(Alignment.CenterStart)) {
                tiles.forEach { Image(it.asImageBitmap(),"Captured tile",Modifier.size(64.dp)) }
                if (tiles.isNotEmpty()) IconButton(onClick = { tiles.removeAt(tiles.lastIndex) },enabled = !busy) {
                    Icon(Icons.Default.Undo,"Retake last tile",tint=Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp).background(Color.Black.copy(alpha=.52f),CircleShape),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { close() }) { Icon(Icons.Default.Close,"Close camera",tint=Color.White) }
            Text("Message $peerName",Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,color=Color.White)
            if (mode == "Photo" && flashSupported) IconButton(onClick = { flash = !flash }, enabled = !busy) {
                Icon(if (flash) Icons.Default.FlashOn else Icons.Default.FlashOff,"Photo flash",tint=Color.White)
            }
            if (mode != "Create") IconButton(onClick = { mode=if(mode=="QR") "Photo" else "QR" },enabled = !busy) {
                Icon(Icons.Default.QrCodeScanner,"Profile QR",tint=Color.White)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha=.55f)).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (mode == "QR") Text("Frame a profile code and tap Scan",color=Color.White)
            else Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("Create","Boomerang","Layout","Photo").forEach { label ->
                    TextButton(enabled = !busy,onClick = { mode=label }) {
                        Text(label,color=if(mode==label) Color.White else Color.LightGray,
                            fontWeight=if(mode==label) androidx.compose.ui.text.font.FontWeight.Bold else null)
                    }
                }
            }
            val hasAudio = ContextCompat.checkSelfPermission(context,android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (mode=="Photo" && video!=null) Text(
                if (recording!=null) "Release to stop" else if (hasAudio) "Hold for video" else "Hold for silent video",color=Color.White)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceAround) {
                IconButton(onClick=onGallery,enabled=!busy) { Icon(Icons.Default.PhotoLibrary,"Gallery",tint=Color.White) }
                Box(Modifier.size(70.dp).clip(CircleShape).background(if (recording!=null) Color.Red else if(ready) Color.White else Color.Gray)
                    .semantics {
                        contentDescription = if (mode=="QR") "Scan" else "Capture"
                        onClick { if (canSnap) takePhoto(); true }
                    }.pointerInput(mode) {
                        detectTapGestures(
                            onTap = { if (canSnap) takePhoto() },
                            onLongPress = { if (canSnap) { if (mode=="Photo" && video!=null) startVideo() else takePhoto() } },
                            onPress = { try { tryAwaitRelease() } finally { recording?.stop() } }
                        )
                    }, contentAlignment=Alignment.Center) {
                    if (busy) CircularProgressIndicator(Modifier.size(26.dp))
                    else if (mode=="QR") Text("Scan",color=Color.Black)
                    else if (mode=="Layout") Text("${tiles.size+1}/4",color=Color.Black)
                }
                IconButton(onClick={ lens=if(lens==CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK },
                    enabled=!busy && mode!="Create") { Icon(Icons.Default.Cameraswitch,"Switch camera",tint=Color.White) }
            }
        }
    }
    profile?.let { id ->
        AlertDialog(onDismissRequest = { profile=null }, title={ Text("Open Social India profile?") },
            text={ Text(id) },
            confirmButton={ TextButton(onClick={ close(); onProfile(id) }) { Text("Open profile") } },
            dismissButton={ TextButton(onClick={ profile=null }) { Text("Cancel") } })
    }
}
