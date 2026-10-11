package com.germanflow.app.ui.legal

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LegalSection
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.screens.DetailTopBar
import com.germanflow.app.ui.theme.IOS
import java.text.DateFormat
import java.util.Date

/**
 * HOSTED privacy policy URL — the one Google Play actually checks.
 *
 * EMPTY ON PURPOSE. There is no hosted policy yet, so this ships as "" and
 * every caller hides the "open online" action while it is blank: a button
 * that opens nothing is worse than no button, and Play's policy validator
 * wants a real URL, not a placeholder. Fill this single constant in once
 * the policy is online (that is the ONLY edit needed — the screen renders
 * the link action from it in both the loaded and empty states).
 */
private const val PRIVACY_URL = ""

/**
 * Privacy policy — pushed detail route [com.germanflow.app.ui.navigation.Routes.PRIVACY]
 * (tab bar hides, back returns) and also the surface the first-run consent
 * prompt swaps to, because the NavHost does not exist yet before the shell
 * composes.
 *
 * Content comes from `s.legal.sections` only. That group deliberately has
 * NO compiled-in default (see [com.germanflow.app.ui.i18n.LegalStrings]):
 * a policy baked into the binary can silently go stale, and a stale policy
 * is invisible while a missing one is not. So the EMPTY case here is not a
 * bug state to paper over — it is the designed degradation: explain that
 * the in-app copy could not be loaded and offer [PRIVACY_URL] (the hosted
 * copy, which Play requires regardless) instead of rendering a blank page.
 *
 * Insets: the shell's NavHost already applies and consumes
 * `WindowInsets.safeDrawing`, so re-applying it inside the shell is a no-op
 * — but this screen is also composed BEFORE the shell from the consent
 * prompt, where nothing else applies insets. One modifier covers both.
 */
@Composable
fun LegalScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val context = LocalContext.current
    val sections = s.legal.sections
    val hasLink = PRIVACY_URL.isNotBlank()

    // Formatted here, not in the string table: date rendering is a UI
    // concern (locale-dependent) — same call ConceptsScreen uses for
    // "Saved %s". The date is the package's last update, i.e. when this
    // copy of the policy shipped, which is the honest "last updated" for
    // an offline document; the string table carries no date of its own.
    val updatedOn = remember(context) {
        val shippedAt = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        }.getOrDefault(System.currentTimeMillis())
        DateFormat.getDateInstance(DateFormat.LONG).format(Date(shippedAt))
    }

    // Never throw past the caller: no browser installed, malformed URL —
    // all silent from the user's point of view (the button is only ever
    // rendered with a non-blank target).
    val openPolicy = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
        }
        Unit
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            DetailTopBar(title = s.legal.privacyTitle, onBack = onBack)

            if (sections.isEmpty()) {
                // The important branch: string asset missing, malformed, or
                // a build where the policy was never bundled. Never blank.
                EmptyPolicyState(
                    modifier = Modifier.weight(1f),
                    hasLink = hasLink,
                    onOpenPolicy = openPolicy
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = spacing.xs, bottom = spacing.xxl),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    item(key = "updated") {
                        Text(
                            text = s.legal.privacyUpdated.format(updatedOn),
                            style = IOS.typography.footnote,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.gutter, vertical = spacing.xxs)
                        )
                    }

                    itemsIndexed(
                        items = sections,
                        key = { index, section -> "$index:${section.heading}" }
                    ) { _, section ->
                        PolicySectionCard(section)
                    }

                    if (hasLink) {
                        item(key = "link") {
                            LinkAction(onOpenPolicy = openPolicy)
                        }
                    }
                }
            }
        }
    }
}

/** One heading + paragraphs block, in the app's own grouped-card surface. */
@Composable
private fun PolicySectionCard(section: LegalSection) {
    val colors = IOS.colors
    val spacing = IOS.spacing

    IOSCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter),
        contentPadding = Modifier.padding(spacing.md)
    ) {
        Text(
            text = section.heading,
            style = IOS.typography.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
        section.paragraphs.forEach { paragraph ->
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = paragraph,
                style = IOS.typography.body,
                color = colors.textSecondary
            )
        }
    }
}

/**
 * Empty-sections fallback: says the in-app copy is not available and
 * offers the hosted policy — but only when [PRIVACY_URL] is filled in.
 *
 * The two strings are LITERALS: i18n has no key for "the policy failed to
 * load" (the JSON and compiled tables are owned elsewhere and were not to
 * be edited), so they sit here until one exists.
 */
@Composable
private fun EmptyPolicyState(
    modifier: Modifier = Modifier,
    hasLink: Boolean,
    onOpenPolicy: () -> Unit
) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    val s = LocalStrings.current

    Column(
        // `weight(1f)` comes in from the caller's ColumnScope — a plain
        // helper composable has no scope receiver of its own.
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter, vertical = spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = s.legal.policyUnavailableTitle,
            style = IOS.typography.headline,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = s.legal.policyUnavailableBody,
            style = IOS.typography.footnote,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (hasLink) {
            Spacer(Modifier.height(spacing.lg))
            LinkAction(onOpenPolicy = onOpenPolicy)
        }
    }
}

/**
 * "Open policy online" — omitted entirely (never disabled, never shown
 * greyed) when [PRIVACY_URL] is blank, because a dead action is a lie.
 */
@Composable
private fun LinkAction(onOpenPolicy: () -> Unit) {
    val spacing = IOS.spacing
    val s = LocalStrings.current

    IOSButton(
        text = s.legal.privacyLink,
        onClick = onOpenPolicy,
        variant = IOSButtonVariant.SECONDARY,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter)
    )
}
