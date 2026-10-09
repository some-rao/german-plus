package com.germanflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.theme.GermanFlowTheme
import com.germanflow.app.ui.theme.IOS

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GermanFlowTheme {
                P1Showcase()
            }
        }
    }
}

/**
 * P1 showcase — exercises the token system + core components so the
 * design foundation is visibly verified end-to-end (light & dark).
 * Replaced in Phase 2 by the 5-tab glass shell.
 */
@Composable
private fun P1Showcase() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(IOS.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(
            IOS.spacing.md,
            Alignment.CenterVertically
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "GermanFlow", style = IOS.typography.displayLarge, color = IOS.colors.textPrimary)
        Text(
            text = "P1 — Design system is live",
            style = IOS.typography.subheadline,
            color = IOS.colors.textSecondary
        )
        IOSButton(text = "Primary action", onClick = {})
        IOSButton(
            text = "Secondary",
            onClick = {},
            variant = IOSButtonVariant.SECONDARY
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun P1ShowcaseLightPreview() {
    GermanFlowTheme(darkTheme = false) { P1Showcase() }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun P1ShowcaseDarkPreview() {
    GermanFlowTheme(darkTheme = true) { P1Showcase() }
}
