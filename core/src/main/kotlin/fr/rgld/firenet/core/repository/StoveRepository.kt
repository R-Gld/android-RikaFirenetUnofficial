package fr.rgld.firenet.core.repository

import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.model.Profile
import fr.rgld.firenet.core.model.ProfileForm
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.shortId
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Credentials(val email: String, val password: String) {
    override fun toString() = "Credentials(***)"
}

fun interface CredentialsProvider {
    suspend fun credentials(): Credentials?
}

sealed interface UpdateResult {
    /** The server now reports the requested settings. */
    data class Applied(val data: StoveData) : UpdateResult

    /** The settings were sent, but the server never reported them back. [last] is the latest known state. */
    data class Unconfirmed(val last: StoveData?) : UpdateResult
}

/** Stove operations, with one automatic login when the session has expired. Only throws [FirenetException]. */
class StoveRepository(
    private val client: FirenetClient,
    private val credentials: CredentialsProvider,
    private val events: EventLog = EventLog.None,
    /** Called with each successful reading, whoever asked for it. */
    private val onStatus: (stoveId: String, StoveData) -> Unit = { _, _ -> },
    private val confirmAttempts: Int = 10,
    private val confirmDelay: Duration = 2.seconds,
    /** Milliseconds. Must go on while the device sleeps, which the default does not on Android. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val loginMutex = Mutex()
    private val lastStates = ConcurrentHashMap<String, String>()

    @Volatile
    private var loginCount = 0

    /** A login that did not help, and when: trying it again with every reading could get the account locked. */
    private class FailedLogin(val credentials: Credentials, val at: Long, val error: FirenetException)
    private var failedLogin: FailedLogin? = null

    suspend fun stoves(): List<Stove> = guarded { withSession { client.stoves() } }

    suspend fun status(stoveId: String): StoveData = guarded {
        withSession { client.status(stoveId) }.also {
            logChanges(stoveId, it)
            onStatus(stoveId, it)
        }
    }

    /** Reads the current settings, applies [change], sends them and waits until the server reports them. */
    suspend fun update(stoveId: String, change: (StoveControls) -> StoveControls): UpdateResult = guarded {
        val before = status(stoveId)
        val current = before.controls ?: throw FirenetException.UnexpectedContent()
        val requested = change(current)
        val wanted = requested.changedFrom(current)
        if (wanted.isEmpty()) return@guarded UpdateResult.Applied(before)
        // Only what changes: an odd value already in the stove must not prevent turning it off.
        val invalid = requested.invalidFields().filter { it in wanted }
        events.log("Change ${shortId(stoveId)}: $wanted" + if (invalid.isEmpty()) "" else ", refused for $invalid")
        if (invalid.isNotEmpty()) throw FirenetException.InvalidControls(invalid)

        // Without an answer, the settings may still have been received: the stove will tell.
        val unanswered = try {
            withSession { client.sendControls(stoveId, requested) }
            null
        } catch (e: FirenetException.Network) {
            e
        }
        val last = confirm(stoveId, wanted)
        if (last?.controls?.has(wanted) == true) {
            events.log("Change ${shortId(stoveId)}: confirmed")
            return@guarded UpdateResult.Applied(last)
        }
        events.log("Change ${shortId(stoveId)}: not confirmed")
        if (unanswered != null) throw unanswered
        UpdateResult.Unconfirmed(last)
    }

    /** Returns the stoves as listed afterwards. */
    suspend fun rename(stoveId: String, name: String): List<Stove> = guarded {
        val wanted = name.trim().replace(SPACES, " ")
        val unanswered = unanswered { withSession { client.rename(stoveId, wanted) } }
        val stoves = withSession { client.stoves() }
        val renamed = stoves.any { it.id == stoveId && it.name == wanted }
        if (unanswered != null && !renamed) throw unanswered
        events.log("Stove ${shortId(stoveId)} renamed" + if (renamed) "" else ", but listed under another name")
        stoves
    }

    suspend fun profile(): ProfileForm = guarded { withSession { client.profile() } }

    /** Returns the profile as the website knows it afterwards. */
    suspend fun saveProfile(profile: Profile): ProfileForm = send(profile.trimmed(), anonymous = false)

    /** Also tells the website that the owner does not want to share their personal data. */
    suspend fun erasePersonalData(): ProfileForm = send(profile().profile.withoutPersonalData(), anonymous = true)

    private suspend fun send(sent: Profile, anonymous: Boolean): ProfileForm = guarded {
        val unanswered = unanswered { withSession { client.saveProfile(sent, anonymous) } }
        val saved = withSession { client.profile() }
        val differences = sent.differences(saved.profile)
        if (unanswered != null && differences.isNotEmpty()) throw unanswered
        events.log("Profile saved" + if (differences.isEmpty()) "" else ", but read back with other values for $differences")
        saved
    }

    /** Without an answer, the website may still have received the change: reading it again will tell. */
    private suspend fun unanswered(send: suspend () -> Unit): FirenetException.Network? = try {
        send()
        null
    } catch (e: FirenetException.Network) {
        e
    }

    /** The latest reading, as soon as it has the [wanted] settings or when it is time to give up. */
    private suspend fun confirm(stoveId: String, wanted: Map<String, String>): StoveData? {
        var last: StoveData? = null
        var failures = 0
        repeat(confirmAttempts) {
            delay(confirmDelay)
            try {
                val data = status(stoveId)
                last = data
                failures = 0
                if (data.controls?.has(wanted) == true) return data
            } catch (e: FirenetException) {
                if (e is FirenetException.InvalidCredentials || e is FirenetException.SessionExpired) throw e
                if (++failures == 3) return last
            }
        }
        return last
    }

    private suspend fun <T> withSession(block: suspend () -> T): T {
        val seen = loginCount
        try {
            return block()
        } catch (expired: FirenetException.SessionExpired) {
            loginMutex.withLock {
                // Another call may have logged in while this one was waiting.
                if (loginCount == seen) logInAgain(expired)
            }
        }
        return try {
            block()
        } catch (_: FirenetException.SessionExpired) {
            // The login was just accepted, so the credentials are not the problem.
            val refused = FirenetException.Http(401)
            credentials.credentials()?.let { failedLogin = FailedLogin(it, clock(), refused) }
            throw refused
        }
    }

    private suspend fun logInAgain(expired: FirenetException) {
        val saved = credentials.credentials() ?: throw expired
        failedLogin?.let { if (it.credentials == saved && clock() - it.at < LOGIN_PAUSE_MS) throw it.error }
        events.log("Session expired, logging in again")
        try {
            client.login(saved.email, saved.password)
        } catch (e: FirenetException) {
            if (e !is FirenetException.Network) failedLogin = FailedLogin(saved, clock(), e)
            throw e
        }
        failedLogin = null
        loginCount++
    }

    private fun logChanges(stoveId: String, data: StoveData) {
        val state = with(data.sensors) {
            "state $statusMainState.$statusSubState $status, error $statusError.$statusSubError, warning $statusWarning, " +
                "service $statusService, ${if (data.isOnline) "online" else "offline"}, " +
                (data.controls?.run { "on $onOff, mode $operatingMode, target $targetTemperature, power $heatingPower" } ?: "no controls")
        }
        if (lastStates.put(stoveId, state) != state) events.log("Stove ${shortId(stoveId)}: $state")
    }

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirenetException) {
        throw e
    } catch (e: Exception) {
        events.log("Unexpected failure: ${e.stackTraceToString().take(3000)}")
        throw FirenetException.Internal(e)
    }

    private companion object {
        val SPACES = Regex("\\s+")
        const val LOGIN_PAUSE_MS = 60_000
    }
}
