package fr.rgld.firenet.core.repository

import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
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

/** Stove operations, with one automatic login when the session has expired. */
class StoveRepository(
    private val client: FirenetClient,
    private val credentials: CredentialsProvider,
    private val confirmAttempts: Int = 10,
    private val confirmDelay: Duration = 2.seconds,
) {
    private val loginMutex = Mutex()

    @Volatile
    private var loginCount = 0

    suspend fun stoves(): List<Stove> = withSession { client.stoves() }

    suspend fun status(stoveId: String): StoveData = withSession { client.status(stoveId) }

    /** Reads the current settings, applies [change], sends them and waits until the server reports them. */
    suspend fun update(stoveId: String, change: (StoveControls) -> StoveControls): UpdateResult {
        val requested = change(status(stoveId).controls)
        val invalid = requested.invalidFields()
        if (invalid.isNotEmpty()) throw FirenetException.InvalidControls(invalid)

        withSession { client.sendControls(stoveId, requested) }

        var last: StoveData? = null
        repeat(confirmAttempts) {
            delay(confirmDelay)
            val data = try {
                status(stoveId)
            } catch (_: FirenetException.Network) {
                return@repeat
            } catch (_: FirenetException.Http) {
                return@repeat
            }
            if (data.controls.sameSettingsAs(requested)) return UpdateResult.Applied(data)
            last = data
        }
        return UpdateResult.Unconfirmed(last)
    }

    private suspend fun <T> withSession(block: suspend () -> T): T {
        val seen = loginCount
        return try {
            block()
        } catch (expired: FirenetException.SessionExpired) {
            loginMutex.withLock {
                // Another call may have logged in while this one was waiting.
                if (loginCount == seen) {
                    val (email, password) = credentials.credentials() ?: throw expired
                    client.login(email, password)
                    loginCount++
                }
            }
            block()
        }
    }
}
