package fr.rgld.firenet

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.rgld.firenet.core.api.FirenetException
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
    else -> R.string.server_error
}

/** Debug builds only: the cause can quote the server's response. */
private fun FirenetException.log() {
    if (BuildConfig.DEBUG) Log.w("Firenet", "$message: ${cause?.message}")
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
                e.log()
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

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val stoves = account.repository.stoves()
                _state.update { it.copy(loading = false, stoves = stoves, error = null) }
                readStoves()
            } catch (e: FirenetException) {
                e.log()
                if (e.needsLogin) account.requireLogin()
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    /** Keeps the readings fresh until cancelled. */
    suspend fun poll() {
        while (true) {
            readStoves()
            delay(15.seconds)
        }
    }

    private suspend fun readStoves() {
        for (stove in _state.value.stoves) {
            try {
                val data = account.repository.status(stove.id)
                _state.update { it.copy(readings = it.readings + (stove.id to data)) }
            } catch (e: FirenetException) {
                e.log()
                if (e.needsLogin) return account.requireLogin()
            }
        }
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

    /** Reads the stove every few seconds until cancelled. */
    suspend fun poll() {
        while (true) {
            if (!_state.value.updating) read()
            delay(5.seconds)
        }
    }

    private suspend fun read() {
        try {
            val data = account.repository.status(stoveId)
            // A change started meanwhile: this reading may predate it.
            _state.update { if (it.updating) it else it.copy(data = data, readError = null) }
        } catch (e: FirenetException) {
            e.log()
            if (e.needsLogin) account.requireLogin()
            _state.update { it.copy(readError = e.messageRes()) }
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
                e.log()
                if (e.needsLogin) account.requireLogin()
                _state.update { it.copy(notice = e.messageRes()) }
            } finally {
                _state.update { it.copy(pending = null) }
            }
        }
    }

    fun noticeShown() = _state.update { it.copy(notice = null) }
}
