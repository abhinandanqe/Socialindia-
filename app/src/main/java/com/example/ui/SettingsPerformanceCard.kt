package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DataSaverOn
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.SocialIndiaBlue
import com.example.ui.theme.SuccessGreen
import com.example.utils.DevicePerformanceManager
import com.example.utils.MediaCacheMaintenance
import com.example.utils.MediaCacheSnapshot
import com.example.utils.NetworkMonitor
import kotlinx.coroutines.launch

@Composable
fun SettingsPerformanceCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val autoLiteEnabled by NetworkMonitor.isAutoLiteModeEnabled.collectAsStateWithLifecycle()
    val dataSaverEnabled by NetworkMonitor.isDataSaverEnabled.collectAsStateWithLifecycle()
    val effectiveLiteActive by NetworkMonitor.effectiveLiteMode.collectAsStateWithLifecycle()

    val perfTier = remember(context) { DevicePerformanceManager.getTier(context) }
    val tierLabel = when (perfTier) {
        DevicePerformanceManager.Tier.LOW -> "Auto Lite • Low RAM"
        DevicePerformanceManager.Tier.BALANCED -> "Balanced Smooth"
        DevicePerformanceManager.Tier.HIGH -> "High Performance"
    }
    val tierAccent = when {
        effectiveLiteActive || perfTier == DevicePerformanceManager.Tier.LOW -> SuccessGreen
        perfTier == DevicePerformanceManager.Tier.BALANCED -> SocialIndiaBlue
        else -> MaterialTheme.colorScheme.primary
    }

    var cacheSnapshot by remember { mutableStateOf<MediaCacheSnapshot?>(null) }
    var isClearing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cacheSnapshot = MediaCacheMaintenance.measureCache(context)
    }

    val cardColor = MaterialTheme.colorScheme.surface
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.7f else 0.9f)
    val dividerColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("settings_performance_card"),
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(0.75.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(tierAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            tint = tierAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Performance & Cache",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (effectiveLiteActive) "Lite Smooth Mode active" else "Adaptive scrolling engine",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = tierAccent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = tierLabel,
                        color = tierAccent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("performance_tier_badge")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

            // Auto Lite Mode toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Auto Lite Mode",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Automatically tunes buffers, blur & preloads on 2GB–4GB RAM phones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoLiteEnabled,
                    onCheckedChange = { NetworkMonitor.setAutoLiteModeEnabled(context, it) },
                    modifier = Modifier.testTag("auto_lite_mode_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

            // Smart Data Saver toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DataSaverOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Smart Data Saver",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Smaller video preload chunks to save mobile data & RAM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = dataSaverEnabled,
                    onCheckedChange = { NetworkMonitor.setDataSaverEnabled(context, it) },
                    modifier = Modifier.testTag("data_saver_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            Spacer(modifier = Modifier.height(12.dp))

            val snapshot = cacheSnapshot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (snapshot != null) "Cached Media: ${snapshot.formattedTotal}" else "Measuring cached media…",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("cached_media_total_text")
                    )
                    Text(
                        text = if (snapshot != null) {
                            "Video ${snapshot.formattedVideo} • Photos ${snapshot.formattedImage}"
                        } else {
                            "Safe to clear anytime without deleting posts."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    if (!isClearing) {
                        isClearing = true
                        val prevLabel = cacheSnapshot?.formattedTotal ?: "0 B"
                        scope.launch {
                            val after = MediaCacheMaintenance.clearAllMediaCaches(context)
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                cacheSnapshot = after
                                isClearing = false
                                Toast.makeText(
                                    context,
                                    "Cache cleared (was $prevLabel, now ${after.formattedTotal})",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                },
                enabled = !isClearing,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SocialIndiaBlue,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("clear_media_cache_button")
            ) {
                if (isClearing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clearing Cache…", fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Media Cache", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
