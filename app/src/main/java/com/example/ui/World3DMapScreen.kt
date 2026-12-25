package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.location.Geocoder
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.model.RepositoryManager
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.bounceClick
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class CreatorMapPin(
    val postId: String,
    val userId: String,
    val username: String,
    val avatarUrl: String,
    val thumbnailUrl: String,
    val caption: String,
    val locationName: String,
    val lat: Double,
    val lon: Double,
    val isVideo: Boolean = true,
    val likesCount: Int = 0
)

data class WorldMapUserMarker(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String,
    val bio: String,
    val locationName: String,
    val lat: Double,
    val lon: Double,
    val isOnline: Boolean,
    val lastSeenMs: Long,
    val isVerified: Boolean = false,
    val followersCount: Int = 0,
    val latestPostId: String = "",
    val latestPostThumb: String = "",
    val latestPostCaption: String = "",
    val latestPostIsVideo: Boolean = true
)

/**
 * Pure helper: determines whether a user is currently online using Firestore `status`, `isOnline`,
 * or recent `lastSeen` heartbeat (<= 5 minutes).
 */
fun resolveUserOnlineState(
    status: String?,
    isOnlineFlag: Boolean?,
    lastSeenMs: Long,
    nowMs: Long = System.currentTimeMillis()
): Boolean {
    if (status.equals("online", ignoreCase = true) || isOnlineFlag == true) {
        return lastSeenMs <= 0L || (nowMs - lastSeenMs) <= 15 * 60 * 1000L
    }
    if (lastSeenMs > 0L && (nowMs - lastSeenMs) <= 5 * 60 * 1000L) {
        return true
    }
    return false
}

fun formatLastSeenLabel(isOnline: Boolean, lastSeenMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (isOnline) return "Online now"
    if (lastSeenMs <= 0L) return "Offline"
    val diffMin = ((nowMs - lastSeenMs).coerceAtLeast(0L) / 60_000L)
    return when {
        diffMin < 1L -> "Offline"
        diffMin < 60L -> "Offline • ${diffMin}m ago"
        diffMin < 1440L -> "Offline • ${diffMin / 60L}h ago"
        else -> "Offline • ${diffMin / 1440L}d ago"
    }
}

