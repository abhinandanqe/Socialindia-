package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.AIFeatureRegistry
import com.example.model.AiTool
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandSecondary
import com.example.ui.theme.BrandTertiary
import com.example.ui.theme.SocialIndiaBlue
import com.example.viewmodel.AiViewModel

private data class AiModeTab(val id: String, val label: String)

private val AiCompanionModes = listOf(
    AiModeTab("ai_assistant", "Assistant"),
    AiModeTab("ai_caption", "Captions"),
    AiModeTab("ai_hashtag", "Hashtags"),
    AiModeTab("ai_reels_studio", "Reel Script"),
    AiModeTab("ai_story_studio", "Story Ideas"),
    AiModeTab("ai_comments", "Replies")
)

private val AiToneOptions = listOf("Hinglish", "English", "Hindi", "Viral Hook", "Pro")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExecutionScreen(
    aiId: String,
    onNavigateBack: () -> Unit,
    viewModel: AiViewModel = viewModel()
) {
    val context = LocalContext.current
    val aiTools by viewModel.aiTools.collectAsStateWithLifecycle()
    val requestState by viewModel.requestState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()

    var activeAiId by remember(aiId) { mutableStateOf(aiId.ifBlank { "ai_assistant" }) }
    var selectedTone by remember { mutableStateOf("Hinglish") }
    var inputText by remember { mutableStateOf("") }

    val fallbackFeature = remember(activeAiId) { AIFeatureRegistry.getFeature(activeAiId) }
    val tool = aiTools.find { it.id == activeAiId } ?: fallbackFeature?.let {
        AiTool(
            id = it.featureId,
            name = it.name,
            description = it.description,
            category = it.category,
            status = if (AIFeatureRegistry.isFeatureAvailable(it.featureId)) "Active" else "Disabled"
        )
    } ?: AiTool(
        id = activeAiId,
        name = "AI Companion",
        description = "Smart creator studio assistant for captions, reels, hashtags & replies",
        category = "Assistant",
        status = "Active"
    )

    val suggestedPrompts = remember(activeAiId) {
        when (activeAiId) {
            "ai_caption" -> listOf(
                "Travel sunset reel with soulful vibe",
                "Gym fitness reel motivational",
                "Street food vlog caption",
                "Festival celebration post"
            )
            "ai_hashtag" -> listOf(
                "Viral dance reels India",
                "Street food vlog Delhi",
                "Tech & coding tips",
                "Fitness motivation"
            )
            "ai_reels_studio" -> listOf(
                "5 Life hacks nobody tells you (30s hook)",
                "Day in the life creator script",
                "Before/after editing transition idea"
            )
            "ai_story_studio" -> listOf(
                "Poll idea: Chai vs Coffee debate",
                "Weekend Q&A stickers for followers",
                "Behind-the-scenes Reel teaser"
            )
            "ai_comments" -> listOf(
                "Warm thank-you reply to fans",
                "Funny friendly comeback reply",
                "Pin comment to boost engagement"
            )
            else -> listOf(
                "Profile bio upgrade for creator",
                "Viral Reel hook ideas for today",
                "Best posting time & content plan",
                "Improve my latest post caption"
            )
        }
    }

    LaunchedEffect(activeAiId) {
        viewModel.fetchAiTools()
        viewModel.fetchHistory()
        viewModel.resetRequestState()
    }

    val companionGradient = remember {
        Brush.horizontalGradient(listOf(BrandPrimary, BrandTertiary, SocialIndiaBlue))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(companionGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = tool.name.ifBlank { "AI Companion" },
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "Creator Companion • $selectedTone mode",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ai_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            // Mode Switcher Pills
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AiCompanionModes, key = { it.id }) { mode ->
                    val isSelected = activeAiId == mode.id
                    Surface(
                        onClick = { activeAiId = mode.id },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("ai_mode_${mode.id}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Tone & Language Pills
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(AiToneOptions, key = { it }) { tone ->
                    val isSelected = selectedTone == tone
                    Surface(
                        onClick = { selectedTone = tone },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) SocialIndiaBlue.copy(alpha = 0.14f) else Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) SocialIndiaBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = tone,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) SocialIndiaBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Suggested Prompts
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(suggestedPrompts) { prompt ->
                    SuggestionChip(
                        onClick = { inputText = prompt },
                        label = { Text(prompt, fontSize = 12.sp) },
                        shape = RoundedCornerShape(16.dp)
                    )
                }
            }

            // Results and History Area
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                reverseLayout = true
            ) {
                if (requestState is AiViewModel.RequestState.Error) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = (requestState as AiViewModel.RequestState.Error).message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp),
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                if (requestState is AiViewModel.RequestState.Success) {
                    item {
                        val result = (requestState as AiViewModel.RequestState.Success).result
                        AiResultBubble(
                            text = result,
                            onCopy = {
                                copyAiText(context, result)
                            },
                            onShare = {
                                shareAiText(context, result)
                            }
                        )
                    }
                }
                if (requestState is AiViewModel.RequestState.Loading) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = BrandPrimary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Crafting $selectedTone response...",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                val currentToolHistory = history.filter { it.aiId == activeAiId }
                items(currentToolHistory) { hist ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        AiMessageBubble(text = hist.prompt, isUser = true)
                        Spacer(modifier = Modifier.height(4.dp))
                        AiResultBubble(
                            text = hist.resultText,
                            onCopy = { copyAiText(context, hist.resultText) },
                            onShare = { shareAiText(context, hist.resultText) }
                        )
                    }
                }
            }

            // Glass Input Area
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Ask AI Companion anything...", fontSize = 14.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input"),
                    shape = RoundedCornerShape(26.dp),
                    maxLines = 4
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            val enrichedPrompt = if (selectedTone.isNotBlank()) {
                                "[Tone/Language: $selectedTone] $trimmed"
                            } else trimmed
                            viewModel.executeAiRequest(tool, enrichedPrompt)
                            inputText = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(companionGradient)
                        .testTag("ai_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                }
            }
        }
    }
}

private fun copyAiText(context: Context, text: String) {
    val clip = ClipData.newPlainText("AI Result", text)
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(clip)
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}

private fun shareAiText(context: Context, text: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(android.content.Intent.createChooser(intent, "Share AI Result"))
    }.onFailure {
        Toast.makeText(context, "No app available to share", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun AiResultBubble(
    text: String,
    onCopy: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = BrandPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "AI Companion",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = BrandPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onShare != null) {
                        IconButton(onClick = onShare, modifier = Modifier.size(40.dp).minimumInteractiveComponentSize()) {
                            Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(17.dp))
                        }
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(40.dp).minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(17.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = text,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
fun AiMessageBubble(text: String, isUser: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .background(
                    if (isUser) SocialIndiaBlue else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .widthIn(max = 286.dp)
        ) {
            Text(
                text = text,
                color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                fontSize = 13.5.sp,
                lineHeight = 19.sp
            )
        }
    }
}
