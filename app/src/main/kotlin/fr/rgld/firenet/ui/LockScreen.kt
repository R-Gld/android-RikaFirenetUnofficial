package fr.rgld.firenet.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.rgld.firenet.AppLock
import fr.rgld.firenet.AppLock.Outcome
import fr.rgld.firenet.R

/** Returns a function that asks the owner of the phone to identify. */
@Composable
fun rememberIdentification(lock: AppLock, onResult: (Outcome) -> Unit): () -> Unit {
    val context = LocalContext.current
    val title = stringResource(R.string.unlock_title)
    val report by rememberUpdatedState(onResult)
    val codeScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        report(if (it.resultCode == Activity.RESULT_OK) Outcome.RECOGNISED else Outcome.REFUSED)
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lock.prompt(context, title) { report(it) }
        } else {
            try {
                lock.codeScreen(title)?.let(codeScreen::launch)
            } catch (_: ActivityNotFoundException) {
                report(Outcome.REFUSED)
            }
        }
    }
}

@Composable
fun LockScreen(lock: AppLock, locking: Int) {
    // Asked once by itself: after a refusal, only the button asks again.
    var asked by rememberSaveable(locking) { mutableStateOf(false) }
    val identify = rememberIdentification(lock) { outcome ->
        when (outcome) {
            Outcome.RECOGNISED -> lock.unlock()
            Outcome.INTERRUPTED -> asked = false
            Outcome.REFUSED -> Unit
        }
    }
    LifecycleResumeEffect(locking) {
        if (!asked) {
            asked = true
            identify()
        }
        onPauseOrDispose {}
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(32.dp), Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.locked), style = MaterialTheme.typography.headlineSmall)
            Button(identify) { Text(stringResource(R.string.unlock)) }
        }
    }
}