/**
 * Zero-API-Key Real-World 3D Interactive Map (MapLibre GL JS v5 3D Globe + Free ESRI Satellite
 * + OpenFreeMap 3D Streets/Buildings + Canvas 3D Globe fallback):
 * - Zoom seamlessly from planet Earth down to street level (`+` / `-` / pinch / 3D pitch toggle)
 * - Displays all users with their `@username` ID pill + live Online (green) / Offline (slate) status
 * - Tapping any User ID or Video pin opens a rich Creator Profile & Media Preview card
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun World3DMapScreen(
    onBack: () -> Unit,
    onOpenPostOrVideo: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenChat: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUid = remember { RepositoryManager.getCurrentUserId() }
    val reducedMotion = rememberReducedMotionEnabled()

    // Fallback Canvas globe camera state
    var centerLonDeg by remember { mutableFloatStateOf(78.96f) }
    var centerLatDeg by remember { mutableFloatStateOf(20.59f) }
    var globeZoom by remember { mutableFloatStateOf(1.12f) }
    var autoRotate by remember { mutableStateOf(false) }

    // Map layer & filter state
    var isSatelliteLayer by remember { mutableStateOf(true) }
    var is3DTiltEnabled by remember { mutableStateOf(true) }
    var activeFilter by remember { mutableStateOf("ALL") } // ALL, ONLINE, OFFLINE, POSTS
    var searchUserQuery by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var useCanvasFallback by remember { mutableStateOf(false) }
    var mapReady by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Watchdog: give MapLibre v5 real 3D Globe up to 14s on slow networks before activating offline fallback
    LaunchedEffect(useCanvasFallback, mapReady) {
        if (!useCanvasFallback && !mapReady) {
            kotlinx.coroutines.delay(14000L)
            if (!mapReady) {
                useCanvasFallback = true
            }
        }
    }

    // Smooth gentle globe auto-rotation when enabled on 3D Globe view
    LaunchedEffect(useCanvasFallback, autoRotate, reducedMotion) {
        if (useCanvasFallback && autoRotate && !reducedMotion) {
            while (true) {
                kotlinx.coroutines.delay(32L)
                centerLonDeg = ((centerLonDeg + 0.22f + 180f) % 360f) - 180f
            }
        }
    }

    var myLocationLat by remember { mutableStateOf<Double?>(null) }
    var myLocationLon by remember { mutableStateOf<Double?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    var creatorPins by remember { mutableStateOf<List<CreatorMapPin>>(emptyList()) }
    var userMarkers by remember { mutableStateOf<List<WorldMapUserMarker>>(emptyList()) }
    var isLoadingPins by remember { mutableStateOf(true) }
    var selectedPin by remember { mutableStateOf<CreatorMapPin?>(null) }
    var selectedUser by remember { mutableStateOf<WorldMapUserMarker?>(null) }

    fun syncLocationToUserDoc(lat: Double, lon: Double) {
        if (currentUid.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val cityName = runCatching {
                @Suppress("DEPRECATION")
                Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)
                    ?.firstOrNull()
                    ?.let { listOfNotNull(it.locality, it.adminArea, it.countryName).joinToString(", ") }
            }.getOrNull().orEmpty().ifBlank { "India" }
            runCatching {
                RepositoryManager.firestore.collection("users").document(currentUid)
                    .update(
                        mapOf(
                            "latitude" to lat,
                            "longitude" to lon,
                            "locationName" to cityName,
                            "status" to "online",
                            "isOnline" to true,
                            "lastSeen" to System.currentTimeMillis()
                        )
                    )
            }
        }
    }

    val fetchCurrentDeviceLocation: () -> Unit = {
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .lastLocation
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        myLocationLat = loc.latitude
                        myLocationLon = loc.longitude
                        centerLatDeg = loc.latitude.toFloat().coerceIn(-75f, 75f)
                        centerLonDeg = loc.longitude.toFloat()
                        globeZoom = 1.45f
                        autoRotate = false
                        syncLocationToUserDoc(loc.latitude, loc.longitude)
                        webViewRef?.evaluateJavascript(
                            "window.flyToLocation && window.flyToLocation(${loc.latSafe()}, ${loc.lonSafe()}, 14.5);",
                            null
                        )
                        Toast.makeText(context, "Centered 3D World Map on your live GPS", Toast.LENGTH_SHORT).show()
                    }
                }
        } catch (_: SecurityException) {}
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            fetchCurrentDeviceLocation()
        } else {
            Toast.makeText(context, "Enable location permission to show your live Earth pin", Toast.LENGTH_SHORT).show()
        }
    }

    // Real-time listeners for BOTH public posts AND live Online/Offline users
    DisposableEffect(Unit) {
        val db = RepositoryManager.firestore
        var latestPosts: List<CreatorMapPin> = emptyList()
        var latestUsersRaw: List<WorldMapUserMarker> = emptyList()

        fun mergeUsersAndPosts() {
            val postByUser = latestPosts.associateBy { it.userId }
            userMarkers = latestUsersRaw.map { u ->
                val p = postByUser[u.userId]
                if (p != null) {
                    u.copy(
                        latestPostId = p.postId,
                        latestPostThumb = p.thumbnailUrl,
                        latestPostCaption = p.caption,
                        latestPostIsVideo = p.isVideo
                    )
                } else u
            }.sortedByDescending { it.isOnline }
            creatorPins = latestPosts
            isLoadingPins = false
        }

        val postsReg = db.collection("posts")
            .whereEqualTo("visibility", "PUBLIC")
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    latestPosts = snap.documents.mapNotNull { doc ->
                        if (doc.getBoolean("isDeleted") == true || doc.getBoolean("isArchived") == true || doc.getBoolean("isRemovedByAdmin") == true || doc.getBoolean("isAuthorBanned") == true) {
                            return@mapNotNull null
                        }
                        val lat = doc.getDouble("latitude") ?: 0.0
                        val lon = doc.getDouble("longitude") ?: 0.0
                        val locName = doc.getString("locationName").orEmpty()
                        val resolvedCoords = if (lat != 0.0 || lon != 0.0) lat to lon else resolveCoordsForLocationName(locName)
                        if (resolvedCoords == null) return@mapNotNull null
                        val mediaType = doc.getString("mediaType").orEmpty()
                        val thumb = doc.getString("thumbnailUrl")?.ifBlank { null } ?: doc.getString("postUrl").orEmpty()
                        CreatorMapPin(
                            postId = doc.id,
                            userId = doc.getString("userId").orEmpty(),
                            username = doc.getString("username")?.ifBlank { null } ?: "creator",
                            avatarUrl = doc.getString("userAvatarUrl")?.ifBlank { null } ?: doc.getString("userProfilePic").orEmpty(),
                            thumbnailUrl = thumb,
                            caption = doc.getString("caption").orEmpty(),
                            locationName = locName.ifBlank { "India" },
                            lat = resolvedCoords.first,
                            lon = resolvedCoords.second,
                            isVideo = !mediaType.equals("image", ignoreCase = true),
                            likesCount = (doc.getLong("likesCount") ?: 0L).toInt()
                        )
                    }
                    mergeUsersAndPosts()
                }
            }

        val usersReg = db.collection("users")
            .limit(120)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val now = System.currentTimeMillis()
                    latestUsersRaw = snap.documents.mapIndexedNotNull { idx, doc ->
                        if (com.example.security.AccountSuspensionManager.isPubliclyHiddenStatus(
                                doc.getBoolean("isBanned") ?: false,
                                doc.getString("accountStatus"),
                                doc.getLong("suspendedUntil") ?: 0L
                            )
                        ) return@mapIndexedNotNull null
                        val uid = doc.id
                        val username = doc.getString("username").orEmpty().ifBlank { "user_${uid.take(5)}" }
                        val lat = doc.getDouble("latitude") ?: 0.0
                        val lon = doc.getDouble("longitude") ?: 0.0
                        val locName = doc.getString("locationName")
                            ?: doc.getString("city")
                            ?: doc.getString("country")
                            ?: ""
                        val status = doc.getString("status")
                        val isOnlineFlag = doc.getBoolean("isOnline")
                        val lastSeen = doc.getLong("lastSeen")
                            ?: doc.getLong("last_seen")
                            ?: 0L
                        val onlineNow = resolveUserOnlineState(status, isOnlineFlag, lastSeen, now)
                        val coords = when {
                            lat != 0.0 || lon != 0.0 -> lat to lon
                            locName.isNotBlank() -> resolveCoordsForLocationName(locName) ?: spreadIndiaCityCoords(uid, idx)
                            else -> spreadIndiaCityCoords(uid, idx)
                        }
                        WorldMapUserMarker(
                            userId = uid,
                            username = username,
                            displayName = doc.getString("displayName").orEmpty().ifBlank { username },
                            avatarUrl = doc.getString("avatarUrl")?.ifBlank { null } ?: doc.getString("profilePicUrl").orEmpty(),
                            bio = doc.getString("bio").orEmpty(),
                            locationName = locName.ifBlank { cityLabelForCoords(coords) },
                            lat = coords.first,
                            lon = coords.second,
                            isOnline = onlineNow,
                            lastSeenMs = lastSeen,
                            isVerified = doc.getBoolean("isVerified") ?: false,
                            followersCount = (doc.getLong("followerCount") ?: 0L).toInt()
                        )
                    }
                    mergeUsersAndPosts()
                }
            }

        onDispose {
            postsReg.remove()
            usersReg.remove()
        }
    }

    LaunchedEffect(Unit) {
        if (hasLocationPermission) fetchCurrentDeviceLocation()
    }

    LaunchedEffect(autoRotate, reducedMotion, useCanvasFallback) {
        if (useCanvasFallback && autoRotate && !reducedMotion) {
            while (true) {
                delay(32L)
                centerLonDeg = ((centerLonDeg + 0.45f + 180f) % 360f) - 180f
            }
        }
    }

    val filteredUsers = remember(userMarkers, activeFilter, searchUserQuery) {
        val q = searchUserQuery.trim().lowercase(Locale.ROOT)
        userMarkers.filter { u ->
            val filterMatch = when (activeFilter) {
                "ONLINE" -> u.isOnline
                "OFFLINE" -> !u.isOnline
                "POSTS" -> false
                else -> true
            }
            val queryMatch = q.isBlank() ||
                u.username.lowercase(Locale.ROOT).contains(q) ||
                u.displayName.lowercase(Locale.ROOT).contains(q) ||
                u.locationName.lowercase(Locale.ROOT).contains(q)
            filterMatch && queryMatch
        }
    }

    val filteredPosts = remember(creatorPins, activeFilter, searchUserQuery) {
        val q = searchUserQuery.trim().lowercase(Locale.ROOT)
        creatorPins.filter { p ->
            val filterMatch = activeFilter == "ALL" || activeFilter == "POSTS"
            val queryMatch = q.isBlank() ||
                p.username.lowercase(Locale.ROOT).contains(q) ||
                p.locationName.lowercase(Locale.ROOT).contains(q)
            filterMatch && queryMatch
        }
    }

    // Push live user + video markers to WebView MapLibre 3D whenever filter or snapshot updates
    LaunchedEffect(mapReady, filteredUsers, filteredPosts, myLocationLat, myLocationLon, useCanvasFallback) {
        if (mapReady && !useCanvasFallback) {
            val usersJson = JSONArray().apply {
                filteredUsers.forEach { u ->
                    put(
                        JSONObject().apply {
                            put("userId", u.userId)
                            put("username", u.username)
                            put("displayName", u.displayName)
                            put("avatarUrl", u.avatarUrl)
                            put("locationName", u.locationName)
                            put("lat", u.lat)
                            put("lon", u.lon)
                            put("isOnline", u.isOnline)
                            put("isVerified", u.isVerified)
                        }
                    )
                }
            }
            val postsJson = JSONArray().apply {
                filteredPosts.forEach { p ->
                    put(
                        JSONObject().apply {
                            put("postId", p.postId)
                            put("userId", p.userId)
                            put("username", p.username)
                            put("thumbnailUrl", p.thumbnailUrl)
                            put("locationName", p.locationName)
                            put("lat", p.lat)
                            put("lon", p.lon)
                            put("isVideo", p.isVideo)
                        }
                    )
                }
            }
            val myLat = myLocationLat ?: Double.NaN
            val myLon = myLocationLon ?: Double.NaN
            val myLatJs = if (myLat.isNaN()) "null" else myLat.toString()
            val myLonJs = if (myLon.isNaN()) "null" else myLon.toString()
            webViewRef?.evaluateJavascript(
                "window.updateWorldMarkers && window.updateWorldMarkers($usersJson, $postsJson, $myLatJs, $myLonJs);",
                null
            )
        }
    }

    val onlineTotalCount = remember(userMarkers) { userMarkers.count { it.isOnline } }
    val offlineTotalCount = remember(userMarkers) { userMarkers.count { !it.isOnline } }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("world_3d_map_screen"),
        color = Color(0xFF040914)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Always keep native interactive 3D Earth Globe rendered underneath so WebView never shows a black screen while booting
            CanvasFallbackEarthGlobe(
                centerLatDeg = centerLatDeg,
                centerLonDeg = centerLonDeg,
                globeZoom = globeZoom,
                users = filteredUsers,
                posts = filteredPosts,
                myLocationLat = myLocationLat,
                myLocationLon = myLocationLon,
                onPan = { dx, dy, zoomFactor ->
                    autoRotate = false
                    if (zoomFactor != 1f) {
                        globeZoom = (globeZoom * zoomFactor).coerceIn(0.72f, 2.8f)
                    }
                    val sens = 0.24f / globeZoom
                    centerLonDeg = ((centerLonDeg - dx * sens + 180f) % 360f) - 180f
                    centerLatDeg = (centerLatDeg + dy * sens).coerceIn(-75f, 75f)
                },
                onSelectUser = {
                    selectedPin = null
                    selectedUser = it
                },
                onSelectPin = {
                    selectedUser = null
                    selectedPin = it
                }
            )

            if (!useCanvasFallback) {
                val webViewAlpha by animateFloatAsState(
                    targetValue = if (mapReady) 1f else 0f,
                    animationSpec = tween(durationMillis = 360),
                    label = "map_webview_alpha"
                )
                @SuppressLint("SetJavaScriptEnabled")
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = webViewAlpha },
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.allowFileAccess = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.allowContentAccess = true
                            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                            webChromeClient = WebChromeClient()
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onUserPinClick(userId: String) {
                                        post {
                                            selectedPin = null
                                            selectedUser = userMarkers.firstOrNull { it.userId == userId }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onVideoPinClick(postId: String) {
                                        post {
                                            selectedUser = null
                                            selectedPin = creatorPins.firstOrNull { it.postId == postId }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onMapLoaded() {
                                        post { mapReady = true }
                                    }

                                    @JavascriptInterface
                                    fun onMapError() {
                                        post { useCanvasFallback = true }
                                    }
                                },
                                "AndroidMapBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        useCanvasFallback = true
                                    }
                                }
                            }
                            loadDataWithBaseURL(
                                "https://abhinandanqe.github.io/",
                                buildFree3DMapHtml(isSatellite = isSatelliteLayer, tilt3D = is3DTiltEnabled),
                                "text/html",
                                "UTF-8",
                                null
                            )
                            webViewRef = this
                        }
                    },
                    update = { wv ->
                        webViewRef = wv
                    }
                )
            }

            // Top Glass Control Header + Online/Offline Filter Chips
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0A1020).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "3D Live World Map",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "🟢 $onlineTotalCount Online • ⚪ $offlineTotalCount Offline • ${creatorPins.size} Pins",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showSearchBar = !showSearchBar },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                    contentDescription = "Search user ID",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    isSatelliteLayer = !isSatelliteLayer
                                    if (!useCanvasFallback) {
                                        webViewRef?.evaluateJavascript(
                                            "window.setMapStyle && window.setMapStyle(${isSatelliteLayer}, ${is3DTiltEnabled});",
                                            null
                                        )
                                    }
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (isSatelliteLayer) Color(0xFF00E5FF).copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    if (isSatelliteLayer) Icons.Default.SatelliteAlt else Icons.Default.Map,
                                    contentDescription = "Toggle Satellite / Country Streets",
                                    tint = if (isSatelliteLayer) Color(0xFF00E5FF) else Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = showSearchBar) {
                    OutlinedTextField(
                        value = searchUserQuery,
                        onValueChange = { searchUserQuery = it },
                        placeholder = { Text("Search @user_id or city on map...", color = Color(0xFFB6BCD0), fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.PersonSearch, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF0F172A).copy(alpha = 0.94f),
                            unfocusedContainerColor = Color(0xFF0F172A).copy(alpha = 0.94f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF00E5FF),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Filter Pills Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val chips = listOf(
                        Triple("ALL", "🌍 All (${userMarkers.size})", Color(0xFF38BDF8)),
                        Triple("ONLINE", "🟢 Online ($onlineTotalCount)", Color(0xFF00E676)),
                        Triple("OFFLINE", "⚪ Offline ($offlineTotalCount)", Color(0xFF94A3B8)),
                        Triple("POSTS", "🎬 Videos (${creatorPins.size})", Color(0xFFEE1D52))
                    )
                    items(chips, key = { it.first }) { (key, label, tint) ->
                        val active = activeFilter == key
                        Surface(
                            onClick = { activeFilter = key },
                            shape = RoundedCornerShape(20.dp),
                            color = if (active) tint.copy(alpha = 0.24f) else Color(0xFF0A1020).copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, if (active) tint else Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else Color.White.copy(alpha = 0.82f),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Right Vertical Controls: Zoom In, Zoom Out, 3D Tilt, GPS Location
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0A1020).copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.width(44.dp)
                ) {
                    Column(
                        modifier = Modifier.width(44.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        IconButton(
                            onClick = {
                                if (useCanvasFallback) {
                                    globeZoom = (globeZoom + 0.22f).coerceAtMost(2.5f)
                                } else {
                                    webViewRef?.evaluateJavascript("window.zoomMapBy && window.zoomMapBy(1.5);", null)
                                }
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Zoom In", tint = Color.White)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                        IconButton(
                            onClick = {
                                if (useCanvasFallback) {
                                    globeZoom = (globeZoom - 0.22f).coerceAtLeast(0.75f)
                                } else {
                                    webViewRef?.evaluateJavascript("window.zoomMapBy && window.zoomMapBy(-1.5);", null)
                                }
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom Out", tint = Color.White)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                        IconButton(
                            onClick = {
                                is3DTiltEnabled = !is3DTiltEnabled
                                if (!useCanvasFallback) {
                                    webViewRef?.evaluateJavascript(
                                        "window.set3DTilt && window.set3DTilt(${if (is3DTiltEnabled) 55 else 0});",
                                        null
                                    )
                                }
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Text(
                                "3D",
                                color = if (is3DTiltEnabled) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.65f),
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                FloatingActionButton(
                    onClick = {
                        if (hasLocationPermission) {
                            fetchCurrentDeviceLocation()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        }
                    },
                    containerColor = if (hasLocationPermission) Color(0xFF00E5FF) else Color(0xFFEE1D52),
                    contentColor = if (hasLocationPermission) Color.Black else Color.White,
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "My GPS Location", modifier = Modifier.size(20.dp))
                }
            }

            // Bottom Creator User ID Preview Card + Horizontal Active Users/Pins Strip
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLoadingPins) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF00E5FF), modifier = Modifier.size(28.dp))
                    }
                }

                // Tapped User Preview Sheet Card
                AnimatedVisibility(
                    visible = selectedUser != null,
                    enter = fadeIn() + slideInVertically(animationSpec = com.example.ui.motion.SocialMotion.springSheet()) { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 }
                ) {
                    selectedUser?.let { user ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0F172A).copy(alpha = 0.96f),
                            border = BorderStroke(
                                1.2.dp,
                                if (user.isOnline) Color(0xFF00E676).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(modifier = Modifier.size(54.dp)) {
                                        AsyncImage(
                                            model = user.avatarUrl.ifBlank { "https://api.dicebear.com/7.x/avataaars/svg?seed=${user.username}" },
                                            contentDescription = user.username,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .border(
                                                    2.dp,
                                                    if (user.isOnline) Color(0xFF00E676) else Color(0xFF64748B),
                                                    CircleShape
                                                )
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(if (user.isOnline) Color(0xFF00E676) else Color(0xFF64748B))
                                                .border(2.dp, Color(0xFF0F172A), CircleShape)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "@${user.username}",
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (user.isVerified) {
                                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(15.dp))
                                            }
                                        }
                                        Text(
                                            text = "${formatLastSeenLabel(user.isOnline, user.lastSeenMs)} • 📍 ${user.locationName}",
                                            color = if (user.isOnline) Color(0xFF00E676) else Color(0xFF94A3B8),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (user.bio.isNotBlank()) user.bio else "${user.displayName} • ${user.followersCount} followers",
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(onClick = { selectedUser = null }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = "Close Preview", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                                    }
                                }

                                if (user.latestPostId.isNotBlank() && user.latestPostThumb.isNotBlank()) {
                                    Surface(
                                        onClick = { onOpenPostOrVideo(user.latestPostId) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White.copy(alpha = 0.06f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AsyncImage(
                                                model = user.latestPostThumb,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    if (user.latestPostIsVideo) "Latest Pinned Reel" else "Latest Pinned Photo",
                                                    color = Color(0xFF38BDF8),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    user.latestPostCaption.ifBlank { "Tap to preview creator upload" },
                                                    color = Color.White.copy(alpha = 0.85f),
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                                        }
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onOpenProfile(user.userId) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(40.dp).bounceClick()
                                    ) {
                                        Text("View Profile", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenChat(user.userId) },
                                        border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(40.dp).bounceClick()
                                    ) {
                                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Message", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }

                // Tapped Post / Video Pin Preview Card
                AnimatedVisibility(
                    visible = selectedPin != null,
                    enter = fadeIn() + slideInVertically(animationSpec = com.example.ui.motion.SocialMotion.springSheet()) { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 }
                ) {
                    selectedPin?.let { pin ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF101827).copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, Color(0xFFEE1D52).copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1E293B))
                                ) {
                                    AsyncImage(
                                        model = pin.thumbnailUrl,
                                        contentDescription = pin.caption,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Icon(
                                        imageVector = if (pin.isVideo) Icons.Default.PlayCircleFilled else Icons.Default.Photo,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.Center).size(24.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { if (pin.userId.isNotBlank()) onOpenProfile(pin.userId) }
                                ) {
                                    Text("@${pin.username}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        text = "📍 ${pin.locationName}",
                                        color = Color(0xFF00E5FF),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (pin.caption.isNotBlank()) {
                                        Text(
                                            text = pin.caption,
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onOpenPostOrVideo(pin.postId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52)),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.bounceClick()
                                ) {
                                    Text(if (pin.isVideo) "Watch" else "Open", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                // Scrollable Strip of Online & Offline User IDs to fly straight to anyone
                if (filteredUsers.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredUsers, key = { "u_${it.userId}" }) { u ->
                            val active = selectedUser?.userId == u.userId
                            Surface(
                                onClick = {
                                    selectedPin = null
                                    selectedUser = u
                                    autoRotate = false
                                    centerLatDeg = u.lat.toFloat().coerceIn(-75f, 75f)
                                    centerLonDeg = u.lon.toFloat()
                                    if (!useCanvasFallback) {
                                        webViewRef?.evaluateJavascript(
                                            "window.flyToLocation && window.flyToLocation(${u.lat}, ${u.lon}, 15.5);",
                                            null
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) Color(0xFF00E676).copy(alpha = 0.2f) else Color(0xFF0A1020).copy(alpha = 0.9f),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) Color(0xFF00E676) else if (u.isOnline) Color(0xFF00E676).copy(alpha = 0.4f) else Color.White.copy(alpha = 0.16f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (u.isOnline) Color(0xFF00E676) else Color(0xFF94A3B8))
                                    )
                                    Text(
                                        "@${u.username}",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        if (u.isOnline) "Online" else "Offline",
                                        color = if (u.isOnline) Color(0xFF00E676) else Color(0xFF94A3B8),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun android.location.Location.latSafe(): Double = latitude
private fun android.location.Location.lonSafe(): Double = longitude

internal fun buildFree3DMapHtml(isSatellite: Boolean, tilt3D: Boolean): String {
    val initialPitch = if (tilt3D) 24 else 0
    return """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
<link href="https://cdn.jsdelivr.net/npm/maplibre-gl@5.1.0/dist/maplibre-gl.css" rel="stylesheet" />
<link href="https://unpkg.com/maplibre-gl@5.1.0/dist/maplibre-gl.css" rel="stylesheet" />
<link href="https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css" rel="stylesheet" />
<style>
  html, body, #map { margin:0; padding:0; width:100%; height:100%; background:radial-gradient(circle at 50% 45%, #0B1938 0%, #040914 75%); overflow:hidden; font-family:sans-serif; touch-action:none; }
  .si-user-pin { display:flex; align-items:center; gap:5px; background:rgba(10,16,32,0.92); color:#fff; border-radius:20px; padding:3px 8px 3px 4px; border:1.5px solid #94A3B8; box-shadow:0 4px 12px rgba(0,0,0,0.45); cursor:pointer; }
  .si-user-pin.online { border-color:#00E676; }
  .si-dot { width:8px; height:8px; border-radius:50%; background:#94A3B8; flex-shrink:0; }
  .si-user-pin.online .si-dot { background:#00E676; box-shadow:0 0 8px #00E676; }
  .si-avatar { width:20px; height:20px; border-radius:50%; object-fit:cover; background:#1E293B; }
  .si-handle { font-size:11px; font-weight:700; white-space:nowrap; }
  .si-post-pin { background:#EE1D52; color:#fff; border-radius:14px; padding:3px 8px; font-size:10px; font-weight:800; border:1.5px solid #fff; box-shadow:0 3px 10px rgba(238,29,82,0.55); white-space:nowrap; cursor:pointer; }
  .si-me-dot { width:16px; height:16px; border-radius:50%; background:#00E5FF; border:3px solid #fff; box-shadow:0 0 14px #00E5FF; }
  .leaflet-div-icon { background:transparent !important; border:none !important; }
</style>
</head>
<body>
<div id="map"></div>
<script>
  window._siLoadScript = function(urls, onReady, onAllFailed) {
    let idx = 0;
    function next() {
      if (idx >= urls.length) { onAllFailed && onAllFailed(); return; }
      const s = document.createElement('script');
      s.src = urls[idx++];
      s.async = false;
      s.onload = function() { onReady && onReady(); };
      s.onerror = next;
      document.head.appendChild(s);
    }
    next();
  };

  function hasWebGL() {
    try {
      var c = document.createElement('canvas');
      return !!(window.WebGLRenderingContext && (c.getContext('webgl2') || c.getContext('webgl') || c.getContext('experimental-webgl')));
    } catch (e) { return false; }
  }

  let latestMarkersState = { users: [], posts: [], myLat: null, myLon: null };
  let activeMarkers = [];
  let isSatState = ${if (isSatellite) "true" else "false"};
  let notifiedReady = false;
  function notifyReadyOnce() {
    if (!notifiedReady) {
      notifiedReady = true;
      try { AndroidMapBridge.onMapLoaded(); } catch (e) {}
    }
  }

  function startLeafletFallback() {
    window._siLoadScript([
      'https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js',
      'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'
    ], function() {
      try {
        if (typeof L === 'undefined') { AndroidMapBridge.onMapError(); return; }
        document.getElementById('map').innerHTML = '';
        const lMap = L.map('map', { zoomControl: false, attributionControl: false, worldCopyJump: true }).setView([20.59, 78.96], 3);
        const satLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}', { maxZoom: 18 });
        const esriSatFallback = L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}', { maxZoom: 20 });
        const refLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}', { maxZoom: 18 });
        const streetLayer = L.tileLayer('https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png', { subdomains: 'abcd', maxZoom: 19 });
        const osmStreetFallback = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 });
        let tileErrCount = 0;
        let streetErrCount = 0;
        satLayer.on('tileload', notifyReadyOnce);
        streetLayer.on('tileload', notifyReadyOnce);
        osmStreetFallback.on('tileload', notifyReadyOnce);
        streetLayer.on('tileerror', () => {
          streetErrCount++;
          if (streetErrCount > 3 && !isSatState && !lMap.hasLayer(osmStreetFallback)) {
            osmStreetFallback.addTo(lMap);
          }
        });
        satLayer.on('tileerror', () => {
          tileErrCount++;
          if (tileErrCount > 3 && !lMap.hasLayer(esriSatFallback)) {
            esriSatFallback.addTo(lMap);
            refLayer.addTo(lMap);
          }
        });
        esriSatFallback.on('tileload', notifyReadyOnce);
        if (isSatState) { satLayer.addTo(lMap); refLayer.addTo(lMap); } else { streetLayer.addTo(lMap); }

        let lMarkers = [];
        window.setMapStyle = function(isSat) {
          isSatState = !!isSat;
          if (isSatState) {
            if (lMap.hasLayer(streetLayer)) lMap.removeLayer(streetLayer);
            if (lMap.hasLayer(osmStreetFallback)) lMap.removeLayer(osmStreetFallback);
            if (!lMap.hasLayer(satLayer)) satLayer.addTo(lMap);
            if (!lMap.hasLayer(refLayer)) refLayer.addTo(lMap);
          } else {
            if (lMap.hasLayer(satLayer)) lMap.removeLayer(satLayer);
            if (lMap.hasLayer(esriSatFallback)) lMap.removeLayer(esriSatFallback);
            if (lMap.hasLayer(refLayer)) lMap.removeLayer(refLayer);
            if (!lMap.hasLayer(streetLayer)) streetLayer.addTo(lMap);
          }
        };
        window.set3DTilt = function() {};
        window.zoomMapBy = function(delta) { lMap.setZoom(Math.min(19, Math.max(2, lMap.getZoom() + delta))); };
        window.flyToLocation = function(lat, lon, z) { lMap.flyTo([lat, lon], z || 13, { duration: 0.9 }); };
        window.updateWorldMarkers = function(users, posts, myLat, myLon) {
          latestMarkersState = { users: users || [], posts: posts || [], myLat, myLon };
          lMarkers.forEach(m => lMap.removeLayer(m));
          lMarkers = [];
          if (myLat !== null && myLon !== null) {
            const ic = L.divIcon({ className: 'leaflet-div-icon', html: '<div class="si-me-dot"></div>', iconSize: [16, 16] });
            lMarkers.push(L.marker([myLat, myLon], { icon: ic }).addTo(lMap));
          }
          (users || []).forEach(u => {
            const safeImg = u.avatarUrl || ('https://ui-avatars.com/api/?name=' + encodeURIComponent(u.username || 'U') + '&background=1E293B&color=fff&bold=true');
            const html = '<div class="si-user-pin ' + (u.isOnline ? 'online' : 'offline') + '"><img class="si-avatar" src="' + safeImg + '" /><span class="si-dot"></span><span class="si-handle">@' + (u.username || 'user') + '</span></div>';
            const mk = L.marker([u.lat, u.lon], { icon: L.divIcon({ className: 'leaflet-div-icon', html }) }).addTo(lMap);
            mk.on('click', () => AndroidMapBridge.onUserPinClick(u.userId));
            lMarkers.push(mk);
          });
          (posts || []).forEach(p => {
            const html = '<div class="si-post-pin">' + (p.isVideo ? '🎬 ' : '📷 ') + '@' + (p.username || 'creator') + '</div>';
            const mk = L.marker([p.lat, p.lon], { icon: L.divIcon({ className: 'leaflet-div-icon', html }) }).addTo(lMap);
            mk.on('click', () => AndroidMapBridge.onVideoPinClick(p.postId));
            lMarkers.push(mk);
          });
        };
        window.updateWorldMarkers(latestMarkersState.users, latestMarkersState.posts, latestMarkersState.myLat, latestMarkersState.myLon);
      } catch (e) {
        AndroidMapBridge.onMapError();
      }
    }, function() {
      AndroidMapBridge.onMapError();
    });
  }

  function startMapLibre() {
    try {
      if (typeof maplibregl === 'undefined' || !hasWebGL()) {
        startLeafletFallback();
        return;
      }
      const satStyle = {
        version: 8,
        projection: { type: 'globe' },
        sources: {
          esri: {
            type: 'raster',
            tiles: ['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],
            tileSize: 256,
            maxzoom: 19
          },
          esriLabels: {
            type: 'raster',
            tiles: ['https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}'],
            tileSize: 256,
            maxzoom: 19
          }
        },
        layers: [
          { id: 'esri-sat', type: 'raster', source: 'esri' },
          { id: 'esri-country-boundaries-and-places', type: 'raster', source: 'esriLabels' }
        ]
      };

      const street3DStyle = {
        version: 8,
        projection: { type: 'globe' },
        sources: {
          osmBase: {
            type: 'raster',
            tiles: ['https://tile.openstreetmap.org/{z}/{x}/{y}.png'],
            tileSize: 256,
            maxzoom: 19
          },
          worldStreet: {
            type: 'raster',
            tiles: ['https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}'],
            tileSize: 256,
            maxzoom: 19
          }
        },
        layers: [
          { id: 'osm-street-base', type: 'raster', source: 'osmBase' },
          { id: 'world-country-streets', type: 'raster', source: 'worldStreet' }
        ]
      };

      const map = new maplibregl.Map({
        container: 'map',
        style: isSatState ? satStyle : street3DStyle,
        center: [78.96, 20.59],
        zoom: 2.35,
        minZoom: 1.0,
        maxZoom: 18.5,
        pitch: $initialPitch,
        bearing: 0,
        attributionControl: false
      });

      function applyGlobeProjection() {
        try {
          if (typeof map.setProjection === 'function') {
            map.setProjection({ type: 'globe' });
          }
        } catch (e) {}
      }

      let maplibreTilesPainted = false;
      map.on('style.load', applyGlobeProjection);
      map.on('data', (ev) => {
        if (ev && ev.dataType === 'source' && ev.tile && ev.tile.state === 'loaded') {
          maplibreTilesPainted = true;
          notifyReadyOnce();
        }
      });
      map.on('load', () => {
        applyGlobeProjection();
        maplibreTilesPainted = true;
        notifyReadyOnce();
      });
      // If WebGL MapLibre fails to paint any tile within 3.8s (common on some mobile WebViews), seamlessly hand off to Leaflet DOM-tile map
      setTimeout(() => {
        if (!maplibreTilesPainted) {
          try { map.remove(); } catch (_) {}
          startLeafletFallback();
        }
      }, 3800);

      map.on('error', (ev) => {
        if (ev && ev.error && /webgl|shader|context/i.test(String(ev.error))) {
          try { map.remove(); } catch (_) {}
          startLeafletFallback();
        }
      });

      function clearMarkers() {
        activeMarkers.forEach(m => m.remove());
        activeMarkers = [];
      }

      window.setMapStyle = function(isSat, tilt3d) {
        isSatState = !!isSat;
        map.setStyle(isSatState ? satStyle : street3DStyle);
        map.once('style.load', () => {
          applyGlobeProjection();
          map.easeTo({ pitch: tilt3d ? 38 : 0, duration: 500 });
        });
      };

      window.set3DTilt = function(pitchVal) {
        map.easeTo({ pitch: pitchVal, duration: 450 });
      };

      window.zoomMapBy = function(delta) {
        map.easeTo({ zoom: Math.min(18.5, Math.max(1.0, map.getZoom() + delta)), duration: 350 });
      };

      window.flyToLocation = function(lat, lon, z) {
        map.flyTo({ center: [lon, lat], zoom: z || 14.2, pitch: 55, speed: 1.4, curve: 1.4 });
      };

      window.updateWorldMarkers = function(users, posts, myLat, myLon) {
        latestMarkersState = { users: users || [], posts: posts || [], myLat, myLon };
        clearMarkers();
        if (myLat !== null && myLon !== null) {
          const meEl = document.createElement('div');
          meEl.className = 'si-me-dot';
          activeMarkers.push(new maplibregl.Marker({ element: meEl }).setLngLat([myLon, myLat]).addTo(map));
        }
        (users || []).forEach(u => {
          const el = document.createElement('div');
          el.className = 'si-user-pin ' + (u.isOnline ? 'online' : 'offline');
          const img = document.createElement('img');
          img.className = 'si-avatar';
          const fallbackAvatar = 'https://ui-avatars.com/api/?name=' + encodeURIComponent(u.username || 'U') + '&background=1E293B&color=fff&bold=true';
          img.src = u.avatarUrl || fallbackAvatar;
          img.onerror = function() { this.onerror = null; this.src = fallbackAvatar; };
          const dot = document.createElement('span');
          dot.className = 'si-dot';
          const lbl = document.createElement('span');
          lbl.className = 'si-handle';
          lbl.textContent = '@' + (u.username || 'user') + (u.isOnline ? '' : ' • off');
          el.appendChild(img);
          el.appendChild(dot);
          el.appendChild(lbl);
          el.onclick = (ev) => {
            ev.stopPropagation();
            AndroidMapBridge.onUserPinClick(u.userId);
          };
          activeMarkers.push(new maplibregl.Marker({ element: el, anchor: 'bottom' }).setLngLat([u.lon, u.lat]).addTo(map));
        });
        (posts || []).forEach(p => {
          const el = document.createElement('div');
          el.className = 'si-post-pin';
          el.textContent = (p.isVideo ? '🎬 ' : '📷 ') + '@' + (p.username || 'creator');
          el.onclick = (ev) => {
            ev.stopPropagation();
            AndroidMapBridge.onVideoPinClick(p.postId);
          };
          activeMarkers.push(new maplibregl.Marker({ element: el, anchor: 'top' }).setLngLat([p.lon, p.lat]).addTo(map));
        });
      };
      window.updateWorldMarkers(latestMarkersState.users, latestMarkersState.posts, latestMarkersState.myLat, latestMarkersState.myLon);
    } catch (err) {
      startLeafletFallback();
    }
  }

  window._siLoadScript([
    'https://cdn.jsdelivr.net/npm/maplibre-gl@5.1.0/dist/maplibre-gl.min.js',
    'https://unpkg.com/maplibre-gl@5.1.0/dist/maplibre-gl.js'
  ], startMapLibre, startLeafletFallback);
</script>
</body>
</html>
    """.trimIndent()
}

@Composable
private fun CanvasFallbackEarthGlobe(
    centerLatDeg: Float,
    centerLonDeg: Float,
    globeZoom: Float,
    users: List<WorldMapUserMarker>,
    posts: List<CreatorMapPin>,
    myLocationLat: Double?,
    myLocationLon: Double?,
    onPan: (Float, Float, Float) -> Unit,
    onSelectUser: (WorldMapUserMarker) -> Unit,
    onSelectPin: (CreatorMapPin) -> Unit
) {
    val stars = remember {
        List(75) { idx ->
            val h = abs((idx * 2654435761L).toInt())
            Triple((h % 1000) / 1000f, ((h / 13) % 1000) / 1000f, 1.2f + (h % 3) * 0.8f)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onPan(pan.x, pan.y, zoom)
                }
            }
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val cx = widthPx / 2f
        val cy = heightPx * 0.47f
        val radius = minOf(widthPx, heightPx) * 0.38f * globeZoom

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Deep space starfield
            stars.forEach { (sx, sy, sr) ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.25f + (sr / 4f) * 0.45f),
                    radius = sr,
                    center = Offset(sx * size.width, sy * size.height)
                )
            }

            // Outer 3D atmosphere halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF00E5FF).copy(alpha = 0.36f), Color(0xFF3B82F6).copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 1.28f
                ),
                radius = radius * 1.28f,
                center = Offset(cx, cy)
            )
            // Spherical Earth Ocean with sun specular highlight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF2563EB), Color(0xFF1E3A8A), Color(0xFF091B3A), Color(0xFF030816)),
                    center = Offset(cx - radius * 0.28f, cy - radius * 0.26f),
                    radius = radius * 1.48f
                ),
                radius = radius,
                center = Offset(cx, cy)
            )

            // Latitude & longitude 3D wireframe grid
            for (latGrid in -60..60 step 30) {
                val gridPath = Path()
                var started = false
                for (lonStep in -180..180 step 10) {
                    val p = projectEarthPoint(latGrid.toDouble(), lonStep.toDouble(), centerLatDeg, centerLonDeg, cx, cy, radius)
                    if (p != null) {
                        if (!started) { gridPath.moveTo(p.x, p.y); started = true } else gridPath.lineTo(p.x, p.y)
                    } else started = false
                }
                drawPath(gridPath, color = Color(0xFF38BDF8).copy(alpha = 0.18f), style = Stroke(width = 1.2f))
            }
            for (lonGrid in -150..180 step 30) {
                val meridianPath = Path()
                var started = false
                for (latStep in -80..80 step 8) {
                    val p = projectEarthPoint(latStep.toDouble(), lonGrid.toDouble(), centerLatDeg, centerLonDeg, cx, cy, radius)
                    if (p != null) {
                        if (!started) { meridianPath.moveTo(p.x, p.y); started = true } else meridianPath.lineTo(p.x, p.y)
                    } else started = false
                }
                drawPath(meridianPath, color = Color(0xFF38BDF8).copy(alpha = 0.14f), style = Stroke(width = 1f))
            }

            WORLD_CONTINENT_POLYGONS.forEach { (poly, isIndia) ->
                val path = Path()
                var moved = false
                poly.forEach { (pLat, pLon) ->
                    val proj = projectEarthPoint(pLat, pLon, centerLatDeg, centerLonDeg, cx, cy, radius)
                    if (proj != null) {
                        if (!moved) { path.moveTo(proj.x, proj.y); moved = true } else path.lineTo(proj.x, proj.y)
                    }
                }
                if (moved) {
                    path.close()
                    drawPath(
                        path,
                        color = if (isIndia) Color(0xFFFF9933).copy(alpha = 0.88f) else Color(0xFF15803D).copy(alpha = 0.72f)
                    )
                    drawPath(
                        path,
                        color = if (isIndia) Color(0xFFFFD54F) else Color(0xFF4ADE80).copy(alpha = 0.45f),
                        style = Stroke(width = if (isIndia) 2.5f else 1.2f)
                    )
                }
            }

            // Crisp atmospheric rim border
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 2f)
            )

            if (myLocationLat != null && myLocationLon != null) {
                projectEarthPoint(myLocationLat, myLocationLon, centerLatDeg, centerLonDeg, cx, cy, radius)?.let { mePt ->
                    drawCircle(color = Color(0xFF00E5FF).copy(alpha = 0.28f), radius = 24f, center = mePt)
                    drawCircle(color = Color(0xFF00E5FF), radius = 11f, center = mePt)
                    drawCircle(color = Color.White, radius = 5f, center = mePt)
                }
            }
        }

        // Compose overlay markers with real avatars + Online/Offline @username IDs on visible hemisphere
        users.take(28).forEach { u ->
            val pt = projectEarthPoint(u.lat, u.lon, centerLatDeg, centerLonDeg, cx, cy, radius)
            if (pt != null) {
                Surface(
                    onClick = { onSelectUser(u) },
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0A1020).copy(alpha = 0.92f),
                    border = BorderStroke(
                        1.3.dp,
                        if (u.isOnline) Color(0xFF00E676) else Color(0xFF64748B)
                    ),
                    shadowElevation = 6.dp,
                    modifier = Modifier.offset {
                        IntOffset((pt.x - 42).roundToInt(), (pt.y - 26).roundToInt())
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E293B))
                        ) {
                            coil.compose.AsyncImage(
                                model = u.avatarUrl.ifBlank {
                                    "https://ui-avatars.com/api/?name=${android.net.Uri.encode(u.username)}&background=1E293B&color=fff"
                                },
                                contentDescription = u.username,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (u.isOnline) Color(0xFF00E676) else Color(0xFF94A3B8))
                        )
                        Text(
                            text = "@${u.username.take(10)}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        posts.take(18).forEach { p ->
            val pt = projectEarthPoint(p.lat, p.lon, centerLatDeg, centerLonDeg, cx, cy, radius)
            if (pt != null) {
                Surface(
                    onClick = { onSelectPin(p) },
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFEE1D52),
                    border = BorderStroke(1.dp, Color.White),
                    shadowElevation = 5.dp,
                    modifier = Modifier.offset {
                        IntOffset((pt.x - 28).roundToInt(), (pt.y + 4).roundToInt())
                    }
                ) {
                    Text(
                        text = if (p.isVideo) "🎬 @${p.username.take(8)}" else "📷 @${p.username.take(8)}",
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Orthographic 3D Earth projection; returns null when point is on far hemisphere (hidden behind Earth).
 */
