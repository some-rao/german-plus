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
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.germanflow.app.data.progress.Badges
import com.germanflow.app.data.settings.ThemeMode
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.AlertAction
import com.germanflow.app.ui.components.AlertRule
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
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class ProfileDialog { THEME, GOAL, REMINDER_TIME, RESTORE_CONFIRM }

/**
 * Profile tab — stats, achievements, concept book, exams, a single row into
 * My Account, cloud backup, and every user-facing setting.
 *
 * WHY strings: every label here is app chrome, so it comes from
 * [LocalStrings] (English). German only appears inside saved-concept
 * examples, which are learning content and stay untouched.
 *
 * @param onOpenConcepts opens the pushed saved-concepts route. A default
 * no-op so this tab composes inside the shell before that route is wired;
 * the shell (which owns the NavController) supplies the real navigate().
 * @param onOpenAccount opens [com.germanflow.app.ui.navigation.Routes.ACCOUNT],
 * for the same reason as [onOpenConcepts]: identity, export and deletion all
 * live there now, so a no-op default would leave the one row that reaches
 * them doing nothing.
 */
@Composable
fun ProfileScreen(
    onOpenConcepts: () -> Unit = {},
    onOpenAccount: () -> Unit = {}
) {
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

    // GDPR export moved to My Account (AccountScreen) with the deletion
    // block it sits in front of — this tab no longer launches the picker.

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
                // Fixed 64dp footprint in BOTH states, so swapping the glyph
                // for a photo cannot reflow the row. The tinted fill is also
                // the FALLBACK for the image: Coil paints nothing when a load
                // fails or the network is absent, and without a solid colour
                // behind it that would read as a white hole punched in the
                // header. Guests never get here with a photo at all (no
                // Google link → no photoUrl), so they keep the glyph.
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.accentBlue.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    val photoUrl = vm.authUser
                        ?.takeIf { it.isGoogleLinked }
                        ?.photoUrl
                        ?.takeIf { it.isNotBlank() }
                    if (photoUrl == null) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = s.profile.a11yProfile,
                            tint = colors.accentBlue,
                            modifier = Modifier.size(34.dp)
                        )
                    } else {
                        // The personalisation the user asked for: their own
                        // Google face instead of a state label. Circular,
                        // centre-cropped, and always carrying a content
                        // description so TalkBack still announces "Profile".
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = s.profile.a11yProfile,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(colors.accentBlue.copy(alpha = 0.15f))
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        // The account's own name when there is one, otherwise
                        // the neutral state label — never "Guest learner",
                        // which read as a brand on a stranger rather than a
                        // state, and never a blank line: a linked account
                        // with no name still has to say something.
                        text = vm.authUser
                            ?.takeIf { it.isGoogleLinked }
                            ?.displayName
                            ?.takeIf { it.isNotBlank() }
                            ?: s.profile.guest,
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

        // ── My Account ──
        // ONE row, and ONE row only, for everything account-shaped: the
        // account screen itself, data export, account deletion, backup
        // deletion, and the guest "Sign in with Google to save your
        // progress" prompt that used to render below on this tab. Keeping
        // any of them inline either put a permanently visible filled-red
        // Delete block on a settings screen or gave this tab a second
        // sign-in nag — both are why this row is the whole section.
        //
        // WHY it still leads this tab: an anonymous uid is device-local and
        // unrecoverable, so until the learner can see which identity a
        // backup belongs to, "backed up" quietly means "saved on this phone".
        item { IOSSectionHeader(text = s.profile.account, icon = Icons.Rounded.Person) }
        item {
            val user = vm.authUser
            val linked = user?.isGoogleLinked == true
            IOSGroupedList {
                IOSGroupedSurface {
                    IOSRow(
                        label = s.profile.accountScreenTitle,
                        // Email is the proof the link landed — and the only
                        // address another device could ever restore from.
                        // A guest is named by their state, never by an
                        // absence of one ("Learner", not "Guest learner").
                        value = if (linked) {
                            user?.email?.takeIf { it.isNotBlank() } ?: s.profile.signedIn
                        } else {
                            s.profile.guest
                        },
                        icon = Icons.Rounded.Person,
                        iconTint = colors.accentBlue,
                        onClick = onOpenAccount
                    )
                }
            }
        }

        // ── Cloud backup ──
        // Gated on a GOOGLE link, not merely on having a session: an
        // anonymous uid is device-local and unrecoverable, so a "backup"
        // written under one could never be restored on another phone —
        // presenting that as cloud backup was exactly the trap the old
        // "Sign in for backup" row fell into. The sign-in prompt that used
        // to render here for guests now lives on My Account (Routes.ACCOUNT)
        // — ONE entry point into everything account-shaped — which also
        // keeps a guest away from the restore dialog entirely: that dialog
        // is only opened by [ProfileViewModel.prepareRestore], whose row
        // lives in the gated group below, and by the automatic offer, which
        // only ever fires for a Google-linked uid.
        if (vm.authUser?.isGoogleLinked == true) {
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
                        // Unchanged for a linked account — only the gate in
                        // front of this group is new. The anonymous
                        // "keep it safe" placeholder is gone with it: a
                        // guest never reaches this branch, and the sign-in
                        // prompt on My Account says more than it did.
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

        null -> Unit
    }

    // Auto-open restore confirmation once the snapshot arrives.
    LaunchedEffect(vm.restorePreview != null) {
        if (vm.restorePreview != null) dialog = ProfileDialog.RESTORE_CONFIRM
    }

    // The AUTOMATIC restore offer, which the ViewModel raises when this tab
    // opens already signed in and a backup exists for the uid. Profile is
    // the "app start" surface for it; My Account renders the same dialog
    // for the moment a Google link lands.
    RestoreOfferDialog(vm)
}

