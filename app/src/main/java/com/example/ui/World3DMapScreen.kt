package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.model.RepositoryManager
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.bounceClick
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.PI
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

/**
 * 3D Interactive World Earth Globe displaying live creator video/photo upload locations
 * with real GPS permission prompt, smooth touch-orbit controls, India highlight & video preview cards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun World3DMapScreen(
    onBack: () -> Unit,
    onOpenPostOrVideo: (String) -> Unit,
    onOpenProfile: (String) -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotionEnabled()

    // Default centered over India (20.59° N, 78.96° E)
    var centerLonDeg by remember { mutableFloatStateOf(78.96f) }
    var centerLatDeg by remember { mutableFloatStateOf(20.59f) }
    var globeZoom by remember { mutableFloatStateOf(1.12f) }
    var autoRotate by remember { mutableStateOf(false) }

    var myLocationLat by remember { mutableStateOf<Double?>(null) }
    var myLocationLon by remember { mutableStateOf<Double?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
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
                        Toast.makeText(context, "Centered 3D Earth on your GPS location", Toast.LENGTH_SHORT).show()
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

    var creatorPins by remember { mutableStateOf<List<CreatorMapPin>>(emptyList()) }
    var isLoadingPins by remember { mutableStateOf(true) }
    var selectedPin by remember { mutableStateOf<CreatorMapPin?>(null) }

    LaunchedEffect(Unit) {
        if (hasLocationPermission) fetchCurrentDeviceLocation()
        try {
            val pins = withContext(Dispatchers.IO) {
                val snap = RepositoryManager.firestore.collection("posts")
                    .whereEqualTo("visibility", "PUBLIC")
                    .limit(80)
                    .get()
                    .await()
                snap.documents.mapNotNull { doc ->
                    val lat = doc.getDouble("latitude") ?: 0.0
                    val lon = doc.getDouble("longitude") ?: 0.0
                    val locName = doc.getString("locationName").orEmpty()
                    val resolvedCoords = if (lat != 0.0 || lon != 0.0) {
                        lat to lon
                    } else {
                        resolveCoordsForLocationName(locName)
                    }
                    if (resolvedCoords == null) return@mapNotNull null
                    val mediaType = doc.getString("mediaType").orEmpty()
                    val thumb = doc.getString("thumbnailUrl")?.ifBlank { null }
                        ?: doc.getString("postUrl").orEmpty()
                    CreatorMapPin(
                        postId = doc.id,
                        userId = doc.getString("userId").orEmpty(),
                        username = doc.getString("username")?.ifBlank { null } ?: "Creator",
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
            }
            creatorPins = pins
            selectedPin = pins.firstOrNull()
        } catch (_: Exception) {
        } finally {
            isLoadingPins = false
        }
    }

    LaunchedEffect(autoRotate, reducedMotion) {
        if (autoRotate && !reducedMotion) {
            while (true) {
                kotlinx.coroutines.delay(32L)
                centerLonDeg = ((centerLonDeg + 0.45f + 180f) % 360f) - 180f
            }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "earth_pulse")
    val pinPulse by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "pin_pulse"
    )

    val projectedPins = remember { mutableStateMapOf<String, Offset>() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("3D World Creator Map", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Color.White)
                        Text(
                            text = "${creatorPins.size} live upload locations on Earth",
                            fontSize = 11.sp,
                            color = Color(0xFF00E5FF)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { autoRotate = !autoRotate }) {
                        Icon(
                            imageVector = if (autoRotate) Icons.Default.PauseCircle else Icons.Default.RotateRight,
                            contentDescription = "Auto Spin Earth",
                            tint = if (autoRotate) Color(0xFF00E5FF) else Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            if (hasLocationPermission) {
                                fetchCurrentDeviceLocation()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            }
                        }
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = "Enable GPS", tint = Color(0xFF00E676))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF060B18))
            )
        },
        containerColor = Color(0xFF050814)
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF0C1A36), Color(0xFF050814))
                    )
                )
        ) {
            // Interactive 3D Earth Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            autoRotate = false
                            centerLonDeg = ((centerLonDeg - dragAmount.x * 0.25f + 180f) % 360f) - 180f
                            centerLatDeg = (centerLatDeg + dragAmount.y * 0.22f).coerceIn(-75f, 75f)
                        }
                    }
                    .pointerInput(creatorPins) {
                        detectTapGestures { tap ->
                            val hit = creatorPins.minByOrNull { pin ->
                                val pos = projectedPins[pin.postId] ?: Offset(-9999f, -9999f)
                                hypot((pos.x - tap.x).toDouble(), (pos.y - tap.y).toDouble())
                            }
                            if (hit != null) {
                                val pos = projectedPins[hit.postId]
                                if (pos != null && hypot((pos.x - tap.x).toDouble(), (pos.y - tap.y).toDouble()) < 68.0) {
                                    selectedPin = hit
                                }
                            }
                        }
                    }
                    .testTag("world_3d_globe_canvas")
            ) {
                val cx = size.width / 2f
                val cy = size.height * 0.44f
                val radius = (minOf(size.width, size.height) * 0.37f * globeZoom).coerceIn(140f, size.maxDimension * 0.65f)

                // Deep space stars
                for (i in 0 until 45) {
                    val sx = ((i * 0.31f + 0.07f) % 1f) * size.width
                    val sy = ((i * 0.47f + 0.11f) % 1f) * size.height
                    drawCircle(Color.White.copy(alpha = 0.22f + (i % 3) * 0.14f), radius = (1.2f + (i % 3) * 0.8f), center = Offset(sx, sy))
                }

                // Atmospheric Blue Outer Halo
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF00E5FF).copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = radius * 1.24f
                    ),
                    radius = radius * 1.24f,
                    center = Offset(cx, cy)
                )

                // Ocean 3D Sphere Body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1565C0), Color(0xFF0D47A1), Color(0xFF041936)),
                        center = Offset(cx - radius * 0.28f, cy - radius * 0.28f),
                        radius = radius * 1.35f
                    ),
                    radius = radius,
                    center = Offset(cx, cy)
                )

                // Lat/Lon 3D Graticule Curves
                val graticuleColor = Color(0xFF4FC3F7).copy(alpha = 0.18f)
                for (latStep in -60..60 step 30) {
                    val path = Path()
                    var started = false
                    for (lon in -180..180 step 10) {
                        val pt = projectEarthPoint(latStep.toDouble(), lon.toDouble(), centerLatDeg, centerLonDeg, cx, cy, radius)
                        if (pt != null) {
                            if (!started) { path.moveTo(pt.x, pt.y); started = true } else path.lineTo(pt.x, pt.y)
                        } else {
                            started = false
                        }
                    }
                    drawPath(path, graticuleColor, style = Stroke(width = 1.dp.toPx()))
                }
                for (lonStep in -180 until 180 step 30) {
                    val path = Path()
                    var started = false
                    for (lat in -85..85 step 8) {
                        val pt = projectEarthPoint(lat.toDouble(), lonStep.toDouble(), centerLatDeg, centerLonDeg, cx, cy, radius)
                        if (pt != null) {
                            if (!started) { path.moveTo(pt.x, pt.y); started = true } else path.lineTo(pt.x, pt.y)
                        } else {
                            started = false
                        }
                    }
                    drawPath(path, graticuleColor, style = Stroke(width = 1.dp.toPx()))
                }

                // Landmasses (Continents + Highlighted India!)
                WORLD_CONTINENT_POLYGONS.forEach { (poly, isIndia) ->
                    val path = Path()
                    var hasVisible = false
                    var firstAdded = false
                    poly.forEach { (lat, lon) ->
                        val pt = projectEarthPoint(lat, lon, centerLatDeg, centerLonDeg, cx, cy, radius)
                        if (pt != null) {
                            hasVisible = true
                            if (!firstAdded) {
                                path.moveTo(pt.x, pt.y)
                                firstAdded = true
                            } else {
                                path.lineTo(pt.x, pt.y)
                            }
                        }
                    }
                    if (hasVisible) {
                        path.close()
                        val fillClr = if (isIndia) Color(0xFF00C853).copy(alpha = 0.78f) else Color(0xFF2E7D32).copy(alpha = 0.56f)
                        val strokeClr = if (isIndia) Color(0xFFFF9100) else Color(0xFF81C784).copy(alpha = 0.45f)
                        drawPath(path, fillClr)
                        drawPath(path, strokeClr, style = Stroke(width = if (isIndia) 2.dp.toPx() else 1.dp.toPx()))
                    }
                }

                // Current User Live GPS Marker
                val myLat = myLocationLat
                val myLon = myLocationLon
                if (myLat != null && myLon != null) {
                    projectEarthPoint(myLat, myLon, centerLatDeg, centerLonDeg, cx, cy, radius)?.let { mePt ->
                        drawCircle(Color(0xFF00E676).copy(alpha = 0.25f), radius = 16.dp.toPx() * pinPulse, center = mePt)
                        drawCircle(Color(0xFF00E676), radius = 6.dp.toPx(), center = mePt)
                        drawCircle(Color.White, radius = 2.8.dp.toPx(), center = mePt)
                    }
                }

                // Creator Upload Pins in 3D front hemisphere
                projectedPins.clear()
                creatorPins.forEach { pin ->
                    val pt = projectEarthPoint(pin.lat, pin.lon, centerLatDeg, centerLonDeg, cx, cy, radius)
                    if (pt != null) {
                        projectedPins[pin.postId] = pt
                        val isSel = selectedPin?.postId == pin.postId
                        val pinColor = if (pin.isVideo) Color(0xFFFF1744) else Color(0xFFFFB300)
                        drawCircle(
                            color = pinColor.copy(alpha = if (isSel) 0.42f else 0.22f),
                            radius = (if (isSel) 18.dp else 11.dp).toPx() * pinPulse,
                            center = pt
                        )
                        drawCircle(pinColor, radius = (if (isSel) 7.5.dp else 5.dp).toPx(), center = pt)
                        drawCircle(Color.White, radius = 2.5.dp.toPx(), center = pt)
                    }
                }

                // Sphere rim specular ring
                drawCircle(
                    color = Color(0xFF40C4FF).copy(alpha = 0.45f),
                    radius = radius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }

            // Zoom + Enable Location quick controls (top-end)
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0F172A).copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Column {
                        IconButton(onClick = { globeZoom = (globeZoom + 0.18f).coerceAtMost(2.2f) }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "Zoom In", tint = Color.White)
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        IconButton(onClick = { globeZoom = (globeZoom - 0.18f).coerceAtLeast(0.75f) }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom Out", tint = Color.White)
                        }
                    }
                }
                if (!hasLocationPermission) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            locationPermissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        },
                        containerColor = Color(0xFF00E5FF),
                        contentColor = Color.Black,
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Allow GPS", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Bottom Creator Location Strip + Selected Pin Card
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLoadingPins) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF00E5FF), modifier = Modifier.size(28.dp))
                    }
                }

                AnimatedVisibility(
                    visible = selectedPin != null,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 }
                ) {
                    selectedPin?.let { pin ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF101827).copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f)),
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${pin.username}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.bounceClick().let { m ->
                                            if (pin.userId.isNotBlank()) m else m
                                        }
                                    )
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
                                            color = Color.White.copy(alpha = 0.72f),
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

                if (creatorPins.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(creatorPins, key = { it.postId }) { pin ->
                            val active = selectedPin?.postId == pin.postId
                            Surface(
                                onClick = {
                                    selectedPin = pin
                                    autoRotate = false
                                    centerLatDeg = pin.lat.toFloat().coerceIn(-75f, 75f)
                                    centerLonDeg = pin.lon.toFloat()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) Color(0xFF00E5FF).copy(alpha = 0.22f) else Color(0xFF101827).copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, if (active) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.14f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(14.dp))
                                    Text("${pin.locationName} • @${pin.username}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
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

private fun resolveCoordsForLocationName(name: String): Pair<Double, Double>? {
    if (name.isBlank()) return null
    val lower = name.lowercase()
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
    // India (Highlighted separately!)
    listOf(
        35.5 to 74.5, 32.0 to 78.5, 28.0 to 89.0, 27.5 to 97.0,
        22.0 to 89.0, 16.0 to 81.5, 8.1 to 77.5, 15.0 to 73.8,
        23.5 to 68.2, 29.0 to 70.5
    ) to true,
    // Rest of Asia + Middle East
    listOf(
        70.0 to 40.0, 72.0 to 130.0, 62.0 to 170.0, 42.0 to 142.0,
        22.0 to 114.0, 10.0 to 105.0, 1.3 to 103.8, 21.0 to 92.0,
        28.0 to 89.0, 35.5 to 74.5, 25.0 to 56.0, 13.0 to 44.0,
        36.0 to 36.0, 42.0 to 29.0
    ) to false,
    // Europe
    listOf(
        70.0 to 10.0, 70.0 to 40.0, 45.0 to 40.0, 41.0 to 29.0,
        36.0 to -6.0, 48.0 to -5.0, 58.0 to -6.0
    ) to false,
    // Africa
    listOf(
        36.0 to -6.0, 31.0 to 32.0, 12.0 to 44.0, 10.0 to 51.0,
        -12.0 to 40.0, -34.5 to 20.0, -18.0 to 12.0, 5.0 to 8.0,
        14.0 to -17.0
    ) to false,
    // North America
    listOf(
        70.0 to -165.0, 72.0 to -60.0, 45.0 to -65.0, 25.0 to -80.0,
        15.0 to -87.0, 18.0 to -103.0, 32.0 to -117.0, 58.0 to -138.0
    ) to false,
    // South America
    listOf(
        11.0 to -75.0, 5.0 to -52.0, -6.0 to -35.0, -23.0 to -43.0,
        -54.0 to -68.0, -40.0 to -73.0, -5.0 to -81.0
    ) to false,
    // Australia
    listOf(
        -11.0 to 130.0, -12.0 to 143.0, -28.0 to 153.5, -38.0 to 145.0,
        -35.0 to 116.0, -22.0 to 114.0
    ) to false
)
