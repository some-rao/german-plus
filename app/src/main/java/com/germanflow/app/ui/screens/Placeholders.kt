package com.germanflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.germanflow.app.ui.theme.IOS

/**
 * P2 placeholder screens — each tab renders this shell until its
 * real screen lands in P6. Keeping them in one file until then.
 */
@Composable
fun PlaceholderScreen(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(IOS.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(
            IOS.spacing.xs,
            Alignment.CenterVertically
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = title, style = IOS.typography.displayMedium, color = IOS.colors.textPrimary)
        Text(
            text = subtitle,
            style = IOS.typography.subheadline,
            color = IOS.colors.textSecondary
        )
    }
}

@Composable
fun HomeScreen() = PlaceholderScreen("Home", "Streak · goal · current lesson\n(P6)")
@Composable
fun LearnScreen() = PlaceholderScreen("Learn", "Chapter roadmap\n(P6)")
@Composable
fun VocabScreen() = PlaceholderScreen("Vocab", "Daily deck · chapter words\n(P6)")
@Composable
fun ExamScreen() = PlaceholderScreen("Exam", "Goethe A2 simulations\n(P6)")
@Composable
fun ProfileScreen() = PlaceholderScreen("Profile", "Stats · badges · settings\n(P6)")
