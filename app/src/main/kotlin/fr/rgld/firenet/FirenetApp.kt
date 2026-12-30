package fr.rgld.firenet

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import fr.rgld.firenet.alert.AlertCenter
import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.StoveRepository
import fr.rgld.firenet.diagnostics.Journal
import fr.rgld.firenet.diagnostics.recordCrashes
import fr.rgld.firenet.diagnostics.recordPastExits
import fr.rgld.firenet.history.HistoryStore
import fr.rgld.firenet.widget.WidgetCenter
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class FirenetApp : Application() {
    val journal by lazy { Journal(File(filesDir, "journal")) }
    val alerts by lazy { AlertCenter(this, journal) }
    val widgets by lazy { WidgetCenter(this, journal) }
    val lock by lazy { AppLock(this, journal) }
    val history by lazy { HistoryStore(this, journal) }
    val account by lazy { Account(this, SecretStore(this, journal), alerts, widgets, history, journal) }

    override fun onCreate() {
        super.onCreate()
        recordCrashes(journal)
        journal.log("Started ${BuildConfig.VERSION_NAME}")
        thread(name = "startup") {
            try {
                recordPastExits(this, journal)
                alerts.ensureScheduled()
            } catch (e: Exception) {
                journal.log("Startup: $e")
            }
        }
    }
}

/** The signed-in account. */
class Account(
    context: Context,
    private val secrets: SecretStore,
    private val alerts: AlertCenter,
    private val widgets: WidgetCenter,
    val history: HistoryStore,
    private val journal: Journal,
) {
    private val prefs = context.getSharedPreferences("stoves", Context.MODE_PRIVATE)
    private val client = FirenetClient(BuildConfig.FIRENET_URL, secrets, journal)
    val repository = StoveRepository(
        client, secrets, journal, clock = SystemClock::elapsedRealtime,
        onStatus = { stoveId, data ->
            history.record(stoveId, data)
            widgets.show(stoveId, data)
        },
    )

    private var sessions = 0
    private val _session = MutableStateFlow(if (secrets.hasCredentials) 0 else null)

    val hasCredentials: Boolean get() = secrets.hasCredentials

    /** A number identifying the current login, or null when the login screen is needed. */
    val session: StateFlow<Int?> = _session.asStateFlow()

    /** The stoves last listed: they show at once, and are still watched if the website's list page changes. */
    val knownStoves: List<Stove>
        get() = prefs.all.entries.mapNotNull { (id, name) -> (name as? String)?.let { Stove(id, it) } }.sortedBy { it.name }

    private val _listed = MutableStateFlow(emptyList<Stove>())

    /** The latest list received, empty before the first one. */
    val listed: StateFlow<List<Stove>> = _listed.asStateFlow()

    /** Falls back on the known stoves for any reason that does not prevent reading them. */
    suspend fun stoves(): List<Stove> {
        val known = knownStoves
        val listed = try {
            repository.stoves()
        } catch (e: FirenetException) {
            if (known.isEmpty() || !(e is FirenetException.UnexpectedContent || e is FirenetException.Http)) throw e
            return known
        }
        remember(listed)
        return listed
    }

    private fun remember(stoves: List<Stove>) {
        if (stoves.isNotEmpty() && stoves.toSet() != knownStoves.toSet()) {
            prefs.edit { clear(); stoves.forEach { putString(it.id, it.name) } }
        }
        _listed.value = stoves
    }

    suspend fun rename(stoveId: String, name: String): List<Stove> = repository.rename(stoveId, name).also(::remember)

    suspend fun login(credentials: Credentials) {
        withContext(Dispatchers.IO) { client.clearSession() }
        client.login(credentials.email, credentials.password)
        secrets.saveCredentials(credentials)
        journal.log("Logged in")
        _session.value = ++sessions
        alerts.resume()
        widgets.refresh()
    }

    suspend fun logout() = withContext(NonCancellable) {
        journal.log("Logged out")
        _session.value = null
        alerts.forget()
        withContext(Dispatchers.IO) { client.clearSession() }
        secrets.clear()
        prefs.edit { clear() }
        _listed.value = emptyList()
        widgets.forget()
        history.forget()
    }

    /** The saved login no longer works. It is kept, in case the refusal was temporary. */
    fun requireLogin() {
        journal.log("Asking to log in again")
        _session.value = null
    }
}
