package com.example.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.User
import com.example.ui.motion.AnimatedBadgePop
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.bounceClick
import java.util.Locale

internal val socialBarHeight = 52.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SocialTap(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    onHold: (() -> Unit)? = null,
    state: String? = null,
    content: @Composable () -> Unit
) {
    val sem = Modifier.semantics {
        if (state != null) stateDescription = state
        if (active != null) selected = active
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .bounceClick()
            .then(sem)
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                role = if (active != null) Role.Tab else Role.Button,
                onLongClick = onHold,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
internal fun MainTabs(
    route: String?,
    avatar: String,
    unread: Boolean,
    select: (String) -> Unit,
    switchAccount: () -> Unit
) {
    val index = dockIndex(route)
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SocialTap(
            label = "Home",
            onClick = { select("home") },
            modifier = Modifier.weight(1f),
            active = index == 0
        ) {
            Icon(
                imageVector = if (index == 0) SocialGlyphs.homeOn else SocialGlyphs.home,
                contentDescription = "Home",
                tint = ink,
                modifier = Modifier.size(24.dp)
            )
        }
        SocialTap(
            label = "Reels",
            onClick = { select("reels") },
            modifier = Modifier.weight(1f),
            active = index == 1
        ) {
            Icon(
                imageVector = if (index == 1) SocialGlyphs.reelsOn else SocialGlyphs.reels,
                contentDescription = "Reels",
                tint = ink,
                modifier = Modifier.size(24.dp)
            )
        }
        SocialTap(
            label = "Messages",
            onClick = { select("inbox") },
            modifier = Modifier.weight(1f),
            active = index == 2
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    imageVector = if (index == 2) SocialGlyphs.planeOn else SocialGlyphs.plane,
                    contentDescription = "Messages",
                    tint = ink,
                    modifier = Modifier.size(24.dp)
                )
                if (unread) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3040))
                    )
                }
            }
        }
        SocialTap(
            label = "Search",
            onClick = { select("search") },
            modifier = Modifier.weight(1f),
            active = index == 3
        ) {
            Icon(
                imageVector = if (index == 3) SocialGlyphs.searchOn else SocialGlyphs.search,
                contentDescription = "Search",
                tint = ink,
                modifier = Modifier.size(24.dp)
            )
        }
        SocialTap(
            label = "Profile",
            onClick = { select("profile") },
            modifier = Modifier.weight(1f),
            active = index == 4,
            onHold = switchAccount
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .then(
                        if (index == 4) Modifier.border(1.8.dp, ink, CircleShape) else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (avatar.isNotBlank()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = "Profile",
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(ink.copy(alpha = 0.2f))
                    )
                }
            }
        }
    }
}

@Composable
internal fun SocialSearch(
    value: String,
    change: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    clear: () -> Unit = { change("") }
) {
    val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = SocialGlyphs.search,
            contentDescription = null,
            tint = ink.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = hint,
                    color = ink.copy(alpha = 0.5f),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = change,
                singleLine = true,
                textStyle = TextStyle(color = ink, fontSize = 15.sp),
                cursorBrush = SolidColor(ink),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = clear, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Clear",
                    tint = ink.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun ProfileControls(
    text: Color,
    showPeople: Boolean,
    edit: () -> Unit,
    share: () -> Unit,
    scan: () -> Unit,
    discover: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val pillBg = text.copy(alpha = 0.08f)
        SocialTap(
            label = "Edit profile",
            onClick = edit,
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Edit, contentDescription = null, tint = text, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Edit profile", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        SocialTap(
            label = "Share profile",
            onClick = share,
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Share, contentDescription = null, tint = text, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share profile", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        SocialTap(
            label = "Scan QR",
            onClick = scan,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
        ) {
            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan QR", tint = text, modifier = Modifier.size(18.dp))
        }
        if (showPeople) {
            SocialTap(
                label = "Discover people",
                onClick = discover,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(pillBg)
            ) {
                Icon(Icons.Outlined.PersonAdd, contentDescription = "Discover people", tint = text, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun DirectHeader(
    title: String,
    missed: Int,
    back: () -> Unit,
    switch: () -> Unit,
    calls: () -> Unit,
    compose: () -> Unit
) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(socialBarHeight)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = back) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ink)
        }
        SocialTap(label = title, onClick = switch) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Switch account", tint = ink)
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        SocialTap(label = "Calls", onClick = calls) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(Icons.Outlined.Call, contentDescription = "Calls", tint = ink, modifier = Modifier.size(22.dp))
                if (missed > 0) {
                    AnimatedBadgePop(count = missed)
                }
            }
        }
        IconButton(onClick = compose) {
            Icon(SocialGlyphs.compose, contentDescription = "New message", tint = ink, modifier = Modifier.size(22.dp))
        }
    }
}

