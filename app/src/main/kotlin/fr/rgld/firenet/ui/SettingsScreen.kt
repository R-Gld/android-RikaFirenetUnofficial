package fr.rgld.firenet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.rgld.firenet.AppLock
import fr.rgld.firenet.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    lock: AppLock,
    onBack: () -> Unit,
    onProfile: () -> Unit,
    onAlerts: () -> Unit,
    onJournal: () -> Unit,
    onLogout: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var confirmLogout by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            Arrangement.spacedBy(20.dp),
        ) {
            LinkRow(R.drawable.ic_person, stringResource(R.string.profile), onClick = onProfile)
            LinkRow(R.drawable.ic_bell, stringResource(R.string.notifications), onClick = onAlerts)
            Section { LockSwitch(lock) }
            LinkRow(R.drawable.ic_info, stringResource(R.string.diagnostic_journal), onClick = onJournal)
            LinkRow(R.drawable.ic_logout, stringResource(R.string.logout)) { confirmLogout = true }
        }
    }
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.logout)) },
            text = { Text(stringResource(R.string.logout_confirmation)) },
            confirmButton = {
                TextButton({ confirmLogout = false; onLogout() }) { Text(stringResource(R.string.logout)) }
            },
            dismissButton = { TextButton({ confirmLogout = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Changing it either way needs the owner: this also proves that they will be able to unlock the app. */
@Composable
private fun LockSwitch(lock: AppLock) {
    val enabled by lock.enabled.collectAsStateWithLifecycle()
    var available by remember { mutableStateOf(lock.available) }
    LifecycleResumeEffect(lock) {
        available = lock.available // may have changed in the Android settings
        onPauseOrDispose {}
    }
    val identify = rememberIdentification(lock) { if (it == AppLock.Outcome.RECOGNISED) lock.enable(!lock.enabled.value) }
    SwitchRow(
        stringResource(R.string.lock_app), enabled, available,
        detail = stringResource(if (available) R.string.lock_info else R.string.lock_unavailable),
    ) { identify() }
}
