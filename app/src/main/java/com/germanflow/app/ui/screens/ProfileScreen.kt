package com.germanflow.app.ui.screens

import android.Manifest
import android.content.Context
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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.material.icons.rounded.SaveAlt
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
import com.germanflow.app.ui.components.AlertRule
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSCard
import com.germanflow.app.ui.components.IOSAlertDialog
import com.germanflow.app.ui.components.IOSSectionHeader
import com.germanflow.app.ui.components.IOSSwitch
import com.germanflow.app.ui.components.IOSGroupedList
import com.germanflow.app.ui.components.IOSGroupedSurface
import com.germanflow.app.ui.components.IOSRow
import com.germanflow.app.ui.components.IOSRowDivider
import com.germanflow.app.ui.components.WheelPicker
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class ProfileDialog { THEME, GOAL, REMINDER_TIME, RESTORE_CONFIRM, DELETE_CONFIRM }

/**
 * Profile tab — stats, achievements, concept book, exams, account,
 * cloud backup, and every user-facing setting.
 *
 * WHY strings: every label here is app chrome, so it comes from
 * [LocalStrings] (English). German only appears inside saved-concept
 * examples, which are learning content and stay untouched.
 *
 * @param onOpenConcepts opens the pushed saved-concepts route. A default
 * no-op so this tab composes inside the shell before that route is wired;
 * the shell (which owns the NavController) supplies the real navigate().
 */
