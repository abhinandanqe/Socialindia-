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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun World3DMapScreen(
    onBack: () -> Unit,
    onOpenPostOrVideo: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenChat: (String) -> Unit = {}
) {
    val context = LocalContext.current
    // Map layer & filter state
    var isSatelliteLayer by remember { mutableStateOf(false) }
    var mapStyleMode by remember { mutableStateOf("light") } // light, dark, sat
    var mapCenterLat by remember { mutableStateOf(20.5937) }
    var mapCenterLon by remember { mutableStateOf(78.9629) }
    var mapZoom by remember { mutableStateOf(4.2) }
    var activeFilter by remember { mutableStateOf("ALL") } // ALL, ONLINE, OFFLINE, POSTS
    var searchUserQuery by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }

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

    val fetchCurrentDeviceLocation: () -> Unit = {
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .lastLocation
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        myLocationLat = loc.latitude
                        myLocationLon = loc.longitude
                        mapCenterLat = loc.latitude
                        mapCenterLon = loc.longitude
                        mapZoom = 13.0
                        Toast.makeText(context, "Map centered on your location", Toast.LENGTH_SHORT).show()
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
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    isLoadingPins = false
                    return@addSnapshotListener
                }
                if (snap != null) {
                    latestPosts = snap.documents.mapNotNull { doc ->
                        if (doc.getBoolean("isDeleted") == true || doc.getBoolean("isArchived") == true || doc.getBoolean("isRemovedByAdmin") == true || doc.getBoolean("isAuthorBanned") == true) {
                            return@mapNotNull null
                        }
                        val lat = (doc.get("latitude") as? Number)?.toDouble() ?: 0.0
                        val lon = (doc.get("longitude") as? Number)?.toDouble() ?: 0.0
                        val locName = doc.getString("locationName").orEmpty()
                        val resolvedCoords = if (lat in -85.0..85.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0))
                            lat to lon else resolveCoordsForLocationName(locName)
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
                            likesCount = ((doc.get("likesCount") as? Number)?.toLong() ?: 0L).toInt()
                        )
                    }
                    mergeUsersAndPosts()
                }
            }

        val usersReg = db.collection("users")
            .whereEqualTo("shareLocationOnMap", true)
            .limit(120)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    isLoadingPins = false
                    return@addSnapshotListener
                }
                if (snap != null) {
                    val now = System.currentTimeMillis()
                    latestUsersRaw = snap.documents.mapIndexedNotNull { _, doc ->
                        if (doc.getBoolean("isPrivate") == true || doc.getBoolean("isPrivateAccount") == true)
                            return@mapIndexedNotNull null
                        if (com.example.security.AccountSuspensionManager.isPubliclyHiddenStatus(
                                doc.getBoolean("isBanned") ?: false,
                                doc.getString("accountStatus"),
                                (doc.get("suspendedUntil") as? Number)?.toLong() ?: 0L
                            )
                        ) return@mapIndexedNotNull null
                        val uid = doc.id
                        val username = doc.getString("username").orEmpty().ifBlank { "user_${uid.take(5)}" }
                        val locVis = com.example.utils.MapLocationPrivacy.let {
                            com.example.utils.MapLocationVisibility.fromFirestore(doc.getString("locationVisibility"))
                        }
                        if (doc.getString("locationVisibility") != null && locVis == com.example.utils.MapLocationVisibility.NO_ONE) {
                            return@mapIndexedNotNull null
                        }
                        val expiresAtMs = com.example.utils.coerceTimestampMillis(doc.get("locationExpiresAt"))
                        if (com.example.utils.MapLocationPrivacy.isLocationExpired(expiresAtMs, now)) {
                            return@mapIndexedNotNull null
                        }
                        val isApprox = doc.getBoolean("approximateLocation") ?: false
                        val lat = com.example.utils.MapLocationPrivacy.applyPrecision(
                            (doc.get("latitude") as? Number)?.toDouble() ?: 0.0,
                            isApprox
                        )
                        val lon = com.example.utils.MapLocationPrivacy.applyPrecision(
                            (doc.get("longitude") as? Number)?.toDouble() ?: 0.0,
                            isApprox
                        )
                        val locName = doc.getString("locationName")
                            ?: doc.getString("city")
                            ?: doc.getString("country")
                            ?: ""
                        val status = doc.getString("status")
                        val isOnlineFlag = doc.getBoolean("isOnline")
                        val lastSeen = com.example.utils.coerceTimestampMillis(doc.get("lastSeen"))
                            ?: com.example.utils.coerceTimestampMillis(doc.get("last_seen"))
                            ?: 0L
                        val onlineNow = resolveUserOnlineState(status, isOnlineFlag, lastSeen, now)
                        if (lat !in -85.0..85.0 || lon !in -180.0..180.0 || (lat == 0.0 && lon == 0.0)) return@mapIndexedNotNull null
                        val coords = lat to lon
                        WorldMapUserMarker(
                            userId = uid,
                            username = username,
                            displayName = doc.getString("displayName").orEmpty().ifBlank { username },
                            avatarUrl = doc.getString("avatarUrl")?.ifBlank { null } ?: doc.getString("profilePicUrl").orEmpty(),
                            bio = doc.getString("bio").orEmpty(),
                            locationName = locName,
                            lat = coords.first,
                            lon = coords.second,
                            isOnline = onlineNow,
                            lastSeenMs = lastSeen,
                            isVerified = doc.getBoolean("isVerified") ?: false,
                            followersCount = ((doc.get("followerCount") as? Number)?.toLong() ?: 0L).toInt()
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

    val onlineTotalCount = remember(userMarkers) { userMarkers.count { it.isOnline } }
    val offlineTotalCount = remember(userMarkers) { userMarkers.count { !it.isOnline } }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("world_3d_map_screen"),
        color = when (mapStyleMode) {
            "dark" -> Color(0xFF0F172A)
            "sat" -> Color(0xFF0B1726)
            else -> Color(0xFFB3D9F2)
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NativeSlippyOpenWorldMap(
                styleMode = mapStyleMode,
                centerLat = mapCenterLat,
                centerLon = mapCenterLon,
                zoom = mapZoom,
                users = filteredUsers,
                posts = filteredPosts,
                myLat = myLocationLat,
                myLon = myLocationLon,
                onCameraChange = { lat, lon, z ->
                    mapCenterLat = lat
                    mapCenterLon = lon
                    mapZoom = z
                },
                onUserClick = { u ->
                    selectedPin = null
                    selectedUser = u
                    mapCenterLat = u.lat
                    mapCenterLon = u.lon
                },
                onPostClick = { p ->
                    selectedUser = null
                    selectedPin = p
                    mapCenterLat = p.lat
                    mapCenterLon = p.lon
                }
            )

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
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, Color(0xFF0F172A).copy(alpha = 0.08f)),
                    shadowElevation = 4.dp,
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
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color(0xFF0F172A))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "World Map",
                                    color = Color(0xFF0F172A),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "$onlineTotalCount online · ${creatorPins.size} reels · ${userMarkers.size} people",
                                    color = Color(0xFF0284C7),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            var showMapPrivacyDialog by remember { mutableStateOf(false) }
                            var showMapOnboarding by remember {
                                mutableStateOf(
                                    !context.getSharedPreferences("map_prefs", android.content.Context.MODE_PRIVATE)
                                        .getBoolean("onboarding_seen", false)
                                )
                            }
                            if (showMapOnboarding) {
                                AlertDialog(
                                    onDismissRequest = {
                                        showMapOnboarding = false
                                        context.getSharedPreferences("map_prefs", android.content.Context.MODE_PRIVATE)
                                            .edit().putBoolean("onboarding_seen", true).apply()
                                    },
                                    title = { Text("See what everyone's up to", fontWeight = FontWeight.Bold) },
                                    text = {
                                        Text(
                                            "Explore public creator pins and friend check-ins on a live map. Your location is private ('No one') by default until you choose to share.",
                                            fontSize = 13.5.sp
                                        )
                                    },
                                    confirmButton = {
                                        Button(onClick = {
                                            showMapOnboarding = false
                                            context.getSharedPreferences("map_prefs", android.content.Context.MODE_PRIVATE)
                                                .edit().putBoolean("onboarding_seen", true).apply()
                                        }) {
                                            Text("Next")
                                        }
                                    }
                                )
                            }
                            if (showMapPrivacyDialog) {
                                val mapPrefs = remember { context.getSharedPreferences("map_prefs", android.content.Context.MODE_PRIVATE) }
                                var selectedVis by remember {
                                    mutableStateOf(
                                        com.example.utils.MapLocationVisibility.fromFirestore(
                                            mapPrefs.getString("location_visibility", com.example.utils.MapLocationVisibility.NO_ONE.firestoreValue)
                                        )
                                    )
                                }
                                var approximateEnabled by remember {
                                    mutableStateOf(mapPrefs.getBoolean("approximate_location", true))
                                }
                                AlertDialog(
                                    onDismissRequest = { showMapPrivacyDialog = false },
                                    title = { Text("Who can see your location", fontWeight = FontWeight.Bold) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            com.example.utils.MapLocationVisibility.entries.forEach { vis ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { selectedVis = vis }
                                                        .padding(vertical = 4.dp)
                                                ) {
                                                    RadioButton(selected = selectedVis == vis, onClick = { selectedVis = vis })
                                                    Text(vis.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                                }
                                            }
                                            HorizontalDivider()
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("Approximate location", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text("Auto-expires after 24 hours", fontSize = 11.sp, color = Color.Gray)
                                                }
                                                Switch(checked = approximateEnabled, onCheckedChange = { approximateEnabled = it })
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        Button(onClick = {
                                            val sharing = selectedVis != com.example.utils.MapLocationVisibility.NO_ONE
                                            mapPrefs.edit()
                                                .putString("location_visibility", selectedVis.firestoreValue)
                                                .putBoolean("approximate_location", approximateEnabled)
                                                .apply()
                                            val uid = com.example.model.RepositoryManager.getCurrentUserId()
                                            if (uid.isNotBlank()) {
                                                com.example.model.RepositoryManager.firestore.collection("users").document(uid).set(
                                                    mapOf(
                                                        "shareLocationOnMap" to sharing,
                                                        "locationVisibility" to selectedVis.firestoreValue,
                                                        "approximateLocation" to approximateEnabled,
                                                        "locationExpiresAt" to if (sharing) com.example.utils.MapLocationPrivacy.computeExpiryMillis() else 0L
                                                    ),
                                                    com.google.firebase.firestore.SetOptions.merge()
                                                )
                                            }
                                            Toast.makeText(
                                                context,
                                                if (sharing) "Location visible to ${selectedVis.label} (24h)" else "Location sharing turned off",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            showMapPrivacyDialog = false
                                        }) {
                                            Text("Save")
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = {
                                            val uid = com.example.model.RepositoryManager.getCurrentUserId()
                                            mapPrefs.edit().putString("location_visibility", com.example.utils.MapLocationVisibility.NO_ONE.firestoreValue).apply()
                                            if (uid.isNotBlank()) {
                                                com.example.model.RepositoryManager.firestore.collection("users").document(uid).set(
                                                    mapOf(
                                                        "shareLocationOnMap" to false,
                                                        "locationVisibility" to com.example.utils.MapLocationVisibility.NO_ONE.firestoreValue,
                                                        "locationExpiresAt" to 0L
                                                    ),
                                                    com.google.firebase.firestore.SetOptions.merge()
                                                )
                                            }
                                            Toast.makeText(context, "Stopped sharing location", Toast.LENGTH_SHORT).show()
                                            showMapPrivacyDialog = false
                                        }) {
                                            Text("Stop sharing", color = Color(0xFFDC2626))
                                        }
                                    }
                                )
                            }
                            IconButton(
                                onClick = { showMapPrivacyDialog = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Security,
                                    contentDescription = "Who can see your location",
                                    tint = Color(0xFF0F172A),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { showSearchBar = !showSearchBar },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                    contentDescription = "Search user ID or city",
                                    tint = Color(0xFF0F172A),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    mapStyleMode = when (mapStyleMode) {
                                        "light" -> "dark"
                                        "dark" -> "sat"
                                        else -> "light"
                                    }
                                    isSatelliteLayer = mapStyleMode == "sat"
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = when (mapStyleMode) {
                                        "sat" -> Color(0xFF0A84FF).copy(alpha = 0.18f)
                                        "dark" -> Color(0xFF0F172A).copy(alpha = 0.85f)
                                        else -> Color(0xFF0F172A).copy(alpha = 0.08f)
                                    }
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    when (mapStyleMode) {
                                        "sat" -> Icons.Default.SatelliteAlt
                                        "dark" -> Icons.Default.DarkMode
                                        else -> Icons.Default.Map
                                    },
                                    contentDescription = "Map style: Light / Dark / Satellite",
                                    tint = when (mapStyleMode) {
                                        "sat" -> Color(0xFF0A84FF)
                                        "dark" -> Color.White
                                        else -> Color(0xFF0F172A)
                                    },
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
                        placeholder = { Text("Search @user_id or city on map...", color = Color(0xFF64748B), fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.PersonSearch, contentDescription = null, tint = Color(0xFF0A84FF), modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.96f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.92f),
                            focusedTextColor = Color(0xFF0F172A),
                            unfocusedTextColor = Color(0xFF0F172A),
                            focusedBorderColor = Color(0xFF0A84FF),
                            unfocusedBorderColor = Color(0xFF0F172A).copy(alpha = 0.12f)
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
                        Triple("ALL", "🌍 All (${userMarkers.size})", Color(0xFF0284C7)),
                        Triple("ONLINE", "🟢 Online ($onlineTotalCount)", Color(0xFF059669)),
                        Triple("OFFLINE", "⚪ Offline ($offlineTotalCount)", Color(0xFF475569)),
                        Triple("POSTS", "🎬 Reels (${creatorPins.size})", Color(0xFFE11D48))
                    )
                    items(chips, key = { it.first }) { (key, label, tint) ->
                        val active = activeFilter == key
                        Surface(
                            onClick = { activeFilter = key },
                            shape = RoundedCornerShape(20.dp),
                            color = if (active) tint else Color.White.copy(alpha = 0.94f),
                            border = BorderStroke(
                                1.dp,
                                if (active) tint else Color(0xFF0F172A).copy(alpha = 0.14f)
                            ),
                            shadowElevation = if (active) 3.dp else 2.dp
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else Color(0xFF0F172A),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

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
                                mapZoom = (mapZoom + 1.0).coerceIn(
                                    com.example.utils.WebMercatorProjection.MIN_ZOOM,
                                    com.example.utils.WebMercatorProjection.MAX_ZOOM
                                )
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
                                mapZoom = (mapZoom - 1.0).coerceIn(
                                    com.example.utils.WebMercatorProjection.MIN_ZOOM,
                                    com.example.utils.WebMercatorProjection.MAX_ZOOM
                                )
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom Out", tint = Color.White)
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
                                    mapCenterLat = u.lat
                                    mapCenterLon = u.lon
                                    mapZoom = 14.0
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

internal fun buildWorldMapHtml(
    isSatellite: Boolean,
    inlineCss: String = "",
    inlineJs: String = ""
): String {
    val cssBlock = if (inlineCss.isNotBlank()) {
        "<style>$inlineCss</style>"
    } else {
        "<link href=\"https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css\" rel=\"stylesheet\" />"
    }
    val safeInlineJs = inlineJs.replace("</script>", "<\\/script>")
    val jsLoader = if (safeInlineJs.isNotBlank()) {
        "<script>$safeInlineJs</script>\n<script>window._siLeafletReady = function(cb, fail){ if (typeof L !== 'undefined') { cb(); } else { fail && fail(); } };</script>"
    } else {
        """
<script>
  window._siLeafletReady = function(onReady, onAllFailed) {
    const urls = [
      'https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js',
      'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js',
      'https://socialindia-l.github.io/assets/leaflet/leaflet.js'
    ];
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
</script>
        """.trimIndent()
    }
    return """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
$cssBlock
<style>
  html, body { margin:0; padding:0; width:100vw; height:100vh; background:#CAE3F4; overflow:hidden; font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif; touch-action:none; }
  #map { position:fixed; top:0; left:0; right:0; bottom:0; width:100vw; height:100vh; background:#CAE3F4; }
  .si-user-pin { display:flex; align-items:center; gap:5px; background:rgba(255,255,255,0.96); color:#0F172A; border-radius:20px; padding:3px 9px 3px 4px; border:1.5px solid #CBD5E1; box-shadow:0 4px 14px rgba(15,23,42,0.18); cursor:pointer; }
  .si-user-pin.online { border-color:#10B981; }
  .si-dot { width:8px; height:8px; border-radius:50%; background:#94A3B8; flex-shrink:0; }
  .si-user-pin.online .si-dot { background:#10B981; box-shadow:0 0 8px rgba(16,185,129,0.7); }
  .si-avatar { width:20px; height:20px; border-radius:50%; object-fit:cover; background:#E2E8F0; border:1px solid #fff; flex-shrink:0; }
  .si-handle { font-size:11px; font-weight:700; white-space:nowrap; color:#0F172A; }
  .si-post-pin { background:#E11D48; color:#fff; border-radius:14px; padding:3px 8px; font-size:10px; font-weight:800; border:1.5px solid #fff; box-shadow:0 3px 10px rgba(225,29,72,0.4); white-space:nowrap; cursor:pointer; }
  .si-me-dot { width:16px; height:16px; border-radius:50%; background:#0A84FF; border:3px solid #fff; box-shadow:0 0 12px rgba(10,132,255,0.7); }
  .leaflet-div-icon { background:transparent !important; border:none !important; }
  .leaflet-control-attribution { background:rgba(255,255,255,0.85) !important; color:#475569 !important; font-size:9px !important; border-radius:6px 0 0 0; }
</style>
</head>
<body>
<div id="map"></div>
$jsLoader
<script>
  let latestMarkersState = { users: [], posts: [], myLat: null, myLon: null };
  let isSatState = ${if (isSatellite) "true" else "false"};
  let currentMode = isSatState ? 'sat' : 'light';
  let notifiedReady = false;
  let hasAnyTile = false;

  function notifyReadyOnce() {
    hasAnyTile = true;
    if (!notifiedReady) {
      notifiedReady = true;
      try { AndroidMapBridge.onMapLoaded(); } catch (e) {}
    }
  }

  function startMap() {
    window._siLeafletReady(function() {
      try {
        if (typeof L === 'undefined') { AndroidMapBridge.onMapError(); return; }
        const mapEl = document.getElementById('map');
        mapEl.innerHTML = '';
        const lMap = L.map('map', {
          zoomControl: false,
          worldCopyJump: true,
          fadeAnimation: true,
          preferCanvas: true,
          minZoom: 2,
          maxZoom: 18
        }).setView([20.5937, 78.9629], 5);

        lMap.attributionControl.setPrefix(false);
        lMap.attributionControl.addAttribution('© Esri · © CARTO · © OpenStreetMap');

        // Colorful, real Open World Map tiles (oceans, countries, India states, highways, labels)
        const lightStreetLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}', { maxZoom: 18 });
        const cartoVoyagerLayer = L.tileLayer('https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png', { subdomains: 'abcd', maxZoom: 19 });
        const osmStreetLayer = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 });

        // Dark mode world map tiles
        const cartoDarkLayer = L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png', { subdomains: 'abcd', maxZoom: 19 });
        const darkBaseLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}', { maxZoom: 16 });
        const darkRefLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}', { maxZoom: 16 });

        // Satellite world map tiles
        const satLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}', { maxZoom: 18 });
        const refLayer = L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}', { maxZoom: 18 });

        let errLight = 0, errVoyager = 0, errOsm = 0, errDark = 0, errSat = 0;
        [lightStreetLayer, cartoVoyagerLayer, osmStreetLayer, cartoDarkLayer, darkBaseLayer, satLayer].forEach(layer => {
          layer.on('tileload', function(e) {
            if (!e.tile || e.tile.naturalWidth > 0) notifyReadyOnce();
          });
        });

        lightStreetLayer.on('tileerror', () => {
          errLight++;
          if (!hasAnyTile && errLight >= 3 && currentMode === 'light' && !lMap.hasLayer(cartoVoyagerLayer)) {
            if (lMap.hasLayer(lightStreetLayer)) lMap.removeLayer(lightStreetLayer);
            cartoVoyagerLayer.addTo(lMap);
          }
        });
        cartoVoyagerLayer.on('tileerror', () => {
          errVoyager++;
          if (!hasAnyTile && errVoyager >= 3 && currentMode === 'light' && !lMap.hasLayer(osmStreetLayer)) {
            if (lMap.hasLayer(cartoVoyagerLayer)) lMap.removeLayer(cartoVoyagerLayer);
            osmStreetLayer.addTo(lMap);
          }
        });
        osmStreetLayer.on('tileerror', () => {
          errOsm++;
          if (!hasAnyTile && errOsm >= 4) {
            try { AndroidMapBridge.onMapError(); } catch (e) {}
          }
        });
        cartoDarkLayer.on('tileerror', () => {
          errDark++;
          if (!hasAnyTile && errDark >= 3 && currentMode === 'dark' && !lMap.hasLayer(darkBaseLayer)) {
            if (lMap.hasLayer(cartoDarkLayer)) lMap.removeLayer(cartoDarkLayer);
            darkBaseLayer.addTo(lMap);
            darkRefLayer.addTo(lMap);
          }
        });
        satLayer.on('tileerror', () => {
          errSat++;
          if (!hasAnyTile && errSat >= 4 && currentMode === 'sat' && !lMap.hasLayer(lightStreetLayer)) {
            if (lMap.hasLayer(satLayer)) lMap.removeLayer(satLayer);
            if (lMap.hasLayer(refLayer)) lMap.removeLayer(refLayer);
            lightStreetLayer.addTo(lMap);
          }
        });

        if (isSatState) {
          satLayer.addTo(lMap);
          refLayer.addTo(lMap);
        } else {
          lightStreetLayer.addTo(lMap);
        }

        // Prevent Android OEM WebView 0x0 viewport blank render bug
        [100, 350, 800, 1500].forEach(ms => setTimeout(() => { try { lMap.invalidateSize(true); } catch (e) {} }, ms));
        window.addEventListener('resize', () => { try { lMap.invalidateSize(true); } catch (e) {} });

        let lMarkers = [];
        window.setMapStyle = function(mode) {
          const allLayers = [satLayer, refLayer, lightStreetLayer, cartoVoyagerLayer, osmStreetLayer, cartoDarkLayer, darkBaseLayer, darkRefLayer];
          allLayers.forEach(layer => { if (lMap.hasLayer(layer)) lMap.removeLayer(layer); });
          if (mode === true || mode === 'sat') {
            currentMode = 'sat';
            isSatState = true;
            mapEl.style.background = '#0B1726';
            satLayer.addTo(lMap);
            refLayer.addTo(lMap);
          } else if (mode === 'dark') {
            currentMode = 'dark';
            isSatState = false;
            mapEl.style.background = '#111827';
            cartoDarkLayer.addTo(lMap);
          } else {
            currentMode = 'light';
            isSatState = false;
            mapEl.style.background = '#CAE3F4';
            lightStreetLayer.addTo(lMap);
          }
          setTimeout(() => { try { lMap.invalidateSize(true); } catch (e) {} }, 120);
        };
        window.zoomMapBy = function(delta) { lMap.setZoom(Math.min(18, Math.max(2, lMap.getZoom() + delta))); };
        window.flyToLocation = function(lat, lon, z) { lMap.flyTo([lat, lon], z || 12, { duration: 0.9 }); };
        window.updateWorldMarkers = function(users, posts, myLat, myLon) {
          latestMarkersState = { users: users || [], posts: posts || [], myLat, myLon };
          lMarkers.forEach(m => lMap.removeLayer(m));
          lMarkers = [];
          if (myLat !== null && myLon !== null) {
            const ic = L.divIcon({ className: 'leaflet-div-icon', html: '<div class="si-me-dot"></div>', iconSize: [16, 16] });
            lMarkers.push(L.marker([myLat, myLon], { icon: ic }).addTo(lMap));
          }
          (users || []).forEach(u => {
            const html = document.createElement('div');
            html.className = 'si-user-pin ' + (u.isOnline ? 'online' : 'offline');
            if (u.avatarUrl) {
              const img = document.createElement('img');
              img.className = 'si-avatar';
              img.src = u.avatarUrl;
              img.onerror = function() { this.style.display = 'none'; };
              html.appendChild(img);
            }
            const dot = document.createElement('span');
            dot.className = 'si-dot';
            html.appendChild(dot);
            const label = document.createElement('span');
            label.className = 'si-handle';
            label.textContent = '@' + u.username;
            html.appendChild(label);
            const mk = L.marker([u.lat, u.lon], { icon: L.divIcon({ className: 'leaflet-div-icon', html }) }).addTo(lMap);
            mk.on('click', () => AndroidMapBridge.onUserPinClick(u.userId));
            lMarkers.push(mk);
          });
          (posts || []).forEach(p => {
            const html = document.createElement('div');
            html.className = 'si-post-pin';
            html.textContent = (p.isVideo ? '🎬 ' : '📷 ') + '@' + p.username;
            const mk = L.marker([p.lat, p.lon], { icon: L.divIcon({ className: 'leaflet-div-icon', html }) }).addTo(lMap);
            mk.on('click', () => AndroidMapBridge.onVideoPinClick(p.postId));
            lMarkers.push(mk);
          });
        };
        window.updateWorldMarkers(latestMarkersState.users, latestMarkersState.posts, latestMarkersState.myLat, latestMarkersState.myLon);
      } catch (e) {
        try { AndroidMapBridge.onMapError(); } catch (err) {}
      }
    }, function() {
      try { AndroidMapBridge.onMapError(); } catch (err) {}
    });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', startMap);
  } else {
    startMap();
  }
</script>
</body>
</html>
    """.trimIndent()
}

/**
 * Interactive offline/fallback Open World Map canvas rendered using equirectangular continents,
 * ocean gradient, coordinate grid, and clickable live user/reel pins when tile servers are unreachable.
 */
@Composable
private fun NativeOpenWorldMapFallback(
    users: List<WorldMapUserMarker>,
    posts: List<CreatorMapPin>,
    onUserClick: (WorldMapUserMarker) -> Unit,
    onPostClick: (CreatorMapPin) -> Unit,
    onRetryLiveMap: () -> Unit
) {
    var centerLat by remember { mutableFloatStateOf(20.59f) }
    var centerLon by remember { mutableFloatStateOf(78.96f) }
    var zoom by remember { mutableFloatStateOf(1.6f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFB3D9F2), Color(0xFFD4ECFA), Color(0xFFB3D9F2))
                )
            )
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                    centerLon = (centerLon - pan.x / (3.2f * zoom)).coerceIn(-180f, 180f)
                    centerLat = (centerLat + pan.y / (3.2f * zoom)).coerceIn(-65f, 75f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun proj(lat: Double, lon: Double): Offset {
                val dx = (lon - centerLon).toFloat() * (w / 360f) * zoom
                val dy = (centerLat - lat).toFloat() * (h / 180f) * zoom
                return Offset(w / 2f + dx, h / 2f + dy)
            }
            // Lat/Lon subtle graticule
            val gridColor = Color(0xFF0F172A).copy(alpha = 0.08f)
            for (lat in -60..60 step 20) {
                val y = proj(lat.toDouble(), centerLon.toDouble()).y
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            for (lon in -180..180 step 30) {
                val x = proj(centerLat.toDouble(), lon.toDouble()).x
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
            // Continents + highlighted India
            WORLD_CONTINENT_POLYGONS.forEach { (pts, isIndia) ->
                if (pts.size >= 3) {
                    val path = Path()
                    val first = proj(pts.first().first, pts.first().second)
                    path.moveTo(first.x, first.y)
                    pts.drop(1).forEach { (lat, lon) ->
                        val p = proj(lat, lon)
                        path.lineTo(p.x, p.y)
                    }
                    path.close()
                    drawPath(
                        path = path,
                        color = if (isIndia) Color(0xFF86EFAC) else Color(0xFFE2E8F0)
                    )
                    drawPath(
                        path = path,
                        color = if (isIndia) Color(0xFF15803D) else Color(0xFF64748B),
                        style = Stroke(width = if (isIndia) 2.2f else 1.4f)
                    )
                }
            }
            // Render clickable-area dots for live pins
            users.forEach { u ->
                val p = proj(u.lat, u.lon)
                drawCircle(
                    color = if (u.isOnline) Color(0xFF10B981) else Color(0xFF334155),
                    radius = 10f,
                    center = p
                )
                drawCircle(color = Color.White, radius = 10f, center = p, style = Stroke(width = 3f))
            }
            posts.forEach { post ->
                val p = proj(post.lat, post.lon)
                drawCircle(color = Color(0xFFE11D48), radius = 11f, center = p)
                drawCircle(color = Color.White, radius = 11f, center = p, style = Stroke(width = 3f))
            }
        }

        // Bottom retry pill + quick count info
        Surface(
            color = Color.White.copy(alpha = 0.95f),
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 22.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Default.WifiOff, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "Offline World Map",
                        color = Color(0xFF0F172A),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live map tiles couldn't load — tap Retry",
                        color = Color(0xFF64748B),
                        fontSize = 10.5.sp
                    )
                }
                Button(
                    onClick = onRetryLiveMap,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * 100% Native Jetpack Compose Slippy Tile Open World Map (EPSG:3857).
 * Uses Coil AsyncImage with User-Agent header, memory+disk caching, and automatic
 * per-tile failover (Esri World_Street_Map -> CartoDB Voyager -> OpenStreetMap;
 * Dark: CartoDB Dark Matter -> Esri Dark Gray; Sat: Esri World Imagery).
 * Zero WebView / JavaScript dependency — immune to Android OEM WebView blank screens.
 */
@Composable
private fun NativeSlippyOpenWorldMap(
    styleMode: String,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    users: List<WorldMapUserMarker>,
    posts: List<CreatorMapPin>,
    myLat: Double?,
    myLon: Double?,
    onCameraChange: (lat: Double, lon: Double, zoom: Double) -> Unit,
    onUserClick: (WorldMapUserMarker) -> Unit,
    onPostClick: (CreatorMapPin) -> Unit
) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val latestLat by rememberUpdatedState(centerLat)
    val latestLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnCameraChange by rememberUpdatedState(onCameraChange)

    val oceanColor = when (styleMode) {
        "dark" -> Color(0xFF0F172A)
        "sat" -> Color(0xFF0B1726)
        else -> Color(0xFFB3D9F2)
    }
    val landColor = when (styleMode) {
        "dark" -> Color(0xFF1E293B)
        "sat" -> Color(0xFF1F3A2C)
        else -> Color(0xFFE5EEF5)
    }
    val borderColor = when (styleMode) {
        "dark" -> Color(0xFF334155)
        "sat" -> Color(0xFF365344)
        else -> Color(0xFF94A3B8)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(oceanColor)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val oldZoom = latestZoom
                    val newZoom = (oldZoom + kotlin.math.ln(gestureZoom.toDouble()) / kotlin.math.ln(2.0))
                        .coerceIn(
                            com.example.utils.WebMercatorProjection.MIN_ZOOM,
                            com.example.utils.WebMercatorProjection.MAX_ZOOM
                        )
                    val cx = com.example.utils.WebMercatorProjection.lonToWorldX(latestLon, newZoom) - pan.x
                    val cy = com.example.utils.WebMercatorProjection.latToWorldY(latestLat, newZoom) - pan.y
                    val newLon = com.example.utils.WebMercatorProjection.worldXToLon(cx, newZoom)
                    val newLat = com.example.utils.WebMercatorProjection.worldYToLat(cy, newZoom)
                    latestOnCameraChange(newLat, newLon, newZoom)
                }
            }
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val zInt = zoom.toInt().coerceIn(2, 18)
        val fractionalScale = Math.pow(2.0, zoom - zInt).toFloat()
        val renderedTilePx = (com.example.utils.WebMercatorProjection.TILE_SIZE * fractionalScale).toFloat()
        val renderedTileDp = with(density) { renderedTilePx.toDp() }
        val maxTileIndex = 1 shl zInt

        val centerWorldX = com.example.utils.WebMercatorProjection.lonToWorldX(centerLon, zoom)
        val centerWorldY = com.example.utils.WebMercatorProjection.latToWorldY(centerLat, zoom)
        val baseCenterX = com.example.utils.WebMercatorProjection.lonToWorldX(centerLon, zInt.toDouble())
        val baseCenterY = com.example.utils.WebMercatorProjection.latToWorldY(centerLat, zInt.toDouble())

        val halfBaseW = (widthPx / fractionalScale) / 2f
        val halfBaseH = (heightPx / fractionalScale) / 2f
        val txRange = com.example.utils.WebMercatorProjection.tileIndexRange(baseCenterX, halfBaseW * 2f)
        val tyRange = com.example.utils.WebMercatorProjection.tileIndexRange(baseCenterY, halfBaseH * 2f)

        // Instant vector continent underlay visible within 16ms even before tiles download
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gridCol = if (styleMode == "light") Color(0xFF0F172A).copy(alpha = 0.05f) else Color.White.copy(alpha = 0.05f)
            for (lat in -60..60 step 20) {
                val py = (com.example.utils.WebMercatorProjection.latToWorldY(lat.toDouble(), zoom) - centerWorldY + heightPx / 2.0).toFloat()
                if (py in 0f..heightPx) drawLine(gridCol, Offset(0f, py), Offset(widthPx, py), strokeWidth = 1f)
            }
            for (lon in -180..180 step 30) {
                val px = (com.example.utils.WebMercatorProjection.lonToWorldX(lon.toDouble(), zoom) - centerWorldX + widthPx / 2.0).toFloat()
                if (px in 0f..widthPx) drawLine(gridCol, Offset(px, 0f), Offset(px, heightPx), strokeWidth = 1f)
            }
            WORLD_CONTINENT_POLYGONS.forEach { (pts, isIndia) ->
                if (pts.size >= 3) {
                    val path = Path()
                    val firstX = (com.example.utils.WebMercatorProjection.lonToWorldX(pts.first().second, zoom) - centerWorldX + widthPx / 2.0).toFloat()
                    val firstY = (com.example.utils.WebMercatorProjection.latToWorldY(pts.first().first, zoom) - centerWorldY + heightPx / 2.0).toFloat()
                    path.moveTo(firstX, firstY)
                    pts.drop(1).forEach { (lat, lon) ->
                        val px = (com.example.utils.WebMercatorProjection.lonToWorldX(lon, zoom) - centerWorldX + widthPx / 2.0).toFloat()
                        val py = (com.example.utils.WebMercatorProjection.latToWorldY(lat, zoom) - centerWorldY + heightPx / 2.0).toFloat()
                        path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(path = path, color = if (isIndia && styleMode == "light") Color(0xFFD7ECD9) else landColor)
                    drawPath(path = path, color = borderColor, style = Stroke(width = 1.5f))
                }
            }
        }

        // Live XYZ Open World Map tiles rendered via Coil with per-tile failover
        for (ty in tyRange) {
            if (ty < 0 || ty >= maxTileIndex) continue
            for (tx in txRange) {
                val tileLeftPx = ((tx * com.example.utils.WebMercatorProjection.TILE_SIZE - baseCenterX) * fractionalScale + widthPx / 2.0).toFloat()
                val tileTopPx = ((ty * com.example.utils.WebMercatorProjection.TILE_SIZE - baseCenterY) * fractionalScale + heightPx / 2.0).toFloat()
                key(styleMode, zInt, tx, ty) {
                    SlippyMapTileImage(
                        styleMode = styleMode,
                        z = zInt,
                        tx = tx,
                        ty = ty,
                        modifier = Modifier
                            .offset { IntOffset(tileLeftPx.roundToInt(), tileTopPx.roundToInt()) }
                            .size(renderedTileDp + 0.5.dp) // prevent hairline tile seams
                    )
                }
            }
        }

        // Helper to project lat/lon -> screen px for Compose pins
        fun screenOffset(lat: Double, lon: Double): Offset {
            val worldWidth = Math.pow(2.0, zoom) * com.example.utils.WebMercatorProjection.TILE_SIZE
            var dx = com.example.utils.WebMercatorProjection.lonToWorldX(lon, zoom) - centerWorldX
            if (dx > worldWidth / 2.0) dx -= worldWidth
            if (dx < -worldWidth / 2.0) dx += worldWidth
            val dy = com.example.utils.WebMercatorProjection.latToWorldY(lat, zoom) - centerWorldY
            return Offset((widthPx / 2.0 + dx).toFloat(), (heightPx / 2.0 + dy).toFloat())
        }

        // Current device blue GPS dot
        if (myLat != null && myLon != null) {
            val p = screenOffset(myLat, myLon)
            if (p.x in -40f..(widthPx + 40f) && p.y in -40f..(heightPx + 40f)) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((p.x - 20f).roundToInt(), (p.y - 20f).roundToInt()) }
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A84FF))
                        .border(3.dp, Color.White, CircleShape)
                )
            }
        }

        // Live Reel / Post pins (crimson pills)
        posts.forEach { post ->
            val p = screenOffset(post.lat, post.lon)
            if (p.x in -120f..(widthPx + 120f) && p.y in -60f..(heightPx + 60f)) {
                Surface(
                    onClick = { onPostClick(post) },
                    color = Color(0xFFE11D48),
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 5.dp,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier.offset {
                        IntOffset((p.x - 44f).roundToInt(), (p.y - 28f).roundToInt())
                    }
                ) {
                    Text(
                        text = "${if (post.isVideo) "🎬" else "📷"} @${post.username.take(12)}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Live User avatar pins (online green ring / offline slate)
        users.forEach { user ->
            val p = screenOffset(user.lat, user.lon)
            if (p.x in -120f..(widthPx + 120f) && p.y in -60f..(heightPx + 60f)) {
                Surface(
                    onClick = { onUserClick(user) },
                    color = if (styleMode == "dark") Color(0xFF1E293B).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 4.dp,
                    border = BorderStroke(
                        1.5.dp,
                        if (user.isOnline) Color(0xFF10B981) else Color(0xFFCBD5E1)
                    ),
                    modifier = Modifier.offset {
                        IntOffset((p.x - 52f).roundToInt(), (p.y - 32f).roundToInt())
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(start = 4.dp, end = 9.dp, top = 3.dp, bottom = 3.dp)
                    ) {
                        if (user.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = user.username,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE2E8F0))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (user.isOnline) Color(0xFF10B981) else Color(0xFF94A3B8))
                            )
                        }
                        Text(
                            text = "@${user.username.take(12)}",
                            color = if (styleMode == "dark") Color.White else Color(0xFF0F172A),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Clean attribution chip
        Surface(
            color = if (styleMode == "dark") Color(0xFF0F172A).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.85f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 10.dp, bottom = 12.dp)
        ) {
            Text(
                text = "© Esri · © CARTO · © OpenStreetMap",
                color = if (styleMode == "dark") Color.White.copy(alpha = 0.72f) else Color(0xFF475569),
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun SlippyMapTileImage(
    styleMode: String,
    z: Int,
    tx: Int,
    ty: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val candidates = remember(styleMode, z, tx, ty) {
        com.example.utils.WebMercatorProjection.tileUrlCandidates(styleMode, z, tx, ty)
    }
    var urlIndex by remember(candidates) { mutableIntStateOf(0) }
    val currentUrl = candidates.getOrNull(urlIndex) ?: return

    val request = remember(currentUrl) {
        coil.request.ImageRequest.Builder(context)
            .data(currentUrl)
            .addHeader("User-Agent", "SocialIndiaAndroid/12.64")
            .crossfade(true)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        onError = {
            if (urlIndex + 1 < candidates.size) {
                urlIndex++
            }
        },
        modifier = modifier
    )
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
