package com.germanflow.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.di.rememberVM
import com.germanflow.app.ui.components.AlertAction
import com.germanflow.app.ui.components.IOSAlertDialog
import com.germanflow.app.ui.components.IOSButton
import com.germanflow.app.ui.components.IOSButtonVariant
import com.germanflow.app.ui.components.IOSGroupedList
import com.germanflow.app.ui.components.IOSGroupedSurface
import com.germanflow.app.ui.components.IOSRow
import com.germanflow.app.ui.components.IOSRowDivider
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.i18n.LocalStrings
import com.germanflow.app.ui.theme.IOS
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * My Account — pushed detail route [com.germanflow.app.ui.navigation.Routes.ACCOUNT]
 * (tab bar hides, back returns), reached from Profile's single account row.
 *
 * WHY its own screen: identity, data export, account deletion and backup
 * deletion are things a learner does TO their account, not settings they
 * tune, and keeping them inline put a permanently visible filled-red Delete
 * block on a SETTINGS screen — the destructive control was the loudest
 * thing on it. Profile keeps one quiet row; everything else lives here.
 *
 * TWO SHAPES, and the difference is the point:
 *
 *  • Google-linked — identity (their own avatar + address), the only
 *    working Log out on this screen, GDPR export, "Delete my account"
 *    and "Delete my backup". These exist because the account exists: the
 *    row that deletes an account is only ever shown to someone who has
 *    one, and Play's policy asks for exactly that.
 *  • Guest (anonymous, unlinked, or no Google configured) — the sign-in
 *    promise that used to sit on Profile ("Sign in with Google to save
 *    your progress"), and export. NO account deletion, NO backup
 *    deletion: a guest has neither, and offering either would be a lie —
 *    the old code's guest "delete account" silently wiped this device,
 *    which is not what the button said it did.
 *
 * Export stays available to guests because it is a right over LOCAL data.
 * Inset note: the shell's NavHost already applies (and consumes for
 * descendants) `WindowInsets.safeDrawing`, so re-applying it inside the
 * shell is a no-op — the same belt-and-braces
 * [com.germanflow.app.ui.legal.LegalScreen] uses.
 */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ProfileViewModel(container) }
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val appContext = LocalContext.current

    val linked = vm.authUser?.isGoogleLinked == true

    var confirmingDelete by remember { mutableStateOf(false) }
    var confirmingDeleteBackup by remember { mutableStateOf(false) }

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

    // Delete-backup status: same auto-clear rhythm, so "Backup deleted"
    // is a confirmation and not a permanent claim about the cloud.
    val deleteBackup = vm.deleteBackupState
    LaunchedEffect(deleteBackup) {
        if (deleteBackup is DeleteBackupState.Done || deleteBackup is DeleteBackupState.Failed) {
            delay(4000)
            vm.clearDeleteBackupResult()
        }
    }

    // Sign-in failure auto-clear. This is the ONLY place the failure is
    // visible: [ProfileViewModel.signInWithGoogle] writes it on error and
    // nothing on this screen ever read it before, so a rejected Google link
    // was pixel-identical to an untouched one. Keyed on the flag rather than
    // on backupState, because a prior unrelated backup failure could leave
    // backupState already `Failed` — in which case no transition happens and
    // the message would otherwise never clear.
    val signInError = vm.signInError
    LaunchedEffect(signInError) {
        if (signInError) {
            delay(4000)
            vm.clearBackupResult()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pearlAtmosphere()
    ) {
        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            DetailTopBar(title = s.profile.accountScreenTitle, onBack = onBack)

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = spacing.xs, bottom = spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                item(key = "subtitle") {
                    Text(
                        text = s.profile.accountScreenSubtitle,
                        style = IOS.typography.footnote,
                        color = colors.textTertiary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.gutter, vertical = spacing.xxs)
                    )
                }

                // ── Identity ──
                // WHY this block exists at all: an anonymous uid is
                // device-local and unrecoverable, so without a place that
                // states which identity a backup belongs to, "backed up"
                // quietly meant "saved on this phone".
                item(key = "identity") {
                    val user = vm.authUser
                    when {
                        // Signed in WITH Google: who this account is, and the
                        // way out. Sign-out needs no web client id (it is a
                        // local auth call), so it lives inside this branch
                        // and not behind the googleAvailable gate.
                        linked -> IOSGroupedList {
                            IOSGroupedSurface {
                                // Email is the proof the link landed — and the
                                // only address another device could ever
                                // restore from; the avatar is the one Google
                                // profile picture we show without asking.
                                IdentityRow(
                                    label = user?.email?.takeIf { it.isNotBlank() }
                                        ?.let { s.profile.signedInAs.format(it) }
                                        ?: s.profile.signedIn,
                                    photoUrl = user?.photoUrl?.takeIf { it.isNotBlank() }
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

                        // Not configured on this build (no generated web
                        // client id): a sign-in row would be a promise the
                        // app cannot keep, so the screen states the identity
                        // and stops.
                        !vm.googleAvailable -> IOSGroupedList {
                            IOSGroupedSurface {
                                IOSRow(
                                    label = s.profile.guest,
                                    icon = Icons.Rounded.Person,
                                    iconTint = colors.textSecondary,
                                    showChevron = false
                                )
                            }
                        }

                        // The Google chooser is up right now.
                        vm.googleSignInBusy -> IOSGroupedList(footer = s.profile.signInToSaveBody) {
                            IOSGroupedSurface {
                                IOSRow(
                                    label = s.profile.connectingGoogle,
                                    icon = Icons.Rounded.AccountCircle,
                                    iconTint = colors.accentBlue,
                                    showChevron = false
                                )
                            }
                        }

                        // Guest: the sign-in promise that moved here from
                        // Profile, footer and all. signInWithGoogle LINKS
                        // rather than replaces, so progress tied to the
                        // anonymous uid survives the upgrade — and no
                        // delete-account or delete-backup row appears below,
                        // because a guest has neither.
                        else -> IOSGroupedList(
                            // The error replaces the explainer rather than
                            // stacking on it: a learner who just failed does
                            // not need a pitch about cloud sync, they need to
                            // know the tap did not work.
                            footer = if (signInError) {
                                s.profile.signInFailed
                            } else {
                                s.profile.signInToSaveBody
                            }
                        ) {
                            IOSGroupedSurface {
                                IOSRow(
                                    label = s.profile.signInToSave,
                                    icon = Icons.Rounded.AccountCircle,
                                    iconTint = colors.accentBlue,
                                    onClick = { vm.signInWithGoogle(appContext) }
                                )
                            }
                        }
                    }
                }

                // ── Data export (GDPR right to portability) ──
                // Deliberately BEFORE the destructive controls: the order is
                // "take a copy first, destroy second". And it exists for
                // guests too — a guest's progress is their data — so it sits
                // OUTSIDE the linked-only blocks below.
                item(key = "export") {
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

                // ── Account deletion — GOOGLE-LINKED ONLY ──
                // Play requires an in-app deletion path for users who HAVE an
                // account, and that is exactly who this block is shown to. A
                // guest is not offered it: there is no account to delete, and
                // the device-wipe this button used to perform for guests is
                // gone with it ([AccountDeletion] now refuses non-Google
                // sessions outright — see DeleteState.Reason.NOT_LINKED for
                // the stale-screen backstop).
                if (linked) {
                    item(key = "delete") {
                        IOSGroupedList(footer = s.profile.deleteAccountFooter) {
                            IOSGroupedSurface {
                                // A filled destructive block rather than a red label row:
                                // this is the one control that must not be mis-tapped
                                // into, and iOS fills destructive buttons in contexts
                                // where the tap is the start of a chain. It reads as a
                                // warning HERE because this page is the deliberate one
                                // tap away from Settings.
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.md)
                                ) {
                                    IOSButton(
                                        text = s.profile.deleteAccount,
                                        variant = IOSButtonVariant.DESTRUCTIVE,
                                        onClick = { confirmingDelete = true },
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

                    // ── Delete my backup — the cloud copy, not the account ──
                    // Separate from deletion above on purpose: wanting the
                    // backup out of the cloud is not wanting to lose the
                    // account it belongs to. Only for a Google-linked session
                    // (a guest has no backup and no uid to key one to), and the
                    // footer states the honest consequence — auto-backup WILL
                    // recreate the document after the next lesson, and a button
                    // whose effect silently reverses is worse when nobody warned
                    // the learner.
                    item(key = "deleteBackup") {
                        val statusText = when (vm.deleteBackupState) {
                            DeleteBackupState.Working -> s.profile.deletingBackup
                            DeleteBackupState.Done -> s.profile.backupDeleted
                            DeleteBackupState.Failed -> s.profile.backupFailed
                            DeleteBackupState.Idle -> s.profile.deleteBackupFooter
                        }
                        IOSGroupedList(footer = statusText) {
                            IOSGroupedSurface {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.md)
                                ) {
                                    IOSButton(
                                        text = s.profile.deleteBackup,
                                        variant = IOSButtonVariant.DESTRUCTIVE,
                                        onClick = { confirmingDeleteBackup = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.CloudOff,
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
                }
            }
        }
    }

    // ── Delete confirmation ──
    if (confirmingDelete) {
        val del = vm.deletionState

        // Success is a beat, not a destination: show "Account deleted", then
        // hand back a page that is already reset to the guest state behind
        // the dialog. Only the IDENTITY resets — local progress is untouched
        // by deletion, so the learner lands back in guest mode still holding
        // everything they did on this device.
        LaunchedEffect(del) {
            if (del is DeleteState.Success) {
                delay(1600)
                vm.dismissDeletion()
                confirmingDelete = false
            }
        }

        val body = when (del) {
            DeleteState.Working -> s.profile.deleting
            DeleteState.Success -> null
            DeleteState.NeedsRecentLogin -> s.profile.deleteRecentLoginBody
            is DeleteState.Failed -> when (del.reason) {
                DeleteState.Reason.OFFLINE -> s.profile.deleteOfflineBody
                // Backstop only — the row is hidden from guests, so this is
                // reachable solely from a screen composed before a sign-out.
                DeleteState.Reason.NOT_LINKED ->
                    s.profile.deleteNotLinked
                DeleteState.Reason.UNAVAILABLE,
                DeleteState.Reason.UNKNOWN -> s.profile.deleteFailedBody
            }
            // Idle. The row only exists for a Google-linked account, and
            // deleteAccountFooter states exactly what IS removed — the
            // account and the backup — and nothing more. It used to claim
            // local progress was cleared too; that stopped being true when
            // deletion stopped wiping Room, and the copy now matches.
            DeleteState.Idle -> s.profile.deleteAccountFooter
        }

        IOSAlertDialog(
            // Never dismiss mid-run: an irreversible operation has no cancel
            // once it has started, and pretending otherwise would show a
            // state the run has not reached.
            onDismiss = {
                if (del !is DeleteState.Working) {
                    vm.dismissDeletion()
                    confirmingDelete = false
                }
            },
            title = if (del is DeleteState.Success) s.profile.deleted
            else s.profile.deleteTitle,
            message = body,
            actions = {
                when (del) {
                    // Running: an inert Cancel, so the dialog reads as
                    // "this cannot be interrupted" instead of hanging with
                    // nothing on it.
                    DeleteState.Working ->
                        AlertAction(label = s.common.cancel, onClick = {}, enabled = false)

                    DeleteState.Success ->
                        AlertAction(
                            label = s.common.done,
                            emphasised = true,
                            onClick = {
                                vm.dismissDeletion()
                                confirmingDelete = false
                            }
                        )

                    // Stale credential — offer the re-authentication that
                    // actually unblocks it, not the same tap.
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
                                confirmingDelete = false
                            }
                        )
                    }

                    is DeleteState.Failed ->
                        if (del.reason == DeleteState.Reason.NOT_LINKED) {
                            // Nothing ran and nothing can: "Try again" would
                            // refuse again, so this is an acknowledgement, not
                            // a retry.
                            AlertAction(
                                label = s.common.done,
                                emphasised = true,
                                onClick = {
                                    vm.dismissDeletion()
                                    confirmingDelete = false
                                }
                            )
                        } else {
                            AlertAction(
                                label = s.common.tryAgain,
                                destructive = true,
                                onClick = vm::deleteAccount
                            )
                            AlertAction(
                                label = s.common.cancel,
                                onClick = {
                                    vm.dismissDeletion()
                                    confirmingDelete = false
                                }
                            )
                        }

                    // The real confirmation: red, irreversible wording, and
                    // Cancel is the bold (default) action — an accidental tap
                    // lands on the safe one.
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
                                confirmingDelete = false
                            }
                        )
                    }
                }
            }
        )
    }

    // ── Delete-backup confirmation ──
    // A real confirmation, because the effect outlives the tap: the copy in
    // the cloud is gone the moment this runs, and the only thing that
    // brings it back is finishing another lesson.
    if (confirmingDeleteBackup) {
        val st = vm.deleteBackupState
        IOSAlertDialog(
            onDismiss = {
                if (st !is DeleteBackupState.Working) {
                    vm.clearDeleteBackupResult()
                    confirmingDeleteBackup = false
                }
            },
            title = s.profile.deleteBackupTitle,
            message = s.profile.deleteBackupBody,
            actions = {
                when (st) {
                    // Inert Cancel while it runs — same reason as deletion.
                    DeleteBackupState.Working ->
                        AlertAction(label = s.common.cancel, onClick = {}, enabled = false)

                    DeleteBackupState.Done ->
                        AlertAction(
                            label = s.common.done,
                            emphasised = true,
                            onClick = {
                                vm.clearDeleteBackupResult()
                                confirmingDeleteBackup = false
                            }
                        )

                    DeleteBackupState.Failed -> {
                        AlertAction(
                            label = s.common.tryAgain,
                            destructive = true,
                            onClick = vm::deleteBackup
                        )
                        AlertAction(
                            label = s.common.cancel,
                            onClick = {
                                vm.clearDeleteBackupResult()
                                confirmingDeleteBackup = false
                            }
                        )
                    }

                    // Cancel is the bold (default) action — an accidental tap
                    // lands on the safe one.
                    DeleteBackupState.Idle -> {
                        AlertAction(
                            label = s.profile.deleteBackupConfirm,
                            destructive = true,
                            onClick = vm::deleteBackup
                        )
                        AlertAction(
                            label = s.common.cancel,
                            emphasised = true,
                            onClick = { confirmingDeleteBackup = false }
                        )
                    }
                }
            }
        )
    }

    // The automatic restore offer (Task 5) — raised by the ViewModel after a
    // Google link finds an existing backup. Lives here because the link
    // usually lands on THIS screen; Profile renders the same dialog for the
    // "opened the app already signed in" case.
    RestoreOfferDialog(vm)
}

/**
 * The identity row of the signed-in state: the learner's own Google avatar
 * when there is one, the [Icons.Rounded.AccountCircle] glyph when there is
 * not.
 *
 * Hand-rolled rather than [IOSRow] because that row takes an `ImageVector`
 * only and this one slot is a bitmap — the person's own face beats a glyph
 * on the page whose entire job is saying which identity everything belongs
 * to. The anatomy (30dp leading slot, spacer, label) mirrors IOSRow so the
 * row still reads as one family. Photo first, glyph as the fallback behind
 * it: Coil paints nothing when the network is absent, and the row must
 * never become a hole.
 */
@Composable
private fun IdentityRow(label: String, photoUrl: String?) {
    val colors = IOS.colors
    val spacing = IOS.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(colors.accentBlue.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            if (photoUrl == null) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = colors.accentBlue,
                    modifier = Modifier.size(17.dp)
                )
            } else {
                // Decorative, not announced: the identity label sits right
                // next to it and TalkBack reads that instead of "photo".
                AsyncImage(
                    model = photoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(30.dp).clip(CircleShape)
                )
            }
        }
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = label,
            style = IOS.typography.body,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Suggested filename for the save-as sheet — dated, because the exports
 * people actually keep are the ones they can tell apart a month later.
 *
 * Locale.US, not the default: a date inside a FILENAME must never pick up
 * locale-specific separators or week numbering, whatever the phone is set
 * to. `CreateDocument` shows this verbatim and the user can edit it.
 *
 * Moved here with the export row: a private top-level helper belongs to the
 * file that launches the picker, and Profile no longer does.
 */
private fun suggestedExportName(): String =
    "germanplus-backup-" +
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) +
        ".json"
