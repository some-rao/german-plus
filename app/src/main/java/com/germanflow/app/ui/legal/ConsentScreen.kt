package com.germanflow.app.ui.legal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.components.rememberTick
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
 *  - ONE full-width Continue button plus a plainly visible checkbox that
 *    starts TICKED: a learner who wants to decline unchecks the box and
 *    presses Continue, and [onContinue] reports exactly what the box said.
 *    This is a deliberate product decision and it is the WEAKER of the two
 *    designs legally — under EDPB guidance, and in the Planet49 line of
 *    case law (CJEU C‑673/17, later joined by C‑252/21 and C‑413/21 P),
 *    consent must be a deliberate act, so a pre-ticked box is not, by
 *    itself, freely given consent. It is documented rather than glossed
 *    over because pretending otherwise would be worse than shipping it:
 *    the box is unambiguously visible, sits directly above the button it
 *    governs, is one tap from off, has a 44dp target and a TalkBack
 *    "checked" role, and declining is never obstructed — the same
 *    Continue button carries "no" as readily as "yes". If this app is ever
 *    aimed at the EU specifically, this is the first thing to revisit;
 *    see also the matching note on [com.germanflow.app.ui.i18n.ConsentStrings.checkbox].
 *  - the explanation and a route to the policy come BEFORE the action, so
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
 *
 * @param onContinue hands over the box's value as it stands when the
 * button is pressed — `true` = share analytics, `false` = don't. One
 * callback, because the button is one button; the choice lives in the box.
 */
@Composable
fun ConsentScreen(
    onContinue: (allowAnalytics: Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing

    // Ticked by default (the product decision described above).
    // rememberSaveable, not remember: a rotation must not silently flip a
    // box the learner has just unchecked — the answer they are about to
    // give has to survive the config change they did not ask for.
    var allowAnalytics by rememberSaveable { mutableStateOf(true) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        // Two nested Boxes rather than one centred, scrollable Column: the
        // inner Box centres the copy when it fits (a scrollable Column is
        // not guaranteed to distribute the leftover space), and because the
        // column takes the box's own height once it is taller, the top of
        // the content is never pushed off-screen either. Either way the
        // action stays reachable on a short or sideways screen — burying
        // the checkbox below the fold would make refusing the harder choice.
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
                // so the link sits above the action rather than after it.
                IOSButton(
                    text = s.profile.openPrivacy,
                    onClick = onOpenPrivacy,
                    variant = IOSButtonVariant.GHOST,
                    height = spacing.minTouchTarget
                )

                // The whole row toggles, not just the 24dp box: the choice
                // and the control that expresses it are the same tap target.
                Spacer(Modifier.height(spacing.xxl))
                ConsentCheckboxRow(
                    checked = allowAnalytics,
                    onCheckedChange = { allowAnalytics = it },
                    label = s.consent.checkbox,
                    modifier = Modifier.fillMaxWidth()
                )

                // ONE button for both answers — see the class KDoc for why
                // that is the weaker design and why it was still chosen.
                Spacer(Modifier.height(spacing.lg))
                IOSButton(
                    text = s.consent.continueButton,
                    onClick = { onContinue(allowAnalytics) },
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

/**
 * The consent checkbox: a 24dp squircle in an `IOS.spacing.minTouchTarget`-tall
 * row, built here rather than in `ui/components` because ConsentScreen is
 * its only caller and a shared component with one user is a shared
 * component nobody can change safely.
 *
 * Visual language is lifted from [com.germanflow.app.ui.components.IOSSwitch]
 * — accent-primary fill when on, a neutral plate when off, no ripple, and
 * the same [rememberTick] haptic on toggle — so the two "is this on?"
 * controls in the app read as the same idea. The unchecked state is an
 * outlined EMPTY plate rather than a grey one: an empty box is what a
 * learner is scanning for, and a filled grey box reads as "on" at a glance.
 *
 * [androidx.compose.foundation.selection.toggleable] (not `clickable`)
 * carries the `Role.Checkbox`, so TalkBack announces "checked"/"not
 * checked" and double-tap to change — a plain clickable would read the
 * label and nothing else, leaving the state unheard.
 */
@Composable
private fun ConsentCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val tick = rememberTick()
    val interactionSource = remember { MutableInteractionSource() }

    val boxSize = 24.dp
    val checkSize = 16.dp

    Row(
        modifier = modifier
            .heightIn(min = spacing.minTouchTarget)
            .clip(RoundedCornerShape(spacing.radiusMd))
            // Grouped-list field, the same fill IOSSwitch uses for its OFF
            // track — it makes the row read as a control, not as body copy.
            .background(colors.fillTertiary)
            .padding(horizontal = spacing.md, vertical = spacing.xs)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = {
                    tick()
                    onCheckedChange(it)
                },
                interactionSource = interactionSource,
                indication = null
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .clip(RoundedCornerShape(7.dp))
                .background(if (checked) colors.accentPrimary else colors.cardElevated)
                .then(
                    if (checked) Modifier
                    else Modifier.border(spacing.hairline, colors.hairline, RoundedCornerShape(7.dp))
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(checkSize)
                )
            }
        }

        Spacer(Modifier.width(spacing.sm))
        Text(
            text = label,
            style = IOS.typography.body,
            color = colors.textPrimary
        )
    }
}
