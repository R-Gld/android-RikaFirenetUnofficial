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
    /** The phone could not read or write the saved login, possibly only for now. */
    class Storage(cause: Throwable) : FirenetException("Secure storage unavailable: $cause", cause)
    /** A bug in this app, or an unexpected Android restriction. */
    class Internal(cause: Throwable) : FirenetException("Unexpected failure: $cause", cause)
    /** The website did not accept a form, such as a new name. */
    class FormRejected : FirenetException("The website rejected the form")
    class ControlsRejected : FirenetException("The server rejected the controls")
}
