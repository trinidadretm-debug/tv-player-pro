package com.dual.iptvplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay

@Composable
fun OsdProgressBar(
    startEpochMillis: Long,
    endEpochMillis: Long,
    modifier: Modifier = Modifier
) {
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(startEpochMillis, endEpochMillis) {
        while (true) {
            delay(15_000L) // update every 15s
            currentTime = System.currentTimeMillis()
        }
    }

    val progress = remember(currentTime, startEpochMillis, endEpochMillis) {
        if (endEpochMillis > startEpochMillis) {
            val total = (endEpochMillis - startEpochMillis).toFloat()
            val current = (currentTime - startEpochMillis).toFloat()
            (current / total).coerceIn(0f, 1f)
        } else {
            0.5f
        }
    }

    val startText = remember(startEpochMillis) { TimeUtils.formatTime(startEpochMillis) }
    val endText = remember(endEpochMillis) { TimeUtils.formatTime(endEpochMillis) }

    val progressPercent = (progress * 100).toInt()
    val remainingMinutes = remember(currentTime, endEpochMillis) {
        val diff = (endEpochMillis - currentTime) / (1000 * 60)
        diff.coerceAtLeast(0)
    }

    Column(modifier = modifier) {
        // Progress track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.2f))
        ) {
            // Filled bar
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction = progress)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TvCyanAccent)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Time labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = startText,
                color = TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "$progressPercent% (restan $remainingMinutes min)",
                color = TvTextMuted,
                fontSize = 11.sp
            )
            Text(
                text = endText,
                color = TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
