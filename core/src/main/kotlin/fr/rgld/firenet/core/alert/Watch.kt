package fr.rgld.firenet.core.alert

import kotlinx.serialization.Serializable

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/**
 * Minutes between two background checks. They get rarer when the app is not opened for long, which also is what
 * Android tolerates, but stay hourly while the stove [heats] or when the latest check [failed].
 */
fun checkInterval(chosenMinutes: Int, sinceOpened: Long, heats: Boolean, failed: Boolean): Int = when {
    sinceOpened < 7 * DAY -> chosenMinutes
    heats || failed -> maxOf(chosenMinutes, 60)
    sinceOpened < 30 * DAY -> maxOf(chosenMinutes, 180)
    else -> 24 * 60
}

/** Health of the background checks: silence must mean that the stove is fine, never that nobody looks. Times in ms. */
@Serializable
data class Watch(
    val lastSuccess: Long? = null,
    val lastAttempt: Long? = null,
    val failingSince: Long? = null,
    val failures: Int = 0,
    /** Successive refusals of the saved login. */
    val refusals: Int = 0,
    val warnedAt: Long? = null,
) {
    /**
     * After a refused login, tries again an hour later, then daily: the website may have been at fault, but
     * insisting could get the account locked.
     */
    fun mayTry(now: Long): Boolean {
        val last = lastAttempt ?: return true
        if (refusals == 0 || now < last) return true
        // Slightly less than the period, so that a check started a bit early is not skipped.
        return now - last >= (if (refusals == 1) HOUR else DAY) - 10 * MINUTE
    }

    fun succeeded(now: Long) = Watch(lastSuccess = now, lastAttempt = now)

    fun failed(now: Long, refused: Boolean) = copy(
        lastAttempt = now,
        failingSince = failingSince?.takeIf { it <= now } ?: now,
        failures = failures + 1,
        refusals = if (refused) refusals + 1 else refusals,
    )

    /** What the user must be told now, if anything. Repeated weekly while it lasts. */
    fun warning(now: Long): Warning? {
        if (warnedAt != null && now - warnedAt in 0 until 7 * DAY) return null
        return when {
            refusals >= 2 -> Warning.LOGIN
            failures >= 3 && failingSince != null && now - failingSince >= DAY -> Warning.BLIND
            else -> null
        }
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    enum class Warning { LOGIN, BLIND }

    companion object {
        fun fromJson(text: String?): Watch = decode(text, serializer()) ?: Watch()
    }
}
