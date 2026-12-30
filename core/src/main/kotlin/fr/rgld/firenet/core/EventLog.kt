package fr.rgld.firenet.core

/** Receives what happens, for diagnosis. Never given an email, a password, a cookie or a complete stove id. */
interface EventLog {
    fun log(message: String)

    /** Replaces the previous content kept under [name]. */
    fun snapshot(name: String, content: String) {}

    object None : EventLog {
        override fun log(message: String) {}
    }
}

/** Enough to tell two stoves apart in a log, without identifying them. */
fun shortId(stoveId: String): String = "…" + stoveId.takeLast(3)