@Composable
fun ProfileScreen(onOpenConcepts: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ProfileViewModel(container) }
    val state by vm.fullState.collectAsState()
    val settings by vm.settings.collectAsState()
    val concepts by vm.concepts.collectAsState()
    val attempts by vm.attempts.collectAsState()
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing

    var dialog by remember { mutableStateOf<ProfileDialog?>(null) }
    val appContext = LocalContext.current

    // Backup status auto-clears after a few seconds.
    val backup = vm.backupState
    LaunchedEffect(backup) {
        // NotFound is terminal too — it used to be a Failed with a baked-in
        // sentence, and must still auto-clear like the other outcomes.
        if (backup is BackupState.Success ||
            backup is BackupState.Failed ||
            backup is BackupState.NotFound
        ) {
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

    // GDPR export. CreateDocument makes the system picker open the "save as"
    // flow and hand back a Uri we may write to for this result only — no
    // storage permission, which matters because the manifest deliberately
    // declares just INTERNET and POST_NOTIFICATIONS. A dismissed picker
    // returns null and is a silent no-op: "not now" is not an error.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) vm.exportTo(uri) }

    // Export status auto-clears like the backup status line.
    val export = vm.exportState
    LaunchedEffect(export) {
        if (export is ExportState.Done || export is ExportState.Failed) {
            delay(4000)
            vm.clearExportResult()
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
                        contentDescription = s.profile.a11yProfile,
                        tint = colors.accentBlue,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vm.authUser?.let {
                            if (it.isAnonymous) s.profile.guest else s.profile.signedIn
                        } ?: s.profile.guest,
                        style = IOS.typography.title,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = s.profile.streakLine.format(state.user.currentStreak, state.user.totalMinutes),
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
                            label = s.profile.statStreak,
                            tint = colors.accentAmber,
                            icon = Icons.Rounded.LocalFireDepartment,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.totalReviews}",
                            label = s.profile.statReviews,
                            icon = Icons.Rounded.Replay,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.examsPassed}",
                            label = s.profile.statExamsPassed,
                            icon = Icons.Rounded.School,
                            modifier = Modifier.weight(1f)
                        )
                        StatTile(
                            value = "${state.user.conceptsSaved}",
                            label = s.profile.statConcepts,
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ── Achievements ──
        item { IOSSectionHeader(text = s.profile.achievements, icon = Icons.Rounded.EmojiEvents) }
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
        // A single row into the pushed concepts screen, not an inline list:
        // rule text needs a full-width surface to be readable, and the count
        // is all this tab needs to say.
        item { IOSSectionHeader(text = s.profile.conceptBook, icon = Icons.AutoMirrored.Rounded.MenuBook) }
        item {
            IOSGroupedList {
                IOSGroupedSurface {
                    IOSRow(
                        label = s.profile.savedConcepts,
                        value = "${concepts.size}",
                        icon = Icons.Rounded.Bookmark,
                        iconTint = colors.accentIndigo,
                        onClick = onOpenConcepts
                    )
                    if (concepts.isEmpty()) {
                        IOSRowDivider()
                        IOSRow(
                            label = s.profile.saveConceptsHint,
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
            item { IOSSectionHeader(text = s.profile.examHistory, icon = Icons.Rounded.History) }
            item {
                IOSGroupedList {
                    IOSGroupedSurface {
                        attempts.take(5).forEachIndexed { i, attempt ->
                            if (i > 0) IOSRowDivider()
                            // The stored id is chrome ("chapter_01"); only the label
                            // template is English — the chapter itself is JSON content.
                            val suffix = attempt.chapterId.removePrefix("chapter_")
                            IOSRow(
                                label = if (suffix.isBlank()) s.profile.examFallback
                                else s.profile.chapterLabel.format(suffix),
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

        // ── Account ──
        // WHY above cloud backup: an anonymous uid is device-local and
        // unrecoverable, so until the user can see which identity a backup
        // belongs to, "backed up" quietly means "saved on this phone".
        item { IOSSectionHeader(text = s.profile.account, icon = Icons.Rounded.Person) }
        item {
            val user = vm.authUser
            val linked = user?.isGoogleLinked == true
            val identityLabel = when {
                user == null -> null
                // Email is the proof the link landed — and the only address
                // another device could ever restore from.
                linked -> user.email?.takeIf { it.isNotBlank() }
                    ?.let { s.profile.signedInAs.format(it) } ?: s.profile.signedIn
                else -> s.profile.guest
            }
            when {
                // Not configured on this build (no generated web client id):
                // a sign-in button here would be a promise the app cannot
                // keep, so the section states the identity and stops.
                !vm.googleAvailable -> IOSGroupedList {
                    IOSGroupedSurface {
                        IOSRow(
                            label = identityLabel ?: s.profile.guest,
                            icon = if (linked) Icons.Rounded.AccountCircle else Icons.Rounded.Person,
                            iconTint = colors.accentBlue,
                            showChevron = false
                        )
                    }
                }

                vm.googleSignInBusy -> IOSGroupedList(footer = s.profile.accountFooter) {
                    IOSGroupedSurface {
                        IOSRow(
                            label = s.profile.connectingGoogle,
                            icon = Icons.Rounded.AccountCircle,
                            iconTint = colors.accentBlue,
                            showChevron = false
                        )
                    }
                }

                // Signed out, or signed in but NOT Google-linked — the guest
                // state is the whole point of this section: backup still
                // cannot leave this device until the link happens.
                user == null || !linked -> IOSGroupedList(footer = s.profile.accountFooter) {
                    IOSGroupedSurface {
                        if (user != null) {
                            IOSRow(
                                label = s.profile.guest,
                                icon = Icons.Rounded.Person,
                                iconTint = colors.textSecondary,
                                showChevron = false
                            )
                            IOSRowDivider()
                        }
                        IOSRow(
                            label = s.profile.continueWithGoogle,
                            icon = Icons.Rounded.AccountCircle,
                            iconTint = colors.accentBlue,
                            onClick = { vm.signInWithGoogle(appContext) }
                        )
                    }
                }

                else -> IOSGroupedList(footer = s.profile.accountFooter) {
                    IOSGroupedSurface {
                        IOSRow(
                            label = identityLabel ?: s.profile.signedIn,
                            icon = Icons.Rounded.AccountCircle,
                            iconTint = colors.accentBlue,
                            showChevron = false
                        )
                        IOSRowDivider()
                        IOSRow(
                            label = s.profile.signOut,
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            iconTint = colors.accentDestructive,
                            onClick = vm::signOut
                        )
                    }
                }
            }
        }

        // ── Data export (GDPR right to portability) ──
        // Deliberately INSIDE the Account section, before deletion: export
        // and delete are the two data rights a user comes here for, and the
        // order is "take a copy first, destroy second". It also has to live
        // somewhere that exists for guests — the cloud backup section's rows
        // do not — because a guest's progress is their data too.
        item {
            val statusText = when (vm.exportState) {
                ExportState.Working -> s.profile.exporting
                ExportState.Done -> s.profile.exported
                // This branch owns its own copy — the data layer sends a
                // typed reason, never a sentence.
                is ExportState.Failed -> s.profile.exportFailed
                ExportState.Idle -> s.profile.exportFooter
            }
            IOSGroupedList(footer = statusText) {
                IOSGroupedSurface {
                    IOSRow(
                        label = s.profile.exportData,
                        icon = Icons.Rounded.SaveAlt,
                        iconTint = colors.accentPrimary,
                        onClick = { exportLauncher.launch(suggestedExportName()) }
                    )
                }
            }
        }

        // ── Account deletion ──
        // Its own group, below sign-out and OUTSIDE every branch of the
        // identity group above: Play requires the deletion path to exist for
        // every account shape (guest, Google-linked, and a build with no
        // Google at all), and its footer must claim a cloud backup only when
        // one actually exists.
        item {
            IOSGroupedList(
                footer = if (vm.authUser?.isGoogleLinked == true) {
                    s.profile.deleteAccountFooter
                } else {
                    s.profile.deleteGuestFooter
                }
            ) {
                IOSGroupedSurface {
                    // A filled destructive block rather than a red label row:
                    // this is the one control on the screen that must not be
                    // mis-tapped into, and iOS fills destructive buttons in
                    // contexts where the tap is the start of a chain.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md)
                    ) {
                        IOSButton(
                            text = s.profile.deleteAccount,
                            variant = IOSButtonVariant.DESTRUCTIVE,
                            onClick = { dialog = ProfileDialog.DELETE_CONFIRM },
                            modifier = Modifier.fillMaxWidth(),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                }
            }
        }

        // ── Cloud backup ──
        item { IOSSectionHeader(text = s.profile.cloudBackup, icon = Icons.Rounded.Cloud) }
        item {
            val statusText = when (val b = vm.backupState) {
                is BackupState.Working -> when (b.kind) {
                    BackupState.Step.BACKUP -> s.profile.backupBackingUp
                    BackupState.Step.FETCH -> s.profile.backupFetching
                    BackupState.Step.RESTORE -> s.profile.backupRestoring
                }
                // FETCH resolves to Idle or NotFound, never Success — but the
                // enum forces a branch, so it mirrors the in-progress copy
                // rather than inventing a third outcome.
                is BackupState.Success -> when (b.kind) {
                    BackupState.Step.BACKUP -> s.profile.backupSuccess
                    BackupState.Step.FETCH -> s.profile.backupFetching
                    BackupState.Step.RESTORE -> s.profile.backupRestored
                }
                // "No backup exists" is an expected outcome with its own copy,
                // not an error sentence.
                is BackupState.NotFound -> s.profile.backupNone
                // Arbitrary data-layer text (auth/network) — not translatable.
                is BackupState.Failed -> b.message
                BackupState.Idle -> vm.lastBackupAt?.let {
                    s.profile.lastBackup.format(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)))
                } ?: s.profile.deviceOnly
            }
            IOSGroupedList(footer = statusText) {
                IOSGroupedSurface {
                    // The old "Sign in for backup" row is gone: signing in is
                    // an ACCOUNT action now (section above), and an anonymous
                    // sign-in here was exactly the trap that made backup
                    // device-bound. Backup itself only appears once there is
                    // a session to attach it to.
                    if (vm.authUser == null) {
                        IOSRow(
                            label = s.profile.keepsSafe,
                            icon = Icons.Rounded.Security,
                            iconTint = colors.accentPrimary,
                            showChevron = false
                        )
                    } else {
                        IOSRow(
                            label = s.profile.backupNow,
                            icon = Icons.Rounded.Cloud,
                            iconTint = colors.accentBlue,
                            onClick = vm::backup
                        )
                        IOSRowDivider()
                        IOSRow(
                            label = s.profile.restoreCloud,
                            icon = Icons.Rounded.CloudDownload,
                            iconTint = colors.accentIndigo,
                            onClick = vm::prepareRestore
                        )
                    }
                }
            }
        }

        // ── Settings ──
        item { IOSSectionHeader(text = s.profile.settings, icon = Icons.Rounded.Settings) }
        item {
            IOSGroupedList(footer = s.profile.blurFooter) {
                IOSGroupedSurface {
                    IOSRow(
                        label = s.profile.appearance,
                        value = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> s.profile.themeSystem
                            ThemeMode.LIGHT -> s.profile.themeLight
                            else -> s.profile.themeDark
                        },
                        icon = Icons.Rounded.Palette,
                        iconTint = colors.accentIndigo,
                        onClick = { dialog = ProfileDialog.THEME }
                    )
                    IOSRowDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            IOSRow(
                                label = s.profile.reduceBlur,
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
                        label = s.profile.dailyGoal,
                        value = s.common.min.format(settings.dailyGoalMinutes),
                        icon = Icons.Rounded.Flag,
                        iconTint = colors.accentPrimary,
                        onClick = { dialog = ProfileDialog.GOAL }
                    )
                }
            }
        }

        item {
            IOSGroupedList(footer = s.profile.reminderFooter) {
                IOSGroupedSurface {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            IOSRow(
                                label = s.profile.dailyReminder,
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
                            label = s.profile.reminderTime,
                            // Same formatter the picker wheel uses — the row
                            // and the wheel can never disagree about what
                            // 19:00 looks like in a 12-hour locale.
                            value = formatTime(appContext, settings.reminderHour, settings.reminderMinute),
                            icon = Icons.Rounded.Schedule,
                            iconTint = colors.accentAmber,
                            onClick = { dialog = ProfileDialog.REMINDER_TIME }
                        )
                    }
                }
            }
        }

        // ── About ──
        item { IOSSectionHeader(text = s.profile.about, icon = Icons.Rounded.Info) }
        item {
            IOSGroupedList(footer = s.profile.aboutFooter) {
                IOSGroupedSurface {
                    IOSRow(
                        label = s.profile.version,
                        value = appVersion(),
                        icon = Icons.Rounded.Info,
                        iconTint = colors.accentBlue,
                        showChevron = false
                    )
                    IOSRowDivider()
                    IOSRow(
                        label = s.profile.contentSource,
                        value = s.profile.contentBundledOta,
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
            title = s.profile.appearance,
            message = s.profile.appearanceMessage
        ) {
            listOf(
                ThemeMode.SYSTEM to s.profile.themeSystem,
                ThemeMode.LIGHT to s.profile.themeLight,
                ThemeMode.DARK to s.profile.themeDark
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
            AlertAction(label = s.common.cancel, onClick = { dialog = null })
        }

        ProfileDialog.GOAL -> IOSAlertDialog(
            onDismiss = { dialog = null },
            title = s.profile.dailyGoal,
            message = s.profile.goalMessage
        ) {
            listOf(10, 15, 20, 30, 60).forEach { minutes ->
                AlertAction(
                    label = if (settings.dailyGoalMinutes == minutes) {
                        s.common.min.format(minutes) + " ✓"
                    } else {
                        s.common.min.format(minutes)
                    },
                    emphasised = settings.dailyGoalMinutes == minutes,
                    onClick = {
                        vm.setDailyGoal(minutes)
                        dialog = null
                    }
                )
            }
            AlertAction(label = s.common.cancel, onClick = { dialog = null })
        }

        ProfileDialog.REMINDER_TIME -> ReminderTimeDialog(
            initialHour = settings.reminderHour,
            initialMinute = settings.reminderMinute,
            onDismiss = { dialog = null },
            onConfirm = { h, m ->
                vm.setReminder(true, h, m)
                dialog = null
            }
        )

        ProfileDialog.RESTORE_CONFIRM -> {
            val snapshot = vm.restorePreview
            IOSAlertDialog(
                onDismiss = { vm.dismissRestore(); dialog = null },
                title = s.profile.restoreTitle,
                message = snapshot?.let {
                    s.profile.restoreMessage.format(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(it.savedAt))
                    )
                } ?: s.profile.noBackupSelected,
                actions = {
                    AlertAction(
                        label = s.profile.restore,
                        emphasised = true,
                        enabled = snapshot != null,
                        onClick = {
                            vm.confirmRestore()
                            dialog = null
                        }
                    )
                    AlertAction(label = s.common.cancel, onClick = { vm.dismissRestore(); dialog = null })
                }
            )
        }

        ProfileDialog.DELETE_CONFIRM -> {
            val del = vm.deletionState

            // Success is a beat, not a destination: show "Account deleted",
            // then hand back a Profile that is already reset to the guest
            // state behind the dialog (the wipe emptied the same flows).
            LaunchedEffect(del) {
                if (del is DeleteState.Success) {
                    delay(1600)
                    vm.dismissDeletion()
                    dialog = null
                }
            }

            // Copy splits on whether a cloud backup actually exists: for an
            // anonymous or signed-out session, deleteBody's claim about
            // destroying a cloud backup would be a promise we cannot keep
            // (most users never link Google).
            val body = when (del) {
                DeleteState.Working -> s.profile.deleting
                DeleteState.Success -> null
                DeleteState.NeedsRecentLogin -> s.profile.deleteRecentLoginBody
                is DeleteState.Failed -> when (del.reason) {
                    DeleteState.Reason.OFFLINE -> s.profile.deleteOfflineBody
                    DeleteState.Reason.UNAVAILABLE,
                    DeleteState.Reason.UNKNOWN -> s.profile.deleteFailedBody
                }
                DeleteState.Idle ->
                    if (vm.authUser?.isGoogleLinked == true) s.profile.deleteBody
                    else s.profile.deleteGuestBody
            }

            IOSAlertDialog(
                // Never dismiss mid-run: an irreversible operation has no
                // cancel once it has started, and pretending otherwise
                // would show a state the run has not reached.
                onDismiss = {
                    if (del !is DeleteState.Working) {
                        vm.dismissDeletion()
                        dialog = null
                    }
                },
                title = if (del is DeleteState.Success) s.profile.deleted
                else s.profile.deleteTitle,
                message = body,
                actions = {
                    when (del) {
                        // Running: an inert Cancel, so the dialog reads as
                        // "this cannot be interrupted" instead of hanging
                        // with nothing on it.
                        DeleteState.Working ->
                            AlertAction(label = s.common.cancel, onClick = {}, enabled = false)

                        DeleteState.Success ->
                            AlertAction(
                                label = s.common.done,
                                emphasised = true,
                                onClick = {
                                    vm.dismissDeletion()
                                    dialog = null
                                }
                            )

                        // Stale credential — offer the re-authentication
                        // that actually unblocks it, not the same tap.
                        DeleteState.NeedsRecentLogin -> {
                            AlertAction(
                                label = if (vm.googleSignInBusy) s.profile.connectingGoogle
                                else s.profile.continueWithGoogle,
                                emphasised = true,
                                enabled = !vm.googleSignInBusy,
                                onClick = { vm.retryDeletion(appContext) }
                            )
                            AlertAction(
                                label = s.common.cancel,
                                onClick = {
                                    vm.dismissDeletion()
                                    dialog = null
                                }
                            )
                        }

                        is DeleteState.Failed -> {
                            AlertAction(
                                label = s.common.tryAgain,
                                destructive = true,
                                onClick = vm::deleteAccount
                            )
                            AlertAction(
                                label = s.common.cancel,
                                onClick = {
                                    vm.dismissDeletion()
                                    dialog = null
                                }
                            )
                        }

                        // The real confirmation: red, irreversible wording,
                        // and Cancel is the bold (default) action — an
                        // accidental tap lands on the safe one.
                        DeleteState.Idle -> {
                            AlertAction(
                                label = s.profile.deleteConfirm,
                                destructive = true,
                                onClick = vm::deleteAccount
                            )
                            AlertAction(
                                label = s.common.cancel,
                                emphasised = true,
                                onClick = {
                                    vm.dismissDeletion()
                                    dialog = null
                                }
                            )
                        }
                    }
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

/** Hour and minute values — fixed lists so the wheels never need a size key. */
private val WheelHours = (0..23).toList()
private val WheelMinutes = (0..59).toList()

/**
 * Reminder time as an iOS wheel pair, replacing the four hard-coded
 * presets it inherited: 06:45 is exactly the kind of time a 7/12/19/21
 * list could never express.
 *
 * Both wheels and the settings row read the SYSTEM time format, so the
 * stored 24-hour value, the wheel labels and the row value can never
 * disagree about what 19:00 looks like in a 12-hour locale. Confirming
 * passes plain hours and minutes — [ProfileViewModel.setReminder] and
 * [com.germanflow.app.core.ReminderScheduler] are untouched.
 */
@Composable
private fun ReminderTimeDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val context = LocalContext.current
    val s = LocalStrings.current
    val spacing = IOS.spacing

    var hour by remember { mutableStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember { mutableStateOf(initialMinute.coerceIn(0, 59)) }

    IOSAlertDialog(
        onDismiss = onDismiss,
        title = s.profile.reminderTime
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.xs),
            horizontalArrangement = Arrangement.Center
        ) {
            WheelPicker(
                items = WheelHours,
                selectedIndex = hour,
                onSelected = { hour = it },
                label = { h -> hourWheelLabel(context, h) },
                modifier = Modifier.weight(1f)
            )
            WheelPicker(
                items = WheelMinutes,
                selectedIndex = minute,
                onSelected = { minute = it },
                label = { m -> String.format(Locale.getDefault(), "%02d", m) },
                modifier = Modifier.weight(1f)
            )
        }
        AlertRule()
        AlertAction(
            label = s.common.done,
            emphasised = true,
            onClick = { onConfirm(hour, minute) }
        )
    }
}

/**
 * One wall-clock time, formatted the way the phone's own clock is.
 *
 * [android.text.format.DateFormat.getTimeFormat] honours
 * [android.text.format.DateFormat.is24HourFormat], which is the only
 * authority on whether the user reads "19:00" or "7:00 PM" — guessing
 * from the locale alone gets it wrong whenever the system setting
 * differs from the locale default.
 */
private fun formatTime(context: Context, hour: Int, minute: Int): String =
    android.text.format.DateFormat.getTimeFormat(context)
        .format(calendarAt(hour, minute).time)

/**
 * Wheel label for an hour. 12-hour locales keep the meridiem on the
 * wheel: a bare "3" cannot tell 3 AM from 3 PM, and a reminder is the
 * one setting where that distinction is the entire point.
 */
private fun hourWheelLabel(context: Context, hour: Int): String =
    if (android.text.format.DateFormat.is24HourFormat(context)) {
        String.format(Locale.getDefault(), "%02d", hour)
    } else {
        android.text.format.DateFormat.format("h a", calendarAt(hour, 0)).toString()
    }

private fun calendarAt(hour: Int, minute: Int): Calendar =
    Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

/**
 * Suggested filename for the save-as sheet — dated, because the exports
 * people actually keep are the ones they can tell apart a month later.
 *
 * Locale.US, not the default: a date inside a FILENAME must never pick up
 * locale-specific separators or week numbering, whatever the phone is set
 * to. `CreateDocument` shows this verbatim and the user can edit it.
 */
private fun suggestedExportName(): String =
    "germanplus-backup-" +
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) +
        ".json"
