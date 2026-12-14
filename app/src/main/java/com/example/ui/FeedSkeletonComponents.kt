package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.effects.RainbowDustPlaceholder
import com.example.ui.effects.RainbowOrbitSpinner

@Composable
fun rememberShimmerBrush(): Brush {
    val baseFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    return Brush.linearGradient(listOf(baseFill, baseFill))
}

@Composable
fun InstagramFeedLoadingSpinner(
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 32.dp,
    @Suppress("UNUSED_PARAMETER")
    strokeWidth: androidx.compose.ui.unit.Dp = 2.5.dp
) {
    RainbowOrbitSpinner(
        modifier = modifier,
        size = size
    )
}

@Composable
fun HomeFeedPostSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 20.dp)
    ) {
        // Post Header Rainbow Dust Placeholder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RainbowDustPlaceholder(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                speckCount = 64,
                seedOffset = 10
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                RainbowDustPlaceholder(
                    modifier = Modifier
                        .height(13.dp)
                        .width(110.dp),
                    shape = RoundedCornerShape(4.dp),
                    speckCount = 48,
                    seedOffset = 80
                )

                Spacer(modifier = Modifier.height(6.dp))

                RainbowDustPlaceholder(
                    modifier = Modifier
                        .height(10.dp)
                        .width(70.dp),
                    shape = RoundedCornerShape(4.dp),
                    speckCount = 36,
                    seedOffset = 140
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            RainbowDustPlaceholder(
                modifier = Modifier.size(18.dp),
                shape = CircleShape,
                speckCount = 24,
                seedOffset = 190
            )
        }

        // Media Rainbow Dust Container (4:5 vertical photo / video ratio, 520 specks)
        RainbowDustPlaceholder(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 5f),
            shape = RoundedCornerShape(0.dp),
            speckCount = 560,
            seedOffset = 220
        )

        // Action Buttons Placeholders
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(4) { idx ->
                RainbowDustPlaceholder(
                    modifier = Modifier.size(24.dp),
                    shape = CircleShape,
                    speckCount = 28,
                    seedOffset = 800 + idx * 31
                )
                Spacer(modifier = Modifier.width(16.dp))
            }

            Spacer(modifier = Modifier.weight(1f))

            RainbowDustPlaceholder(
                modifier = Modifier.size(24.dp),
                shape = CircleShape,
                speckCount = 28,
                seedOffset = 940
            )
        }

        // Caption Lines Placeholders
        Column(modifier = Modifier.padding(horizontal = 14.dp)) {
            RainbowDustPlaceholder(
                modifier = Modifier
                    .height(12.dp)
                    .fillMaxWidth(0.75f),
                shape = RoundedCornerShape(4.dp),
                speckCount = 56,
                seedOffset = 990
            )

            Spacer(modifier = Modifier.height(6.dp))

            RainbowDustPlaceholder(
                modifier = Modifier
                    .height(12.dp)
                    .fillMaxWidth(0.45f),
                shape = RoundedCornerShape(4.dp),
                speckCount = 42,
                seedOffset = 1060
            )
        }
    }
}

@Composable
fun MediaShimmerPlaceholder(
    modifier: Modifier = Modifier
) {
    RainbowDustPlaceholder(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        speckCount = 540,
        seedOffset = 1120
    )
}

@Composable
fun FeedPaginationLoadingIndicator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        InstagramFeedLoadingSpinner(
            size = 28.dp,
            strokeWidth = 2.5.dp
        )
    }
}
