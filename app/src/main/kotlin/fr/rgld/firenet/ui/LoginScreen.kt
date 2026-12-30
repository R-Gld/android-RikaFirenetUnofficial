package fr.rgld.firenet.ui

import android.util.Patterns
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.rgld.firenet.LoginViewModel
import fr.rgld.firenet.R

@Composable
fun LoginScreen(viewModel: LoginViewModel, onJournal: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // never written to the saved state
    var submitted by rememberSaveable { mutableStateOf(false) }
    val emailValid = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

    fun submit() {
        submitted = true
        if (emailValid && password.isNotEmpty()) viewModel.login(email, password)
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(88.dp).background(Brush.linearGradient(listOf(Ember.Bright, Ember.Deep)), CircleShape),
                Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_flame), null, Modifier.size(48.dp), tint = Color.White) }
            Text(stringResource(R.string.app_title), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.login_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(stringResource(R.string.email)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                isError = submitted && !emailValid,
                supportingText = { if (submitted && !emailValid) Text(stringResource(R.string.invalid_email)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .semantics { contentType = ContentType.EmailAddress },
            )
            val passwordMissing = submitted && password.isEmpty()
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.password)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                isError = passwordMissing,
                supportingText = { if (passwordMissing) Text(stringResource(R.string.please_enter_password)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .semantics { contentType = ContentType.Password },
            )
            state.error?.let { Alert(stringResource(it)) }
            Button(
                ::submit, Modifier.widthIn(max = 480.dp).fillMaxWidth().height(56.dp),
                enabled = !state.loading, shape = RoundedCornerShape(20.dp),
            ) {
                if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.login))
            }
            TextButton(onJournal) { Text(stringResource(R.string.diagnostic_journal)) }
        }
    }
}
