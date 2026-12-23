package com.example.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.StorySticker
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val DAY_MS = 86_400_000L

internal fun momentLabel(millis: Long): String =
    DateTimeFormatter.ofPattern("EEE, d MMM uuuu \u00B7 HH:mm z", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))

internal fun countdownLabel(end: Long, now: Long): String {
    if (end <= now) return "Time\u2019s up"
    val total = ((end - now) - 1L) / 1000L + 1L
    val days = total / 86_400L
    val prefix = if (days > 0) "${days}d " else ""
    val hms = String.format(
        Locale.ROOT,
        "%02d:%02d:%02d",
        (total / 3600L) % 24L,
        (total / 60L) % 60L,
        total % 60L
    )
    return prefix + hms
}

internal fun momentStamp(type: String, now: Long = System.currentTimeMillis()): String {
    val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    return when (type) {
        "year" -> "\u2726  ${date.year}  \u2726"
        "clock" -> date.format(DateTimeFormatter.ofPattern("HH:mm"))
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM uuuu"))
    }
}

@Composable
internal fun MomentPicker(millis: Long, changed: (Long) -> Unit) {
    val context = LocalContext.current
    val current = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    var which by remember { mutableStateOf("") }

    if (which.isNotEmpty()) {
        DisposableEffect(which, context) {
            val dialog = if (which == "date") {
                DatePickerDialog(
                    context,
                    { _, y, m, d ->
                        val next = current.with(LocalDate.of(y, m + 1, d))
                        changed(next.toInstant().toEpochMilli())
                    },
                    current.year,
                    current.monthValue - 1,
                    current.dayOfMonth
                ).apply {
                    datePicker.minDate = System.currentTimeMillis()
                }
            } else {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        changed(
                            current.withHour(hour)
                                .withMinute(minute)
                                .withSecond(0)
                                .withNano(0)
                                .toInstant()
                                .toEpochMilli()
                        )
                    },
                    current.hour,
                    current.minute,
                    DateFormat.is24HourFormat(context)
                )
            }
            dialog.setOnDismissListener { which = "" }
            dialog.show()
            onDispose {
                dialog.setOnDismissListener(null as DialogInterface.OnDismissListener?)
                dialog.dismiss()
            }
        }
    }

    Column {
        Text(text = momentLabel(millis), fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { which = "date" }) {
                Text("Date")
            }
            OutlinedButton(onClick = { which = "time" }) {
                Text("Time")
            }
        }
    }
}

@Composable
internal fun CountdownBuilder(close: () -> Unit, add: (StorySticker) -> Unit) {
    var title by remember { mutableStateOf("") }
    var end by remember { mutableLongStateOf(((System.currentTimeMillis() / 60_000L) + 60L) * 60_000L) }
    var now by remember(end) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(end) {
        if (end - now > 31_536_000_000L) {
            delay((end - now) - 31_536_000_000L)
            now = System.currentTimeMillis()
        }
        if (end > now) {
            delay(end - now)
            now = System.currentTimeMillis()
        }
    }

    val valid = (end - now) in 1L..31_536_000_000L

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Countdown",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 40) title = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Event name") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp)
                    )
                    MomentPicker(end) { end = it }
                    if (valid) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            MomentSticker(
                                StorySticker(
                                    type = "countdown",
                                    question = title.trim().ifEmpty { "Countdown" },
                                    endsAtMs = end
                                )
                            )
                        }
                    } else {
                        Text(
                            text = "Choose a time within the next year.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = close) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                now = System.currentTimeMillis()
                                if (end - now in 1L..31_536_000_000L) {
                                    add(
                                        StorySticker(
                                            type = "countdown",
                                            question = title.trim(),
                                            endsAtMs = end
                                        )
                                    )
                                }
                            },
                            enabled = valid && title.isNotBlank()
                        ) {
                            Text("Add sticker")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MomentSticker(sticker: StorySticker) {
    val timed = sticker.type == "countdown"
    val colors = if (sticker.type == "year") {
        listOf(Color(0xFFFFE47A), Color(0xFFFF963C))
    } else {
        listOf(Color(0xFFF6A1FF), Color(0xFFCEA8FF))
    }

    Column(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .background(Brush.linearGradient(colors), RoundedCornerShape(18.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = sticker.question.take(48),
            color = Color(0xFF191923),
            fontSize = if (timed) 15.sp else 22.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
        if (timed) {
            val now by produceState(initialValue = System.currentTimeMillis(), sticker.endsAtMs) {
                while (value < sticker.endsAtMs) {
                    delay(1000L)
                    value = System.currentTimeMillis()
                }
            }
            Text(
                text = countdownLabel(sticker.endsAtMs, now),
                color = Color(0xFF531E49),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