fun projectEarthPoint(
    latDeg: Double,
    lonDeg: Double,
    centerLatDeg: Float,
    centerLonDeg: Float,
    cx: Float,
    cy: Float,
    radius: Float
): Offset? {
    val rad = PI / 180.0
    val phi = latDeg * rad
    val lambda = lonDeg * rad
    val phi0 = centerLatDeg * rad
    val lambda0 = centerLonDeg * rad

    val cosC = sin(phi0) * sin(phi) + cos(phi0) * cos(phi) * cos(lambda - lambda0)
    if (cosC < 0.0) return null

    val x = cos(phi) * sin(lambda - lambda0)
    val y = cos(phi0) * sin(phi) - sin(phi0) * cos(phi) * cos(lambda - lambda0)
    return Offset(cx + (x * radius).toFloat(), cy - (y * radius).toFloat())
}

private val INDIA_CITY_POOL = listOf(
    Triple("New Delhi", 28.6139, 77.2090),
    Triple("Mumbai", 19.0760, 72.8777),
    Triple("Bengaluru", 12.9716, 77.5946),
    Triple("Patna", 25.5941, 85.1376),
    Triple("Jaipur", 26.9124, 75.7873),
    Triple("Lucknow", 26.8467, 80.9462),
    Triple("Kolkata", 22.5726, 88.3639),
    Triple("Hyderabad", 17.3850, 78.4867),
    Triple("Ahmedabad", 23.0225, 72.5714),
    Triple("Varanasi", 25.3176, 82.9739)
)

