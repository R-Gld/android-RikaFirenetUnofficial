package fr.rgld.firenet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.rgld.firenet.R
import fr.rgld.firenet.StoveListViewModel
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoveListScreen(viewModel: StoveListViewModel, onAlerts: () -> Unit, onOpen: (Stove) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.poll() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.my_stoves)) },
                actions = { HomeActions(onAlerts, viewModel::logout) },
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
                            Alert(stringResource(error))
                            TextButton(viewModel::refresh) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
                items(state.stoves, key = { it.id }) { stove ->
                    StoveCard(stove, state.readings[stove.id]) { onOpen(stove) }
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
}

@Composable
private fun StoveCard(stove: Stove, data: StoveData?, onClick: () -> Unit) = Card(
    onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
) {
    Row(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val burning = data != null && data.isOnline && data.sensors.isBurning
        Icon(
            painterResource(if (data?.sensors?.usesLogs == true) R.drawable.ic_logs else R.drawable.ic_flame), null, Modifier.size(32.dp),
            tint = if (burning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(stove.name, style = MaterialTheme.typography.titleLarge)
            if (data != null) {
                if (data.isOnline) Text(statusText(data.sensors), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Connection(data)
            }
        }
        if (data != null) {
            Text(
                roomTemperature(data.sensors),
                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Light,
            )
        }
    }
}

/** Buttons of the first screen: the list, or the stove itself when there is only one. */
@Composable
fun HomeActions(onAlerts: () -> Unit, onLogout: () -> Unit) {
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    IconButton(onAlerts) { Icon(painterResource(R.drawable.ic_bell), stringResource(R.string.notifications)) }
    IconButton({ confirmLogout = true }) { Icon(painterResource(R.drawable.ic_logout), stringResource(R.string.logout)) }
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
