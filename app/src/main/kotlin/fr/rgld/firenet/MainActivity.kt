package fr.rgld.firenet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.rgld.firenet.ui.AlertsScreen
import fr.rgld.firenet.ui.FirenetTheme
import fr.rgld.firenet.ui.HomeActions
import fr.rgld.firenet.ui.JournalScreen
import fr.rgld.firenet.ui.LoginScreen
import fr.rgld.firenet.ui.StoveListScreen
import fr.rgld.firenet.ui.StoveScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as FirenetApp
        setContent { FirenetTheme { Root(app) } }
    }

    override fun onStart() {
        super.onStart()
        (application as FirenetApp).alerts.resume()
    }
}

@Composable
private fun Root(app: FirenetApp) {
    val account = app.account
    val session by account.session.collectAsStateWithLifecycle()
    var stoveId by rememberSaveable { mutableStateOf<String?>(null) }
    var showJournal by rememberSaveable { mutableStateOf(false) }
    var showAlerts by rememberSaveable { mutableStateOf(false) }
    var stoveName by rememberSaveable { mutableStateOf("") }

    val current = session
    if (current == null) {
        stoveId = null
        showAlerts = false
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
        only != null -> StoveScreen(
            viewModel(key = "stove-$current-${only.id}") { StoveViewModel(account, only.id) },
            name = only.name,
            onBack = null,
            actions = { HomeActions(onAlerts = { showAlerts = true }, onLogout = listViewModel::logout) },
        )
        opened != null -> StoveScreen(
            viewModel(key = "stove-$current-$opened") { StoveViewModel(account, opened) },
            name = stoveName,
            onBack = { stoveId = null },
        )
        else -> StoveListScreen(
            listViewModel,
            onAlerts = { showAlerts = true },
            onOpen = { stoveName = it.name; stoveId = it.id },
        )
    }
}