private fun spreadIndiaCityCoords(uid: String, idx: Int): Pair<Double, Double> {
    val hash = abs(uid.hashCode() + idx)
    val city = INDIA_CITY_POOL[hash % INDIA_CITY_POOL.size]
    val latJitter = ((hash % 40) - 20) * 0.012
    val lonJitter = (((hash / 7) % 40) - 20) * 0.012
    return (city.second + latJitter) to (city.third + lonJitter)
}

private fun cityLabelForCoords(coords: Pair<Double, Double>): String {
    val closest = INDIA_CITY_POOL.minByOrNull { abs(it.second - coords.first) + abs(it.third - coords.second) }
    return closest?.first ?: "India"
}

private fun resolveCoordsForLocationName(name: String): Pair<Double, Double>? {
    if (name.isBlank()) return null
    val lower = name.lowercase(Locale.ROOT)
    return when {
        "mumbai" in lower || "bombay" in lower -> 19.0760 to 72.8777
        "delhi" in lower || "new delhi" in lower || "noida" in lower || "gurgaon" in lower -> 28.6139 to 77.2090
        "bengaluru" in lower || "bangalore" in lower -> 12.9716 to 77.5946
        "hyderabad" in lower -> 17.3850 to 78.4867
        "chennai" in lower -> 13.0827 to 80.2707
        "kolkata" in lower -> 22.5726 to 88.3639
        "jaipur" in lower -> 26.9124 to 75.7873
        "ahmedabad" in lower || "surat" in lower -> 23.0225 to 72.5714
        "pune" in lower -> 18.5204 to 73.8567
        "lucknow" in lower -> 26.8467 to 80.9462
        "varanasi" in lower || "banaras" in lower -> 25.3176 to 82.9739
        "goa" in lower -> 15.2993 to 74.1240
        "patna" in lower || "bihar" in lower -> 25.5941 to 85.1376
        "chandigarh" in lower || "punjab" in lower -> 30.7333 to 76.7794
        "kerala" in lower || "kochi" in lower -> 9.9312 to 76.2673
        "dubai" in lower -> 25.2048 to 55.2708
        "london" in lower -> 51.5072 to -0.1276
        "new york" in lower -> 40.7128 to -74.0060
        "tokyo" in lower -> 35.6762 to 139.6503
        "india" in lower -> 20.5937 to 78.9629
        else -> 22.5 to 78.5
    }
}

