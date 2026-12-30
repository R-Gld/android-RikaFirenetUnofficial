package fr.rgld.firenet

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.history.Reading
import fr.rgld.firenet.core.model.Profile
import fr.rgld.firenet.core.model.ProfileForm
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.UpdateResult
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@StringRes
private fun FirenetException.messageRes(): Int = when (this) {
    is FirenetException.InvalidCredentials, is FirenetException.SessionExpired -> R.string.login_rejected
    is FirenetException.Network -> R.string.connection_error
    is FirenetException.FormRejected -> R.string.form_rejected
    is FirenetException.Storage -> R.string.storage_error
    else -> R.string.server_error
}

private val FirenetException.needsLogin
    get() = this is FirenetException.InvalidCredentials || this is FirenetException.SessionExpired

class LoginViewModel(private val account: Account) : ViewModel() {
    data class State(val loading: Boolean = false, @param:StringRes val error: Int? = null)

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun login(email: String, password: String) {
        if (_state.value.loading) return
        _state.value = State(loading = true)
        viewModelScope.launch {
            _state.value = try {
                account.login(Credentials(email.trim(), password))
                State()
            } catch (e: FirenetException) {
                State(error = e.messageRes())
            }
        }
    }
}

class StoveListViewModel(private val account: Account) : ViewModel() {
    data class State(
        val loading: Boolean = true,
        val stoves: List<Stove> = emptyList(),
        /** Latest reading by stove id; a stove that could not be read keeps its previous one. */
        val readings: Map<String, StoveData> = emptyMap(),
        @param:StringRes val error: Int? = null,
    )

    private val _state = MutableStateFlow(State(stoves = account.knownStoves))
    val state = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            account.listed.collect { stoves -> if (stoves.isNotEmpty()) _state.update { it.copy(stoves = stoves) } }
        }
    }

    fun refresh() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val stoves = account.stoves()
                _state.update { it.copy(loading = false, stoves = stoves, error = null) }
                readStoves()
            } catch (e: FirenetException) {
                if (e.needsLogin) account.requireLogin()
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    /** Keeps the readings fresh until cancelled. */
    suspend fun poll() {
        while (true) {
            delay(if (readStoves()) 15.seconds else 20.seconds)
        }
    }

    /** False when a stove could not be read. */
    private suspend fun readStoves(): Boolean {
        var complete = true
        for (stove in _state.value.stoves) {
            try {
                val data = account.repository.status(stove.id)
                _state.update { it.copy(readings = it.readings + (stove.id to data)) }
            } catch (e: FirenetException) {
                complete = false
                if (e.needsLogin) {
                    account.requireLogin()
                    break
                }
            }
        }
        return complete
    }

    fun logout() {
        viewModelScope.launch { account.logout() }
    }
}

class StoveViewModel(private val account: Account, private val stoveId: String) : ViewModel() {
    data class State(
        val data: StoveData? = null,
        /** Settings being sent, shown right away while the server confirms them. */
        val pending: StoveControls? = null,
        val renaming: Boolean = false,
        /** The latest read failed: [data] may be outdated. */
        @param:StringRes val readError: Int? = null,
        /** Outcome of the latest change, when it is not a plain success. */
        @param:StringRes val notice: Int? = null,
    ) {
        val updating: Boolean get() = pending != null
        val controls: StoveControls? get() = pending ?: data?.controls
    }

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    /** Successive failed readings. */
    private var failures = 0

    /** Reads the stove every few seconds until cancelled. */
    suspend fun poll() {
        while (true) {
            if (!_state.value.updating) read()
            // Slows down while it fails.
            delay((5 * (failures + 1)).coerceAtMost(20).seconds)
        }
    }

    private suspend fun read() {
        try {
            val data = account.repository.status(stoveId)
            failures = 0
            // A change started meanwhile: this reading may predate it.
            _state.update { if (it.updating) it else it.copy(data = data, readError = null) }
        } catch (e: FirenetException) {
            if (e.needsLogin) account.requireLogin()
            failures++
            // A single failure is nothing to worry about when there is something to show.
            _state.update { if (failures < 2 && it.data != null) it else it.copy(readError = e.messageRes()) }
        }
    }

    fun change(change: (StoveControls) -> StoveControls) {
        val current = _state.value
        val controls = current.data?.controls ?: return
        if (current.updating) return
        _state.update { it.copy(pending = change(controls), notice = null) }
        viewModelScope.launch {
            try {
                when (val result = account.repository.update(stoveId, change)) {
                    is UpdateResult.Applied ->
                        _state.update { it.copy(data = result.data, readError = null) }
                    is UpdateResult.Unconfirmed ->
                        _state.update { it.copy(data = result.last ?: it.data, notice = R.string.not_confirmed) }
                }
            } catch (e: FirenetException) {
                if (e.needsLogin) account.requireLogin()
                _state.update { it.copy(notice = e.messageRes()) }
            } finally {
                _state.update { it.copy(pending = null) }
            }
        }
    }

    fun rename(name: String) {
        if (_state.value.renaming) return
        _state.update { it.copy(renaming = true, notice = null) }
        viewModelScope.launch {
            val notice = try {
                val renamed = account.rename(stoveId, name).any { it.id == stoveId && it.name == name }
                if (renamed) null else R.string.not_confirmed
            } catch (e: FirenetException) {
                if (e.needsLogin) account.requireLogin()
                e.messageRes()
            }
            _state.update { it.copy(renaming = false, notice = notice) }
        }
    }

    suspend fun history(from: Long): List<Reading> = account.history.since(stoveId, from)

    fun noticeShown() = _state.update { it.copy(notice = null) }
}

class ProfileViewModel(private val account: Account) : ViewModel() {
    data class State(
        val busy: Boolean = false,
        /** As known by the website. */
        val form: ProfileForm? = null,
        /** With the changes not saved yet. */
        val draft: Profile? = null,
        @param:StringRes val error: Int? = null,
        @param:StringRes val notice: Int? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    /** Unsaved changes survive leaving the page. */
    fun load() {
        val current = _state.value
        if (current.busy || current.draft != current.form?.profile) return
        run { account.repository.profile() }
    }

    fun edit(change: (Profile) -> Profile) = _state.update { if (it.busy) it else it.copy(draft = it.draft?.let(change)) }

    fun save() {
        val draft = _state.value.draft ?: return
        if (_state.value.busy) return
        run({ if (it.profile == draft.trimmed()) R.string.saved else R.string.saved_differently }) { account.repository.saveProfile(draft) }
    }

    fun erase() {
        if (_state.value.busy) return
        run({ if (it.profile == it.profile.withoutPersonalData()) R.string.personal_data_erased else R.string.saved_differently }) {
            account.repository.erasePersonalData()
        }
    }

    private fun run(outcome: (ProfileForm) -> Int? = { null }, request: suspend () -> ProfileForm) {
        _state.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val form = request()
                _state.value = State(form = form, draft = form.profile, notice = outcome(form))
            } catch (e: FirenetException) {
                if (e.needsLogin) account.requireLogin()
                _state.update {
                    if (it.form == null) it.copy(busy = false, error = e.messageRes()) else it.copy(busy = false, notice = e.messageRes())
                }
            }
        }
    }

    fun noticeShown() = _state.update { it.copy(notice = null) }
}
