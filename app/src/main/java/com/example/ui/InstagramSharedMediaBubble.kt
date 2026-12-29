package com.example.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.example.utils.bounceClick
import com.example.model.RepositoryManager
import kotlinx.coroutines.tasks.await

/**
 * High-fidelity Instagram-style shared Post/Reel card for Direct Messages and Group Chats.
 * Matches Instagram's design with rounded corners, top-left reel glyph, centered play button,
 * and bottom creator avatar with handle.
 */
@Composable
fun InstagramSharedMediaBubble(
    postId: String? = null,
    mediaUrl: String? = null,
    thumbnailUrl: String? = null,
    mediaType: String = "video", // "video", "image", "reel", "post"
    messageCaption: String = "",
    authorName: String? = null,
    authorAvatar: String? = null,
    authorId: String? = null,
    isVerified: Boolean = false,
    isMine: Boolean = false,
    onMediaClick: (postId: String, mediaUrl: String, isVideo: Boolean) -> Unit,
    onAuthorClick: ((userId: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var fetchedThumbnail by remember { mutableStateOf(thumbnailUrl ?: "") }
    var fetchedMediaUrl by remember { mutableStateOf(mediaUrl ?: "") }
    var fetchedAuthorName by remember { mutableStateOf(authorName ?: "") }
    var fetchedAuthorAvatar by remember { mutableStateOf(authorAvatar ?: "") }
    var fetchedAuthorId by remember { mutableStateOf(authorId ?: "") }
    var fetchedIsVerified by remember { mutableStateOf(isVerified) }
    var isVideoType by remember { mutableStateOf(mediaType.contains("video", ignoreCase = true) || mediaType.contains("reel", ignoreCase = true)) }
    var isLoadingDetails by remember { mutableStateOf(false) }

    // Fetch details from Firestore if not directly provided
    LaunchedEffect(postId) {
        if (!postId.isNullOrEmpty()) {
            val cleanPostId = postId.replace("reels://", "").replace("story://", "").replace("post://", "").trim()
            if (fetchedThumbnail.isEmpty() || fetchedAuthorName.isEmpty() || fetchedAuthorName == "User" || fetchedAuthorName == "creator") {
                isLoadingDetails = true
                try {
                    var postDoc = RepositoryManager.firestore.collection("posts").document(cleanPostId).get().await()
                    if (!postDoc.exists()) {
                        postDoc = RepositoryManager.firestore.collection("videos").document(cleanPostId).get().await()
                    }
                    if (postDoc.exists()) {
                        val postUrlsList = postDoc.get("postUrls") as? List<*>
                        val firstPostUrl = postUrlsList?.firstOrNull() as? String
                        val vUrl = postDoc.getString("postUrl")
                            ?: postDoc.getString("videoUrl")
                            ?: postDoc.getString("mediaUrl")
                            ?: firstPostUrl
                            ?: ""
                        val tUrl = postDoc.getString("thumbnailUrl")
                            ?: postDoc.getString("postUrl")
                            ?: firstPostUrl
                            ?: vUrl
                        val uId = postDoc.getString("userId") ?: ""
                        val isVid = postDoc.getBoolean("isVideo")
                            ?: (vUrl.contains(".mp4") || vUrl.contains(".mkv") || vUrl.contains("video") || messageCaption.contains("reel", ignoreCase = true) || mediaType.contains("reel", ignoreCase = true) || mediaType.contains("video", ignoreCase = true))
                        
                        if (fetchedMediaUrl.isEmpty() && vUrl.isNotEmpty()) fetchedMediaUrl = vUrl
                        if (fetchedThumbnail.isEmpty() && tUrl.isNotEmpty()) fetchedThumbnail = tUrl
                        if (fetchedAuthorId.isEmpty() && uId.isNotEmpty()) fetchedAuthorId = uId
                        isVideoType = isVid

                        // Fetch creator details (with post-doc fallback & full avatar field scan)
                        val fallbackPostAuthor = postDoc.getString("username")?.ifBlank { null }
                            ?: postDoc.getString("authorName")?.ifBlank { null }
                        val fallbackPostAvatar = listOfNotNull(
                            postDoc.getString("avatarUrl"),
                            postDoc.getString("profilePicUrl"),
                            postDoc.getString("avatar_url"),
                            postDoc.getString("authorAvatar")
                        ).firstOrNull { it.isNotBlank() && !it.contains("ui-avatars.com", ignoreCase = true) }

                        if (uId.isNotEmpty() && (fetchedAuthorName.isEmpty() || fetchedAuthorName == "User" || fetchedAuthorName == "creator" || fetchedAuthorAvatar.isEmpty())) {
                            val userDoc = RepositoryManager.firestore.collection("users").document(uId).get().await()
                            if (userDoc.exists()) {
                                val resolvedName = userDoc.getString("username")?.ifBlank { null }
                                    ?: userDoc.getString("displayName")?.ifBlank { null }
                                    ?: fallbackPostAuthor
                                    ?: "creator"
                                val rawAv = listOfNotNull(
                                    userDoc.getString("avatarUrl"),
                                    userDoc.getString("profilePicUrl"),
                                    userDoc.getString("avatar_url"),
                                    userDoc.getString("photoUrl"),
                                    userDoc.getString("profileImageUrl"),
                                    fallbackPostAvatar
                                ).firstOrNull { it.isNotBlank() && !it.contains("ui-avatars.com", ignoreCase = true) }.orEmpty()
                                val vStatus = userDoc.getString("verificationStatus")
                                fetchedAuthorName = resolvedName
                                fetchedAuthorAvatar = rawAv
                                fetchedIsVerified = (userDoc.getBoolean("isVerified") == true) ||
                                    vStatus == "approved" ||
                                    vStatus == com.example.model.VerificationStatus.VERIFIED_ACTIVE
                            }
                        } else if (fetchedAuthorName.isEmpty() && !fallbackPostAuthor.isNullOrBlank()) {
                            fetchedAuthorName = fallbackPostAuthor
                        }
                        if (fetchedAuthorAvatar.isEmpty() && !fallbackPostAvatar.isNullOrBlank()) {
                            fetchedAuthorAvatar = fallbackPostAvatar
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("InstagramSharedCard", "Error fetching post $postId", e)
                } finally {
                    isLoadingDetails = false
                }
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedPoster = remember(fetchedMediaUrl, fetchedThumbnail, isVideoType) {
        if (isVideoType) {
            com.example.utils.MediaResolver.resolveVideoPosterUrl(fetchedMediaUrl, fetchedThumbnail)
                .ifEmpty { fetchedThumbnail }
                .ifEmpty { fetchedMediaUrl }
        } else {
            fetchedThumbnail.ifEmpty { com.example.utils.MediaResolver.resolveImageUrl(fetchedMediaUrl) }.ifEmpty { fetchedMediaUrl }
        }
    }
    val displayThumbnail = resolvedPoster
    val thumbRequest = remember(displayThumbnail) {
        if (displayThumbnail.isNotBlank()) {
            com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                context = context,
                url = displayThumbnail,
                widthPx = 420,
                heightPx = 580
            )
        } else null
    }

    val displayAuthor = fetchedAuthorName.ifEmpty { "creator" }
    val displayAvatar = remember(fetchedAuthorAvatar) {
        val raw = fetchedAuthorAvatar.trim()
        if (raw.isEmpty() || raw.contains("ui-avatars.com", ignoreCase = true)) ""
        else com.example.utils.MediaResolver.resolveImageUrl(raw).ifBlank { raw }
    }

    val cleanId = (postId ?: "").replace("reels://", "").replace("story://", "").replace("post://", "").trim()

    Column(
        modifier = modifier
            .width(196.dp)
            .padding(vertical = 4.dp)
    ) {
        // Main Instagram Media Card Bubble (iOS Glass Style)
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(265.dp)
                .bounceClick()
                .clickable {
                    onMediaClick(cleanId, fetchedMediaUrl, isVideoType)
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Media Thumbnail Background (never plays inline video in chat)
                if (thumbRequest != null) {
                    SubcomposeAsyncImage(
                        model = thumbRequest,
                        contentDescription = "Shared Content",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        loading = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF1B1B22)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White.copy(alpha = 0.7f),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF1E1E2C), Color(0xFF12121A))
                                        )
                                    )
                            )
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF1E1E2C), Color(0xFF12121A))
                                )
                            )
                    )
                }

                // Top Gradient & Reel Badge (Exact Instagram Style)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )

                // Top-Left Badge (Small Reel / Media Glyph)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 10.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isVideoType) Icons.Default.Movie else Icons.Default.PhotoLibrary,
                        contentDescription = "Reel",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Centered Soft Play Button for Videos/Reels
                if (isVideoType) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.38f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Bottom Gradient & Creator Overlay (Exact Instagram Style)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(72.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Creator Avatar (cached + initials fallback so never blank)
                    ChatUserAvatar(
                        userId = fetchedAuthorId.ifBlank { displayAuthor },
                        avatarUrl = displayAvatar,
                        username = displayAuthor,
                        size = 24.dp,
                        modifier = Modifier
                            .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                            .clickable {
                                if (fetchedAuthorId.isNotEmpty()) {
                                    onAuthorClick?.invoke(fetchedAuthorId)
                                }
                            }
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Creator Username
                    Text(
                        text = displayAuthor,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable {
                                if (fetchedAuthorId.isNotEmpty()) {
                                    onAuthorClick?.invoke(fetchedAuthorId)
                                }
                            }
                    )

                    // Blue Verified Tick
                    if (fetchedIsVerified) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = "Verified",
                            tint = Color(0xFF1DA1F2),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }

        // Never show "Shared a reel" label or reel/post URL text beneath shared reel preview card
        if (!isVideoType) {
            val customMsg = remember(messageCaption) {
                ChatUpgradeCatalog.stripSystemTags(messageCaption)
                    .replace(Regex("""https?://\S+""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""(?:reels|post|story|socialindia)://\S+""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""^shared\s+a?\s*(?:reel|post|story|photo|video)\s*:?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
            }
            if (customMsg.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = customMsg,
                    color = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}