internal fun recipientMatches(users: List<User>, owner: String, query: String): List<User> {
    val q = query.trim().removePrefix("@").lowercase(Locale.ROOT)
    return users.filter { user ->
        user.id.isNotBlank() && user.id != owner && (q.isEmpty() ||
            user.username.lowercase(Locale.ROOT).contains(q) ||
            user.displayName.lowercase(Locale.ROOT).contains(q))
    }.take(40)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewMessageSheet(
    users: List<User>,
    owner: String,
    dismiss: () -> Unit,
    choose: (User) -> Unit,
    message: String? = null
) {
    val queryState = remember { androidx.compose.runtime.mutableStateOf("") }
    val filtered = remember(users, owner, queryState.value) {
        recipientMatches(users, owner, queryState.value)
    }
    val ink = MaterialTheme.colorScheme.onBackground
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("New message", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.weight(1f))
                TextButton(onClick = dismiss) { Text("Close") }
            }
            message?.takeIf { it.isNotBlank() }?.let { note ->
                Text(note, color = ink.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            SocialSearch(
                value = queryState.value,
                change = { queryState.value = it },
                hint = "Search people…"
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(filtered, key = { it.id }) { user ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick()
                            .combinedClickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = { choose(user) }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.StoryAvatar(
                            userId = user.id,
                            size = 44.dp,
                            avatarUrl = user.avatarUrl,
                            username = user.username
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = user.username.ifBlank { user.id },
                                    color = ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (user.isVerified) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    VerificationBadge(user = user, modifier = Modifier.size(15.dp))
                                }
                            }
                            if (user.displayName.isNotBlank()) {
                                Text(
                                    text = user.displayName,
                                    color = ink.copy(alpha = 0.65f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun FolderStrip(
    folders: List<String>,
    selected: String,
    counts: Map<String, Int>,
    choose: (String) -> Unit
) {
    val state = rememberLazyListState()
    val reduced = rememberReducedMotionEnabled()

    LaunchedEffect(selected, folders, reduced) {
        val index = folders.indexOf(selected)
        if (index >= 0) {
            val visible = state.layoutInfo.visibleItemsInfo.any {
                it.index == index &&
                    it.offset >= 0 &&
                    it.offset + it.size <= state.layoutInfo.viewportEndOffset
            }
            if (!visible) {
                if (reduced) state.scrollToItem(index) else state.animateScrollToItem(index)
            }
        }
    }

    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(folders, key = { it }) { folder ->
            val count = counts[folder] ?: 0
            val label = if (count > 0) "$folder ($count)" else folder
            FilterChip(
                selected = selected == folder,
                onClick = { choose(folder) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
internal fun HomeControls(
    mode: String,
    unread: Int,
    expanded: Boolean,
    create: () -> Unit,
    openFeed: () -> Unit,
    activity: () -> Unit,
    menu: @Composable () -> Unit
) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(socialBarHeight)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SocialTap(label = "Create", onClick = create) {
            Icon(SocialGlyphs.add, contentDescription = "Create", tint = ink, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box {
            SocialTap(label = mode, onClick = openFeed) {
                FeedTitle(mode = mode, color = ink)
            }
            if (expanded) {
                menu()
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        SocialTap(label = "Activity", onClick = activity) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(InstagramIcons.HeartOutline, contentDescription = "Activity", tint = ink, modifier = Modifier.size(24.dp))
                if (unread > 0) {
                    AnimatedBadgePop(count = unread)
                }
            }
        }
    }
}
