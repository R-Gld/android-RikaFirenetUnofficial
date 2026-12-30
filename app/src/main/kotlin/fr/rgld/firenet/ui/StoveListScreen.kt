package fr.rgld.firenet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.rgld.firenet.R
import fr.rgld.firenet.StoveListViewModel
import fr.rgld.firenet.core.model.Stove

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoveListScreen(viewModel: StoveListViewModel, onOpen: (Stove) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmLogout by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.my_stoves)) },
                actions = { TextButton({ confirmLogout = true }) { Text(stringResource(R.string.logout)) } },
            )
        },
    ) { padding ->
        PullToRefreshBox(state.loading, viewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.error?.let { error ->
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                            TextButton(viewModel::refresh) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
                items(state.stoves, key = { it.id }) { stove ->
                    Card({ onOpen(stove) }, Modifier.fillMaxWidth()) {
                        Text(stove.name, Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                    }
                }
                if (!state.loading && state.error == null && state.stoves.isEmpty()) {
                    item {
                        Text(stringResource(R.string.no_stove_found), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.no_stove_associated))
                    }
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.logout)) },
            text = { Text(stringResource(R.string.logout_confirmation)) },
            confirmButton = {
                TextButton({ confirmLogout = false; viewModel.logout() }) { Text(stringResource(R.string.logout)) }
            },
            dismissButton = { TextButton({ confirmLogout = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
