package com.germanflow.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.germanflow.app.ui.theme.IOS

/**
 * A transient notice that slides+fades in above the tab bar —
 * "Added to deck", "+10 XP", "Streak saved".
 *
 * The unique [QueueActionNotice.id] lets a repeated action restart the
 * animation (AnimatedContent keys on it). Accessibility: polite live
 * region, announced once without interrupting the current speech.
 */
data class QueueActionNotice(
    val id: Int,
    val message: String
)

@Composable
fun QueueActionNoticeHost(
    notice: QueueActionNotice?,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = notice,
        modifier = modifier,
        transitionSpec = {
            (slideInVertically { it / 2 } + fadeIn())
                .togetherWith(slideOutVertically { -it / 2 } + fadeOut())
        },
        contentKey = { it?.id },
        label = "queueActionNotice"
    ) { current ->
        if (current != null) {
            // Spotify-style: near-black plate, compact, readable over anything.
            Text(
                text = current.message,
                color = Color(0xFFECECEC),
                fontSize = 14.sp,
                modifier = Modifier
                    .padding(horizontal = 48.dp)
                    .shadow(4.dp, RoundedCornerShape(5.dp))
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF282828), RoundedCornerShape(5.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}
