package fr.rgld.firenet.core.api

import java.io.IOException

/** Every failure the Firenet client can report. */
sealed class FirenetException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class InvalidCredentials : FirenetException("Email or password rejected")
    class SessionExpired : FirenetException("Session expired")
    class Network(cause: IOException) : FirenetException("Network error", cause)
    class Http(val code: Int) : FirenetException("Unexpected HTTP status $code")
    class UnexpectedContent(cause: Throwable? = null) : FirenetException("Unexpected response content", cause)
    class InvalidControls(val fields: List<String>) : FirenetException("Invalid controls: $fields")
    class ControlsRejected : FirenetException("The server rejected the controls")
}
