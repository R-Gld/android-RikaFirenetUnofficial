package fr.rgld.firenet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.rgld.firenet.ui.FirenetTheme
import fr.rgld.firenet.ui.LoginScreen
import fr.rgld.firenet.ui.StoveListScreen
import fr.rgld.firenet.ui.StoveScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val account = (application as FirenetApp).account
        setContent { FirenetTheme { Root(account) } }
    }
}

@Composable
private fun Root(account: Account) {
    val session by account.session.collectAsStateWithLifecycle()
    var stoveId by rememberSaveable { mutableStateOf<String?>(null) }
    var stoveName by rememberSaveable { mutableStateOf("") }

    val current = session
    val opened = stoveId
    when {
        current == null -> {
            stoveId = null
            LoginScreen(viewModel { LoginViewModel(account) })
        }
        opened == null -> StoveListScreen(
            // Keyed by login, so that another account never sees the previous one's stoves.
            viewModel(key = "stoves-$current") { StoveListViewModel(account) },
            onOpen = { stoveName = it.name; stoveId = it.id },
        )
        else -> {
            BackHandler { stoveId = null }
            StoveScreen(
                viewModel(key = "stove-$current-$opened") { StoveViewModel(account, opened) },
                name = stoveName,
                onBack = { stoveId = null },
            )
        }
    }
}
