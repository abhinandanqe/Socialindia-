package com.example.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R

enum class AppIconPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val aliasClassName: String,
    @DrawableRes val iconRes: Int,
    val accentHex: Long,
    val verifiedExclusiveHighlight: Boolean = false
) {
    CLASSIC_GLASS(
        id = "classic",
        title = "Classic Purple-Crimson",
        subtitle = "Original Logo + Subtle Glass Sheen",
        aliasClassName = "com.example.MainActivityAliasClassic",
        iconRes = R.drawable.ic_launcher_glass_classic,
        accentHex = 0xFFFF1E56
    ),
    OBSIDIAN_GLASS(
        id = "obsidian",
        title = "Obsidian Ice Glass",
        subtitle = "Deep Charcoal + Neon Ice-Blue",
        aliasClassName = "com.example.MainActivityAliasObsidian",
        iconRes = R.drawable.ic_launcher_glass_obsidian,
        accentHex = 0xFF38BDF8
    ),
    WATERCOLOR_GLASS(
        id = "watercolor",
        title = "Aurora Mist Glass",
        subtitle = "Violet-Magenta-Aqua Watercolor",
        aliasClassName = "com.example.MainActivityAliasWatercolor",
        iconRes = R.drawable.ic_launcher_glass_watercolor,
        accentHex = 0xFFEC4899
    ),
    GOLD_GLASS(
        id = "gold",
        title = "Royal Gold Glass",
        subtitle = "Onyx & 24K Gold Shine",
        aliasClassName = "com.example.MainActivityAliasGold",
        iconRes = R.drawable.ic_launcher_glass_gold,
        accentHex = 0xFFFFD54F,
        verifiedExclusiveHighlight = true
    ),
    TRICOLOR_GLASS(
        id = "tricolor",
        title = "Saffron Emerald Glass",
        subtitle = "Bharat Tricolor Pride Glow",
        aliasClassName = "com.example.MainActivityAliasTricolor",
        iconRes = R.drawable.ic_launcher_glass_tricolor,
        accentHex = 0xFFFF9933
    ),
    MIDNIGHT_GLASS(
        id = "midnight",
        title = "Sunset Coral Glass",
        subtitle = "Magenta-Orange-Gold Pop",
        aliasClassName = "com.example.MainActivityAliasMidnight",
        iconRes = R.drawable.ic_launcher_glass_midnight,
        accentHex = 0xFFF97316
    )
}

object AppIconCustomizerManager {
    private const val PREFS_NAME = "si_app_icon_prefs"
    private const val KEY_SELECTED_ICON = "selected_icon_id"

    fun isProEligible(
        isVerifiedUser: Boolean,
        isPremium: Boolean = false,
        subscriptionTier: String? = null
    ): Boolean {
        return isVerifiedUser ||
            isPremium ||
            subscriptionTier.equals("VIP_PRO", ignoreCase = true) ||
            subscriptionTier.equals("PRO", ignoreCase = true)
    }

    fun getSelectedIcon(context: Context): AppIconPreset {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedId = prefs.getString(KEY_SELECTED_ICON, AppIconPreset.CLASSIC_GLASS.id)
        return AppIconPreset.entries.firstOrNull { it.id == savedId } ?: AppIconPreset.CLASSIC_GLASS
    }

    fun applyAppIcon(context: Context, preset: AppIconPreset): Boolean {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName

            AppIconPreset.entries.forEach { candidate ->
                val targetState = if (candidate == preset) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, candidate.aliasClassName),
                    targetState,
                    PackageManager.DONT_KILL_APP
                )
            }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SELECTED_ICON, preset.id)
                .apply()
            true
        } catch (e: Exception) {
            android.util.Log.e("AppIconCustomizer", "Failed switching launcher icon", e)
            false
        }
    }
}

@Composable
fun AppIconChooserDialog(
    isVerifiedUser: Boolean = false,
    hasProSubscription: Boolean = false,
    onUpgradeToPro: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isUnlocked = AppIconCustomizerManager.isProEligible(isVerifiedUser, hasProSubscription)
    var activePreset by remember { mutableStateOf(AppIconCustomizerManager.getSelectedIcon(context)) }
    var previewPreset by remember { mutableStateOf(activePreset) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF12131A),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(20.dp))
                        Text("Social India Glass Icons", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f))
                    }
                }

                Text(
                    text = "Choose a frosted liquid-glass Social India icon for your home screen.",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 3D Glass Hero Showcase
                val heroScale by animateFloatAsState(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.6f),
                    label = "hero_icon_scale"
                )
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .scale(heroScale)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.radialGradient(
                                listOf(Color(previewPreset.accentHex).copy(alpha = 0.35f), Color.Transparent)
                            )
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = previewPreset.iconRes),
                        contentDescription = previewPreset.title,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(20.dp))
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(previewPreset.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(previewPreset.subtitle, color = Color(previewPreset.accentHex), fontSize = 11.5.sp)

                Spacer(modifier = Modifier.height(14.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    items(AppIconPreset.entries) { preset ->
                        val isSelected = preset == previewPreset
                        val isApplied = preset == activePreset
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) Color(preset.accentHex).copy(alpha = 0.16f) else Color(0xFF1A1C26),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 0.8.dp,
                                color = if (isSelected) Color(preset.accentHex) else Color.White.copy(alpha = 0.1f)
                            ),
                            modifier = Modifier
                                .clickable { previewPreset = preset }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    Image(
                                        painter = painterResource(id = preset.iconRes),
                                        contentDescription = preset.title,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                    if (isApplied) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF10B981)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                        }
                                    } else if (!isUnlocked) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xCC000000)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Lock, contentDescription = "Pro Only", tint = Color(0xFFFFD54F), modifier = Modifier.size(11.dp))
                                        }
                                    } else if (preset.verifiedExclusiveHighlight) {
                                        Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = preset.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (!isUnlocked) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFFD54F).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFFFFD54F).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(16.dp))
                            Text(
                                text = "Pro Subscription Required: Customizing the app icon is exclusive to active Pro / Verified subscribers.",
                                color = Color(0xFFFFF8E1),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Button(
                    onClick = {
                        if (!isUnlocked) {
                            onDismiss()
                            onUpgradeToPro()
                            return@Button
                        }
                        val ok = AppIconCustomizerManager.applyAppIcon(context, previewPreset)
                        if (ok) {
                            activePreset = previewPreset
                            Toast.makeText(
                                context,
                                "Applied '${previewPreset.title}' icon! Your home screen will refresh in 1–2s.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            Toast.makeText(context, "Could not switch launcher icon on this launcher.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !isUnlocked || previewPreset != activePreset,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isUnlocked) Color(0xFF0095F6) else Color(0xFFFFB300)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = when {
                            !isUnlocked -> "🔒 Upgrade to Pro to Change Icon"
                            previewPreset == activePreset -> "Currently Active Icon"
                            else -> "Apply '${previewPreset.title}' Icon"
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (isUnlocked) Color.White else Color.Black
                    )
                }

                if (isUnlocked) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "✓ Pro Active: Royal Gold & all 6 Glass Editions unlocked",
                        color = Color(0xFFFFD54F),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