private val WORLD_CONTINENT_POLYGONS: List<Pair<List<Pair<Double, Double>>, Boolean>> = listOf(
    listOf(
        35.5 to 74.5, 32.0 to 78.5, 28.0 to 89.0, 27.5 to 97.0,
        22.0 to 89.0, 16.0 to 81.5, 8.1 to 77.5, 15.0 to 73.8,
        23.5 to 68.2, 29.0 to 70.5
    ) to true,
    listOf(
        70.0 to 40.0, 72.0 to 130.0, 62.0 to 170.0, 42.0 to 142.0,
        22.0 to 114.0, 10.0 to 105.0, 1.3 to 103.8, 21.0 to 92.0,
        28.0 to 89.0, 35.5 to 74.5, 25.0 to 56.0, 13.0 to 44.0,
        36.0 to 36.0, 42.0 to 29.0
    ) to false,
    listOf(
        70.0 to 10.0, 70.0 to 40.0, 45.0 to 40.0, 41.0 to 29.0,
        36.0 to -6.0, 48.0 to -5.0, 58.0 to -6.0
    ) to false,
    listOf(
        36.0 to -6.0, 31.0 to 32.0, 12.0 to 44.0, 10.0 to 51.0,
        -12.0 to 40.0, -34.5 to 20.0, -18.0 to 12.0, 5.0 to 8.0,
        14.0 to -17.0
    ) to false,
    listOf(
        70.0 to -165.0, 72.0 to -60.0, 45.0 to -65.0, 25.0 to -80.0,
        15.0 to -87.0, 18.0 to -103.0, 32.0 to -117.0, 58.0 to -138.0
    ) to false,
    listOf(
        11.0 to -75.0, 5.0 to -52.0, -6.0 to -35.0, -23.0 to -43.0,
        -54.0 to -68.0, -40.0 to -73.0, -5.0 to -81.0
    ) to false,
    listOf(
        -11.0 to 130.0, -12.0 to 143.0, -28.0 to 153.5, -38.0 to 145.0,
        -35.0 to 116.0, -22.0 to 114.0
    ) to false
)