/**
 * The automatic restore offer (see [ProfileViewModel] / [RestoreOffer]) —
 * rendered by whichever screen is on top when the offer fires.
 *
 * WHY a dialog at all: this restore was never asked for, so a status line
 * in a footer the learner is not looking at would either be missed (and the
 * backup silently overwrote their work) or noticed too late. In the
 * "local progress is non-empty" case this dialog is also the ONLY place the
 * choice between the cloud copy and this device can exist — hence
 * [com.germanflow.app.ui.i18n.ProfileStrings.restore] alongside
 * [com.germanflow.app.ui.i18n.ProfileStrings.restoreKeepLocal] instead of
 * the manual restore's Restore/Cancel pair.
 *
 * Every phase picks its own copy, and none of it is free text except the
 * FAILED message: there is no i18n key for "the restore did not finish"
 * (reported; i18n files are out of scope for this change), and reusing
 * "Couldn't delete the backup" for a restore would be a straight lie.
 */
@Composable
fun RestoreOfferDialog(vm: ProfileViewModel) {
    val offer = vm.restoreOffer ?: return
    val s = LocalStrings.current
    val running = offer.phase == RestoreOffer.Phase.WORKING
    val restored = offer.phase == RestoreOffer.Phase.DONE

    // Success is a beat, not a destination — the same rhythm as account
    // deletion: "Backup restored", then the page that already has it.
    LaunchedEffect(restored) {
        if (restored) {
            delay(1600)
            vm.dismissRestoreOffer()
        }
    }

    IOSAlertDialog(
        // Never dismiss mid-run: the restore is one transaction that either
        // lands or does not, and a half-abandoned dialog would show a state
        // the run has not reached.
        onDismiss = { if (!running) vm.dismissRestoreOffer() },
        title = if (restored) s.profile.backupRestored else s.profile.restoreTitle,
        message = when {
            restored -> null
            running -> s.profile.backupRestoring
            offer.phase == RestoreOffer.Phase.FAILED ->
                s.profile.restoreFailed
            else -> s.profile.restoreMessage.format(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(offer.snapshot.savedAt))
            )
        },
        actions = {
            when (offer.phase) {
                // Inert Cancel: it cannot be interrupted, and saying so with
                // a disabled action beats a dialog that looks hung.
                RestoreOffer.Phase.WORKING ->
                    AlertAction(label = s.common.cancel, onClick = {}, enabled = false)

                RestoreOffer.Phase.DONE ->
                    AlertAction(
                        label = s.common.done,
                        emphasised = true,
                        onClick = vm::dismissRestoreOffer
                    )

                RestoreOffer.Phase.FAILED -> {
                    AlertAction(
                        label = s.common.tryAgain,
                        destructive = true,
                        onClick = vm::confirmRestoreOffer
                    )
                    AlertAction(label = s.common.cancel, onClick = vm::dismissRestoreOffer)
                }

                // The dangerous case: restoring replaces work done on THIS
                // device, so keeping it is the bold (default) action — an
                // accidental tap lands on the safe one.
                RestoreOffer.Phase.ASK -> {
                    AlertAction(
                        label = s.profile.restore,
                        onClick = vm::confirmRestoreOffer
                    )
                    AlertAction(
                        label = s.profile.restoreKeepLocal,
                        emphasised = true,
                        onClick = vm::dismissRestoreOffer
                    )
                }
            }
        }
    )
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
