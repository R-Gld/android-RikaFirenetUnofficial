package fr.rgld.firenet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.rgld.firenet.ProfileViewModel
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.Profile
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(viewModel: ProfileViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) { viewModel.load() }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(resources.getString(it))
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile)) },
                navigationIcon = {
                    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.fillMaxWidth().height(4.dp)) {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally,
            ) {
                state.error?.let {
                    Alert(stringResource(it))
                    TextButton(viewModel::load) { Text(stringResource(R.string.retry)) }
                }
                val draft = state.draft
                val form = state.form
                if (draft != null && form != null) {
                    Fields(draft, form.languages, form.countries, viewModel::edit)
                    Button(viewModel::save, Modifier.fillMaxWidth(), enabled = !state.busy && draft != form.profile) {
                        Text(stringResource(R.string.save))
                    }
                    EraseButton(!state.busy, viewModel::erase)
                }
            }
        }
    }
}

/** The website has a box for this, which it does not remember: a button says better what happens. */
@Composable
private fun EraseButton(enabled: Boolean, onErase: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ confirm = true }, Modifier.fillMaxWidth(), enabled) { Text(stringResource(R.string.erase_personal_data)) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.erase_personal_data)) },
            text = { Text(stringResource(R.string.erase_personal_data_info)) },
            confirmButton = { TextButton({ confirm = false; onErase() }) { Text(stringResource(R.string.erase)) } },
            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Fields(profile: Profile, languages: Map<String, String>, countries: List<String>, edit: ((Profile) -> Profile) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    fun country(code: String) = Locale.Builder().setRegion(code).build().getDisplayCountry(locale)
    val countryNames = remember(countries, locale) {
        // Codes this phone cannot name are shown as they are.
        countries.associateWith { runCatching { country(it) }.getOrNull()?.ifEmpty { null } ?: it }.toList()
            .sortedWith(compareBy(Collator.getInstance(locale)) { it.second }).toMap()
    }
    Section {
        Choice(R.string.site_language, profile.language, languages) { edit { p -> p.copy(language = it) } }
        Choice(R.string.country, profile.country, countryNames) { edit { p -> p.copy(country = it) } }
    }
    Section(stringResource(R.string.personal_data)) {
        Field(R.string.first_name, profile.firstName) { edit { p -> p.copy(firstName = it) } }
        Field(R.string.last_name, profile.lastName) { edit { p -> p.copy(lastName = it) } }
        Field(R.string.street, profile.street) { edit { p -> p.copy(street = it) } }
        Field(R.string.street_number, profile.streetNumber) { edit { p -> p.copy(streetNumber = it) } }
        Field(R.string.zip, profile.zip) { edit { p -> p.copy(zip = it) } }
        Field(R.string.city, profile.city) { edit { p -> p.copy(city = it) } }
        Field(R.string.phone, profile.phone, KeyboardType.Phone) { edit { p -> p.copy(phone = it) } }
    }
}

@Composable
private fun Field(label: Int, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) }, singleLine = true,
    shape = RoundedCornerShape(16.dp),
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, keyboardType = type, imeAction = ImeAction.Next),
)

/** One of the [options], names by code, chosen in a list that can be searched when it is long. */
@Composable
private fun Choice(label: Int, code: String, options: Map<String, String>, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable(open) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = true }) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(options[code] ?: code.ifEmpty { "—" }, style = MaterialTheme.typography.titleMedium)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(label)) },
            text = {
                Column {
                    if (options.size > 10) Field(R.string.search, search) { search = it }
                    LazyColumn {
                        items(options.filterValues { plain(search) in plain(it) }.toList(), key = { it.first }) { (option, name) ->
                            Text(
                                name,
                                Modifier.fillMaxWidth().clickable(role = Role.Button) { open = false; onChoose(option) }.padding(vertical = 14.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (option == code) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val ACCENTS = Regex("\\p{Mn}+")

/** Without accents or capitals, so that "etats" finds "États-Unis". */
private fun plain(text: String) = Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
