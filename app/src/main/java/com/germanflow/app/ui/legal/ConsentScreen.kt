package com.germanflow.app.ui.legal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS

/**
 * First-run analytics consent — the GDPR gate, and the ONLY thing in the
 * app that consent gates (backup, content sync, reminders and every
 * learning feature run identically either way; see
 * [com.germanflow.app.core.Analytics]).
 *
 * Shape of the prompt, and why:
 *  - a full screen, not a modal — no dimming scrim over the product, no
 *    dialog the learner has to dismiss to reach anything;
 *  - `s.consent.accept` and `s.consent.decline` are the same width, the
 *    same 52dp height and one tap each, so refusing costs exactly what
 *    agreeing costs. Declining is a GHOST button with a hairline edge, not
 *    a greyed-out stub: a pre-checked or hard-to-decline prompt is not
 *    consent;
 *  - the explanation and a route to the policy come BEFORE the buttons, so
 *    the choice can be informed;
 *  - answering once is final — the flag is persisted and Profile's privacy
 *    toggle (`s.profile.analyticsToggle`) owns it from then on.
 *
 * Rendered by MainActivity only after the onboarding tour is dismissed
 * (never two first-run screens at once) and only while no answer exists on
 * disk. The privacy link comes back through [onOpenPrivacy]: the shell's
 * NavHost ([com.germanflow.app.ui.navigation.Routes.PRIVACY]) is not
 * composed at this point, so MainActivity swaps in the same [LegalScreen]
 * the shell pushes instead of a route.
 */
@Composable
fun ConsentScreen(
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing

    Box(
        modifier = modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        // Two nested Boxes rather than one centred, scrollable Column: the
        // inner Box centres the copy when it fits (a scrollable Column is
        // not guaranteed to distribute the leftover space), and because the
        // column takes the box's own height once it is taller, the top of
        // the content is never pushed off-screen either. Either way both
        // actions stay reachable on a short or sideways screen — burying
        // "Not now" below the fold would make refusing the harder choice.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.gutter, vertical = spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(spacing.hero)
                        .clip(RoundedCornerShape(spacing.radiusXl))
                        .background(colors.accentBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = colors.accentBlue,
                        modifier = Modifier.size(spacing.xl)
                    )
                }

                Spacer(Modifier.height(spacing.xl))
                Text(
                    text = s.consent.title,
                    style = IOS.typography.displayMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = s.consent.body,
                    style = IOS.typography.body,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(spacing.lg))
                // The policy has to be readable BEFORE the choice is made,
                // so the link sits above the buttons rather than after them.
                IOSButton(
                    text = s.profile.openPrivacy,
                    onClick = onOpenPrivacy,
                    variant = IOSButtonVariant.GHOST,
                    height = spacing.minTouchTarget
                )

                // Equal footing: same width, same height, one tap each, no
                // delay or confirmation step on either path.
                Spacer(Modifier.height(spacing.xxl))
                IOSButton(
                    text = s.consent.accept,
                    onClick = onAccept,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(spacing.xs))
                IOSButton(
                    text = s.consent.decline,
                    onClick = onDecline,
                    variant = IOSButtonVariant.GHOST,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = s.consent.footer,
                    style = IOS.typography.caption,
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
