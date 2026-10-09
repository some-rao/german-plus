package com.germanflow.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.germanflow.app.data.progress.Badges
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.AlertAction
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSAlertDialog
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.IOSSwitch
import com.germanflow.app.ui.components.IOSGroupedList
import com.germanflow.app.ui.components.IOSGroupedSurface
import com.germanflow.app.ui.components.IOSRow
import com.germanflow.app.ui.components.IOSRowDivider
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.theme.IOS
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class ProfileDialog { THEME, GOAL, REMINDER_TIME, RESTORE_CONFIRM }

/**
 * Profile tab — stats, achievements, concept book, exams, cloud
 * backup, and every user-facing setting.
 */
@Composable
fun ProfileScreen() {
    val container = LocalAppContainer.current
    val vm = rememberVM { ProfileViewModel(container) }
    val state by vm.fullState.collectAsState()
    val settings by vm.settings.collectAsState()
    val concepts by vm.concepts.collectAsState()
    val attempts by vm.attempts.collectAsState()
    val colors = IOS.colors
    val spacing = IOS.spacing

    var dialog by remember { mutableStateOf<ProfileDialog?>(null) }
    var expandedConcepts by remember { mutableStateOf(false) }
    val appContext = LocalContext.current

    // Backup status auto-clears after a few seconds.
    val backup = vm.backupState
    LaunchedEffect(backup) {
        if (backup is BackupState.Success || backup is BackupState.Failed) {
            delay(4000)
            vm.clearBackupResult()
        }
    }

    // POST_NOTIFICATIONS runtime permission (API 33+).
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.setReminder(true, settings.reminderHour, settings.reminderMinute)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere(),
        contentPadding = PaddingValues(top = spacing.lg, bottom = TabBarInset),
        verticalArrangement = Arrangement.spacedBy(spacing.xs)
    ) {
        // ── Header ──
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.gutter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.accentBlue.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = "Profile",
                        tint = colors.accentBlue,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vm.authUser?.let {
                            if (it.isAnonymous) "Guest learner" else "Signed in"
                        } ?: "Guest learner",
                        style = IOS.typography.title,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Day ${state.user.currentStreak} streak · ${state.user.totalMinutes} min studied",
                        style = IOS.typography.footnote,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // ── Stats tiles ──
        item {
            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                IOSCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatTile(
                            value = "${state.user.currentStreak}",
                            label = "streak",
                            tint = colors.accentAmber,
                            icon = Icons.Rounded.LocalFireDepartment,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.totalReviews}",
                            label = "reviews",
                            icon = Icons.Rounded.Replay,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.examsPassed}",
                            label = "exams passed",
                            icon = Icons.Rounded.School,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.conceptsSaved}",
                            label = "concepts",
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ── Achievements ──
        item { IOSSectionHeader(text = "Achievements", icon = Icons.Rounded.EmojiEvents) }
        item {
            val badges = Badges.compute(state.user, state.sectionsDone, state.user.examsPassed)
            Column(modifier = Modifier.padding(horizontal = spacing.gutter)) {
                IOSCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) { badges.take(4).forEach { BadgeTile(it) } }
                    Spacer(Modifier.height(spacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) { badges.drop(4).forEach { BadgeTile(it) } }
                }
            }
        }

        // ── Concept book ──
        item { IOSSectionHeader(text = "Concept book", icon = Icons.AutoMirrored.Rounded.MenuBook) }
        item {
            IOSGroupedList {
                IOSGroupedSurface {
                    IOSRow(
                        label = "Saved concepts",
                        value = "${concepts.size}",
                        icon = Icons.Rounded.Bookmark,
                        iconTint = colors.accentIndigo,
                        onClick = { expandedConcepts = !expandedConcepts }
                    )
                    if (expandedConcepts && concepts.isNotEmpty()) {
                        IOSRowDivider()
                        concepts.forEachIndexed { i, concept ->
                            if (i > 0) IOSRowDivider(insetStart = spacing.gutter)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.gutter, vertical = spacing.sm)
                            ) {
                                Text(
                                    text = concept.title,
                                    style = IOS.typography.body,
                                    color = colors.accentIndigo,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = concept.rule,
                                    style = IOS.typography.footnote,
                                    color = colors.textSecondary
                                )
                                if (concept.exampleGerman.isNotBlank()) {
                                    Text(
                                        text = concept.exampleGerman,
                                        style = IOS.typography.caption,
                                        color = colors.textTertiary
                                    )
                                }
                            }
                        }
                    }
                    if (concepts.isEmpty()) {
                        IOSRowDivider()
                        IOSRow(
                            label = "Save concepts from exam questions",
                            icon = Icons.Rounded.BookmarkBorder,
                            iconTint = colors.textSecondary,
                            showChevron = false
                        )
                    }
                }
            }
        }

        // ── Exams ──
        if (attempts.isNotEmpty()) {
            item { IOSSectionHeader(text = "Exam history", icon = Icons.Rounded.History) }
            item {
                IOSGroupedList {
                    IOSGroupedSurface {
                        attempts.take(5).forEachIndexed { i, attempt ->
                            if (i > 0) IOSRowDivider()
                            IOSRow(
                                label = attempt.chapterId.replace("chapter_", "Chapter ").ifBlank { "Exam" },
                                value = "${attempt.scorePercent}% ${if (attempt.passed) "✓" else "·"}",
                                icon = Icons.Rounded.Quiz,
                                iconTint = if (attempt.passed) colors.accentPrimary else colors.accentAmber,
                                showChevron = false
                            )
                        }
                    }
                }
            }
        }

        // ── Cloud backup ──
        item { IOSSectionHeader(text = "Cloud backup", icon = Icons.Rounded.Cloud) }
        item {
            val statusText = when (val b = vm.backupState) {
                is BackupState.Working -> b.label
                is BackupState.Success -> b.message
                is BackupState.Failed -> b.message
                BackupState.Idle -> vm.lastBackupAt?.let {
                    "Last backup: ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))}"
                } ?: "Progress is stored on this device"
            }
            IOSGroupedList(footer = statusText) {
                IOSGroupedSurface {
                    if (vm.authUser == null) {
                        IOSRow(
                            label = "Sign in for backup",
                            value = "Off",
                            icon = Icons.Rounded.CloudUpload,
                            iconTint = colors.accentBlue,
                            onClick = vm::signIn
                        )
                        IOSRowDivider()
                        IOSRow(
                            label = "Keeps streak & progress safe",
                            icon = Icons.Rounded.Security,
                            iconTint = colors.accentPrimary,
                            showChevron = false
                        )
                    } else {
                        IOSRow(
                            label = "Back up now",
                            icon = Icons.Rounded.Cloud,
                            iconTint = colors.accentBlue,
                            onClick = vm::backup
                        )
                        IOSRowDivider()
                        IOSRow(
                            label = "Restore from cloud",
                            icon = Icons.Rounded.CloudDownload,
                            iconTint = colors.accentIndigo,
                            onClick = vm::prepareRestore
                        )
                        IOSRowDivider()
                        IOSRow(
                            label = "Sign out",
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            iconTint = colors.accentDestructive,
                            onClick = vm::signOut
                        )
                    }
                }
            }
        }

        // ── Settings ──
        item { IOSSectionHeader(text = "Settings", icon = Icons.Rounded.Settings) }
        item {
            IOSGroupedList(footer = "Dynamic blur follows Reduce Motion — turn it off on low-end devices.") {
                IOSGroupedSurface {
                    IOSRow(
                        label = "Appearance",
                        value = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.LIGHT -> "Light"
                            else -> "Dark"
                        },
                        icon = Icons.Rounded.Palette,
                        iconTint = colors.accentIndigo,
                        onClick = { dialog = ProfileDialog.THEME }
                    )
                    IOSRowDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            IOSRow(
                                label = "Reduce dynamic blur",
                                icon = Icons.Rounded.BlurOn,
                                iconTint = colors.accentBlue,
                                showChevron = false
                            )
                        }
                        IOSSwitch(
                            checked = settings.reduceDynamicBlur,
                            onCheckedChange = vm::setReduceBlur,
                            modifier = Modifier.padding(end = spacing.md)
                        )
                    }
                    IOSRowDivider()
                    IOSRow(
                        label = "Daily goal",
                        value = "${settings.dailyGoalMinutes} min",
                        icon = Icons.Rounded.Flag,
                        iconTint = colors.accentPrimary,
                        onClick = { dialog = ProfileDialog.GOAL }
                    )
                }
            }
        }

        item {
            IOSGroupedList(footer = "A gentle nudge at the time you choose. Re-arms after reboot when the app opens.") {
                IOSGroupedSurface {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            IOSRow(
                                label = "Daily reminder",
                                icon = Icons.Rounded.Notifications,
                                iconTint = colors.accentAmber,
                                showChevron = false
                            )
                        }
                        IOSSwitch(
                            checked = settings.reminderEnabled,
                            onCheckedChange = { want ->
                                if (want && Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(
                                        appContext,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.setReminder(want, settings.reminderHour, settings.reminderMinute)
                                }
                            },
                            modifier = Modifier.padding(end = spacing.md)
                        )
                    }
                    if (settings.reminderEnabled) {
                        IOSRowDivider()
                        IOSRow(
                            label = "Reminder time",
                            value = "%02d:%02d".format(settings.reminderHour, settings.reminderMinute),
                            icon = Icons.Rounded.Schedule,
                            iconTint = colors.accentAmber,
                            onClick = { dialog = ProfileDialog.REMINDER_TIME }
                        )
                    }
                }
            }
        }

        // ── About ──
        item { IOSSectionHeader(text = "About", icon = Icons.Rounded.Info) }
        item {
            IOSGroupedList(footer = "GermanFlow · curriculum from the public content repo.") {
                IOSGroupedSurface {
                    IOSRow(
                        label = "Version",
                        value = appVersion(),
                        icon = Icons.Rounded.Info,
                        iconTint = colors.accentBlue,
                        showChevron = false
                    )
                    IOSRowDivider()
                    IOSRow(
                        label = "Content",
                        value = "Bundled + OTA",
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        iconTint = colors.accentIndigo,
                        showChevron = false
                    )
                }
            }
        }
        item { Spacer(Modifier.height(spacing.md)) }
    }

    // ── Dialogs ──
    when (dialog) {
        ProfileDialog.THEME -> IOSAlertDialog(
            onDismiss = { dialog = null },
            title = "Appearance",
            message = "Choose how GermanFlow looks."
        ) {
            listOf(
                ThemeMode.SYSTEM to "System",
                ThemeMode.LIGHT to "Light",
                ThemeMode.DARK to "Dark"
            ).forEach { (mode, label) ->
                AlertAction(
                    label = if (settings.themeMode == mode) "$label ✓" else label,
                    emphasised = settings.themeMode == mode,
                    onClick = {
                        vm.setThemeMode(mode)
                        dialog = null
                    }
                )
            }
            AlertAction(label = "Cancel", onClick = { dialog = null })
        }

        ProfileDialog.GOAL -> IOSAlertDialog(
            onDismiss = { dialog = null },
            title = "Daily goal",
            message = "How long do you want to study each day?"
        ) {
            listOf(10, 15, 20, 30, 60).forEach { minutes ->
                AlertAction(
                    label = if (settings.dailyGoalMinutes == minutes) "$minutes min ✓" else "$minutes min",
                    emphasised = settings.dailyGoalMinutes == minutes,
                    onClick = {
                        vm.setDailyGoal(minutes)
                        dialog = null
                    }
                )
            }
            AlertAction(label = "Cancel", onClick = { dialog = null })
        }

        ProfileDialog.REMINDER_TIME -> IOSAlertDialog(
            onDismiss = { dialog = null },
            title = "Reminder time",
            message = "When should we nudge you?"
        ) {
            listOf(7 to 0, 12 to 0, 19 to 0, 21 to 0).forEach { (h, m) ->
                val label = "%02d:%02d".format(h, m)
                val active = settings.reminderHour == h && settings.reminderMinute == m
                AlertAction(
                    label = if (active) "$label ✓" else label,
                    emphasised = active,
                    onClick = {
                        vm.setReminder(true, h, m)
                        dialog = null
                    }
                )
            }
            AlertAction(label = "Cancel", onClick = { dialog = null })
        }

        ProfileDialog.RESTORE_CONFIRM -> {
            val snapshot = vm.restorePreview
            IOSAlertDialog(
                onDismiss = { vm.dismissRestore(); dialog = null },
                title = "Restore backup?",
                message = snapshot?.let {
                    "Replaces this device's progress with your backup from " +
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(it.savedAt)) + "."
                } ?: "No backup selected.",
                actions = {
                    AlertAction(
                        label = "Restore",
                        emphasised = true,
                        enabled = snapshot != null,
                        onClick = {
                            vm.confirmRestore()
                            dialog = null
                        }
                    )
                    AlertAction(label = "Cancel", onClick = { vm.dismissRestore(); dialog = null })
                }
            )
        }

        null -> Unit
    }

    // Auto-open restore confirmation once the snapshot arrives.
    LaunchedEffect(vm.restorePreview != null) {
        if (vm.restorePreview != null) dialog = ProfileDialog.RESTORE_CONFIRM
    }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
        }.getOrDefault("—")
    }
}
