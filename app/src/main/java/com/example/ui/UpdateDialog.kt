package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.model.UpdateInfo
import com.example.utils.AppUpdateManager
import com.example.utils.MediaResolver
import kotlinx.coroutines.launch
import java.io.File

private enum class ApkPopupStage {
    IDLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    FAILED,
    VERIFIED_INSTALLED
}

@Composable
fun UpdateDialog(
    updateInfo: UpdateInfo,
    onDismissRequest: () -> Unit,
    onUpdateVerifiedInstalled: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val installedVersionName = remember { AppUpdateManager.getInstalledVersionName(context) }
    val installedVersionCode = remember { AppUpdateManager.getInstalledVersionCode(context) }

    var stage by remember { mutableStateOf(ApkPopupStage.IDLE) }
    var progressPercent by remember { mutableIntStateOf(0) }
    var downloadedMb by remember { mutableDoubleStateOf(0.0) }
    var totalMb by remember { mutableDoubleStateOf(updateInfo.fileSizeMb) }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun startApkDownload() {
        stage = ApkPopupStage.DOWNLOADING
        errorMessage = null
        progressPercent = 0
        downloadedMb = 0.0
        scope.launch {
            val cached = AppUpdateManager.getCachedReadyApk(context, updateInfo.versionCode)
            if (cached != null) {
                downloadedApkFile = cached
                progressPercent = 100
                stage = ApkPopupStage.READY_TO_INSTALL
                AppUpdateManager.updateUserDownloadStatus(context, updateInfo, "INSTALLING")
                AppUpdateManager.launchOfficialPackageInstaller(context, cached)
                return@launch
            }
            val result = AppUpdateManager.downloadApkWithProgress(
                context = context,
                updateInfo = updateInfo,
                onProgress = { prog ->
                    progressPercent = prog.percent
                    downloadedMb = prog.downloadedMb
                    if (prog.totalMb > 0.0) {
                        totalMb = prog.totalMb
                    }
                }
            )
            result.fold(
                onSuccess = { apkFile ->
                    downloadedApkFile = apkFile
                    stage = ApkPopupStage.READY_TO_INSTALL
                    AppUpdateManager.updateUserDownloadStatus(context, updateInfo, "INSTALLING")
                    val launched = AppUpdateManager.launchOfficialPackageInstaller(context, apkFile)
                    if (!launched) {
                        Toast.makeText(context, "Update downloaded! Tap INSTALL UPDATE below.", Toast.LENGTH_LONG).show()
                    }
                },
                onFailure = { err ->
                    errorMessage = err.message ?: "Download failed. Please check your connection and retry."
                    stage = ApkPopupStage.FAILED
                }
            )
        }
    }

    // Automatically start downloading inside the app as soon as update dialog appears
    LaunchedEffect(updateInfo.versionCode) {
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AppUpdateManager.getCachedReadyApk(context, updateInfo.versionCode)
        }
        if (cached != null) {
            downloadedApkFile = cached
            progressPercent = 100
            stage = ApkPopupStage.READY_TO_INSTALL
            AppUpdateManager.updateUserDownloadStatus(context, updateInfo, "INSTALLING")
            AppUpdateManager.launchOfficialPackageInstaller(context, cached)
        } else if (stage == ApkPopupStage.IDLE) {
            startApkDownload()
        }
    }

    // Verify installed version or resume installer whenever user returns to app (e.g. after granting unknown sources or finishing install)
    DisposableEffect(lifecycleOwner, updateInfo.versionCode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    val isNowUpdated = AppUpdateManager.syncUserUpdateStatusOnLaunch(context, updateInfo)
                    if (isNowUpdated) {
                        stage = ApkPopupStage.VERIFIED_INSTALLED
                        onUpdateVerifiedInstalled()
                    } else if (stage == ApkPopupStage.READY_TO_INSTALL &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                        context.packageManager.canRequestPackageInstalls()
                    ) {
                        downloadedApkFile?.takeIf { it.exists() }?.let { file ->
                            AppUpdateManager.launchOfficialPackageInstaller(context, file)
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Dialog(
        onDismissRequest = {
            if (!updateInfo.mandatory && stage != ApkPopupStage.DOWNLOADING) {
                onDismissRequest()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !updateInfo.mandatory && stage != ApkPopupStage.DOWNLOADING,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            contentColor = Color(0xFF111111),
            tonalElevation = 8.dp,
            shadowElevation = 16.dp,
            border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
            modifier = Modifier
                .widthIn(max = 316.dp)
                .fillMaxWidth(0.88f)
                .testTag("social_india_update_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Badge & Icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (updateInfo.mandatory) Color(0xFFFF3366).copy(alpha = 0.12f) else Color(0xFF0095F6).copy(alpha = 0.12f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when {
                                updateInfo.mandatory -> "IMPORTANT UPDATE"
                                updateInfo.source == "GITHUB_RELEASE" -> "GITHUB AUTO UPDATE"
                                else -> "OFFICIAL UPDATE"
                            },
                            color = if (updateInfo.mandatory) Color(0xFFFF3366) else Color(0xFF0095F6),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    if (!updateInfo.mandatory) {
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("update_dialog_top_close")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color(0xFF6B7280),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, Color(0xFFE2E8F0), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_social_india_logo),
                        contentDescription = "Social India Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Social India Update",
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF111111),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = updateInfo.updateMessage.ifBlank {
                        "A new version of Social India is ready."
                    },
                    fontSize = 12.sp,
                    color = Color(0xFF4B5563),
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Persistent Admin-Uploaded Update Popup Banner Image (compact)
                if (updateInfo.popupBannerUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val resolvedBanner = remember(updateInfo.popupBannerUrl) {
                        MediaResolver.resolveImageUrl(updateInfo.popupBannerUrl)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 82.dp, max = 124.dp)
                            .testTag("update_popup_admin_banner")
                    ) {
                        AsyncImage(
                            model = resolvedBanner,
                            contentDescription = "Social India Update Banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 82.dp, max = 124.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Compact Version & Size Info Card
                Surface(
                    color = Color(0xFFF8FAFC),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Update:", fontSize = 11.5.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Medium)
                            Text(
                                text = "v${updateInfo.versionName} (#${updateInfo.versionCode})",
                                fontSize = 11.5.sp,
                                color = Color(0xFF111111),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Current:", fontSize = 11.5.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Medium)
                            Text(
                                text = "v$installedVersionName • ${updateInfo.releaseDate.ifBlank { AppUpdateManager.getCurrentDateString() }}",
                                fontSize = 11.5.sp,
                                color = Color(0xFF475569),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (totalMb > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Size:", fontSize = 11.5.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Medium)
                                Text(
                                    text = "$totalMb MB",
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF111111),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Compact What's New Section
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = Color(0xFFF9FAFB),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "What's New",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF111111)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = updateInfo.notes.ifBlank {
                                "• Faster Reels & smooth playback\n• Bug fixes and stability improvements"
                            },
                            fontSize = 11.5.sp,
                            color = Color(0xFF374151),
                            lineHeight = 16.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Compact Data Safety Assurance
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFECFDF5))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Your account, chats & media stay 100% safe.",
                        fontSize = 11.sp,
                        color = Color(0xFF065F46),
                        fontWeight = FontWeight.Medium
                    )
                }

                // Electric Lightning Charging Progress Indicator
                if (stage == ApkPopupStage.DOWNLOADING) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val lightningTransition = rememberInfiniteTransition(label = "apk_lightning_charge")
                    val chargeSweep by lightningTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 850, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "charge_sweep"
                    )
                    val boltPulse by lightningTransition.animateFloat(
                        initialValue = 0.88f,
                        targetValue = 1.24f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "bolt_pulse"
                    )
                    val fraction = (progressPercent / 100f).coerceIn(0.03f, 1f)
                    val electricColors = listOf(
                        Color(0xFF00F5FF),
                        Color(0xFF38BDF8),
                        Color(0xFFFFE600),
                        Color(0xFFFF2E93),
                        Color(0xFFA855F7),
                        Color(0xFF00E676),
                        Color(0xFF00F5FF)
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF111827))
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val fillW = size.width * fraction
                                val shiftX = size.width * (chargeSweep * 2f - 0.5f)
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = electricColors,
                                        start = Offset(shiftX - size.width * 0.6f, 0f),
                                        end = Offset(shiftX + size.width * 0.6f, size.height)
                                    ),
                                    size = androidx.compose.ui.geometry.Size(fillW, size.height)
                                )
                                // Crisp electric spark highlight at the charging tip
                                if (fillW > 8f) {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.92f),
                                        radius = size.height * 0.42f,
                                        center = Offset((fillW - size.height * 0.35f).coerceAtLeast(4f), size.height / 2f)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val sizeProgressText = if (totalMb > 0.0) {
                            "$downloadedMb / $totalMb MB ($progressPercent%)"
                        } else {
                            "$downloadedMb MB ($progressPercent%)"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = "Lightning Charging",
                                tint = Color(0xFF00B8D4),
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer {
                                        scaleX = boltPulse
                                        scaleY = boltPulse
                                    }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Fast Charging APK... $sizeProgressText",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF0F172A)
                            )
                        }
                    }
                } else if (stage == ApkPopupStage.READY_TO_INSTALL) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = Color(0xFFEFF6FF),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF2563EB),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "APK downloaded! Complete installation in the Android installer to verify update.",
                                fontSize = 12.sp,
                                color = Color(0xFF1E40AF),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else if (stage == ApkPopupStage.FAILED) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage ?: "APK download failed. Tap Retry to try again.",
                                fontSize = 12.sp,
                                color = Color(0xFF991B1B),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Action Buttons: DOWNLOAD UPDATE (or RETRY / INSTALL) and CLOSE
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!updateInfo.mandatory) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("update_dialog_close_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF374151))
                        ) {
                            Text(
                                text = "CLOSE",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Button(
                        onClick = {
                            when (stage) {
                                ApkPopupStage.READY_TO_INSTALL -> {
                                    val file = downloadedApkFile
                                    if (file != null && file.exists()) {
                                        val ok = AppUpdateManager.launchOfficialPackageInstaller(context, file)
                                        if (!ok) {
                                            startApkDownload()
                                        }
                                    } else {
                                        startApkDownload()
                                    }
                                }
                                ApkPopupStage.DOWNLOADING -> {
                                    // Already downloading
                                }
                                else -> {
                                    startApkDownload()
                                }
                            }
                        },
                        enabled = stage != ApkPopupStage.DOWNLOADING,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(42.dp)
                            .testTag("update_dialog_download_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF3366),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = when (stage) {
                                ApkPopupStage.FAILED -> Icons.Default.Refresh
                                ApkPopupStage.READY_TO_INSTALL -> Icons.Default.SystemUpdate
                                else -> Icons.Default.CloudDownload
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (stage) {
                                ApkPopupStage.DOWNLOADING -> "DOWNLOADING..."
                                ApkPopupStage.READY_TO_INSTALL -> "INSTALL UPDATE"
                                ApkPopupStage.FAILED -> "RETRY"
                                else -> "DOWNLOAD UPDATE"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
