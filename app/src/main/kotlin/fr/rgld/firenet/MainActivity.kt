package fr.rgld.firenet

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.rgld.firenet.ui.AlertsScreen
import fr.rgld.firenet.ui.FirenetTheme
import fr.rgld.firenet.ui.JournalScreen
import fr.rgld.firenet.ui.LockScreen
import fr.rgld.firenet.ui.LoginScreen
import fr.rgld.firenet.ui.ProfileScreen
import fr.rgld.firenet.ui.SettingsButton
import fr.rgld.firenet.ui.SettingsScreen
import fr.rgld.firenet.ui.StoveListScreen
import fr.rgld.firenet.ui.StoveScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as FirenetApp
        setContent {
            FirenetTheme {
                val locked by app.lock.locked.collectAsStateWithLifecycle()
                val hidden = rememberSaveableStateHolder() // to come back to the same page
                when (val locking = locked) {
                    null -> hidden.SaveableStateProvider("app") { Root(app) }
                    else -> LockScreen(app.lock, locking)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch { app.lock.enabled.collect { setRecentsScreenshotEnabled(!it) } }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as FirenetApp
        app.lock.onStart()
        app.alerts.resume()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as FirenetApp).lock.onStop()
    }
}

@Composable
private fun Root(app: FirenetApp) {
    val account = app.account
    val session by account.session.collectAsStateWithLifecycle()
    var stoveId by rememberSaveable { mutableStateOf<String?>(null) }
    var showJournal by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showProfile by rememberSaveable { mutableStateOf(false) }
    var showAlerts by rememberSaveable { mutableStateOf(false) }
    var stoveName by rememberSaveable { mutableStateOf("") }

    val current = session
    if (current == null) {
        stoveId = null
        showAlerts = false
        showSettings = false
        showProfile = false
        if (showJournal) JournalScreen(app, onBack = { showJournal = false })
        else LoginScreen(viewModel { LoginViewModel(account) }, onJournal = { showJournal = true })
        return
    }
    // Keyed by login, so that another account never sees the previous one's stoves.
    val listViewModel = viewModel(key = "stoves-$current") { StoveListViewModel(account) }
    val list by listViewModel.state.collectAsStateWithLifecycle()
    val only = list.stoves.singleOrNull()
    val opened = stoveId
    when {
        showJournal -> JournalScreen(app, onBack = { showJournal = false })
        showAlerts -> AlertsScreen(app.alerts, onBack = { showAlerts = false }, onJournal = { showJournal = true })
        showProfile -> ProfileScreen(viewModel(key = "profile-$current") { ProfileViewModel(account) }, onBack = { showProfile = false })
        showSettings -> SettingsScreen(
            app.lock,
            onBack = { showSettings = false },
            onProfile = { showProfile = true },
            onAlerts = { showAlerts = true },
            onJournal = { showJournal = true },
            onLogout = listViewModel::logout,
        )
        only != null -> StoveScreen(
            viewModel(key = "stove-$current-${only.id}") { StoveViewModel(account, only.id) },
            name = only.name,
            onBack = null,
            actions = { SettingsButton { showSettings = true } },
        )
        opened != null -> StoveScreen(
            viewModel(key = "stove-$current-$opened") { StoveViewModel(account, opened) },
            name = list.stoves.find { it.id == opened }?.name ?: stoveName,
            onBack = { stoveId = null },
        )
        else -> StoveListScreen(
            listViewModel,
            onSettings = { showSettings = true },
            onOpen = { stoveName = it.name; stoveId = it.id },
        )
    }
}
