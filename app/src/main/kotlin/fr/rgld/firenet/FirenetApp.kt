package fr.rgld.firenet

import android.app.Application
import fr.rgld.firenet.alert.AlertCenter
import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.StoveRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class FirenetApp : Application() {
    val alerts by lazy { AlertCenter(this) }
    val account by lazy { Account(SecretStore(this), alerts) }
}

/** The signed-in account. */
class Account(private val secrets: SecretStore, private val alerts: AlertCenter) {
    private val client = FirenetClient(BuildConfig.FIRENET_URL, secrets)
    val repository = StoveRepository(client, secrets)

    private var sessions = 0
    private val _session = MutableStateFlow(if (secrets.hasCredentials) 0 else null)

    val hasCredentials: Boolean get() = secrets.hasCredentials

    /** A number identifying the current login, or null when the login screen is needed. */
    val session: StateFlow<Int?> = _session.asStateFlow()

    suspend fun login(credentials: Credentials) {
        withContext(Dispatchers.IO) { client.clearSession() }
        client.login(credentials.email, credentials.password)
        secrets.saveCredentials(credentials)
        _session.value = ++sessions
        alerts.resume()
    }

    suspend fun logout() {
        _session.value = null
        alerts.forget()
        withContext(Dispatchers.IO) { client.clearSession() }
        secrets.clear()
    }

    /** The saved login no longer works. It is kept, in case the refusal was temporary. */
    fun requireLogin() {
        _session.value = null
    }
}
