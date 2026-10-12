package com.germanflow.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
 * WHY its own screen: identity, data export and account deletion used to sit
 * inline on Profile, where the permanently visible filled-red Delete block
 * made a SETTINGS screen read like a warning — the destructive control was
 * the loudest thing on it. All three are things a learner does TO their
 * account rather than settings they tune, so they live behind one tap here
 * and Profile keeps a single quiet row that states who is signed in.
 *
 * The three groups moved verbatim from Profile, KDoc and conditional copy
 * intact: the linked-vs-guest split on deletion is deliberate (Play's policy
 * requires the path for EVERY account shape, and a guest has no cloud backup
 * to lie about), and export must exist for guests too because a guest's
 * progress is their data.
 *
 * Insets: the shell's NavHost already applies (and consumes for descendants)
 * `WindowInsets.safeDrawing`, so re-applying it inside the shell is a no-op
 * — the same belt-and-braces [com.germanflow.app.ui.legal.LegalScreen] uses.
 */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = rememberVM { ProfileViewModel(container) }
    val s = LocalStrings.current
    val colors = IOS.colors
    val spacing = IOS.spacing
    val appContext = LocalContext.current

    var confirmingDelete by remember { mutableStateOf(false) }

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
                        // state is the whole point of this block: backup still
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
                // Deliberately BEFORE deletion: export and delete are the two
                // data rights a user comes here for, and the order is "take a
                // copy first, destroy second". It also has to exist for guests
                // — a guest's progress is their data too.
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

                // ── Account deletion ──
                // Its own group, below sign-out and OUTSIDE every branch of the
                // identity block above: Play requires the deletion path to exist
                // for every account shape (guest, Google-linked, and a build with
                // no Google at all), and its footer must claim a cloud backup only
                // when one actually exists.
                item(key = "delete") {
                    IOSGroupedList(
                        footer = if (vm.authUser?.isGoogleLinked == true) {
                            s.profile.deleteAccountFooter
                        } else {
                            s.profile.deleteGuestFooter
                        }
                    ) {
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
            }
        }
    }

    // ── Delete confirmation ──
    if (confirmingDelete) {
        val del = vm.deletionState

        // Success is a beat, not a destination: show "Account deleted", then
        // hand back a page that is already reset to the guest state behind
        // the dialog (the wipe emptied the same flows).
        LaunchedEffect(del) {
            if (del is DeleteState.Success) {
                delay(1600)
                vm.dismissDeletion()
                confirmingDelete = false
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
