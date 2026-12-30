package fr.rgld.firenet.diagnostics

import android.util.Log
import fr.rgld.firenet.BuildConfig
import fr.rgld.firenet.core.EventLog
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** What the app did, kept on the phone in two files of limited size. Logging never fails nor blocks the caller. */
class Journal(private val directory: File) : EventLog {
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "journal").apply { isDaemon = true } }
    private val current = File(directory, "journal.txt")
    private val previous = File(directory, "journal-previous.txt")
    private val snapshotTimes = ConcurrentHashMap<String, Long>()

    override fun log(message: String) {
        val line = line(message)
        try {
            writer.execute { append(line) }
        } catch (_: RuntimeException) {
        }
    }

    override fun snapshot(name: String, content: String) {
        val now = System.nanoTime()
        val last = snapshotTimes[name]
        if (last != null && now - last < TimeUnit.MINUTES.toNanos(1)) return
        snapshotTimes[name] = now
        val line = line(content)
        try {
            writer.execute { quietly { File(directory, "$SNAPSHOT$name.txt").writeText(line) } }
        } catch (_: RuntimeException) {
        }
    }

    /** For a process about to die: written before returning. */
    fun logNow(message: String) {
        log(message)
        flush()
    }

    /** Oldest first. */
    fun read(): String {
        flush()
        return listOf(previous, current).joinToString("") { file -> quietly { if (file.exists()) file.readText() else "" }.orEmpty() }
    }

    fun snapshots(): String {
        flush()
        return directory.listFiles { file -> file.name.startsWith(SNAPSHOT) }.orEmpty().sorted()
            .joinToString("\n") { file -> file.name.removePrefix(SNAPSHOT) + "\n" + quietly { file.readText() } }
    }

    private fun flush() {
        quietly { writer.submit {}.get(2, TimeUnit.SECONDS) }
    }

    private fun append(line: String) = quietly {
        directory.mkdirs()
        if (current.length() > MAX_BYTES) {
            previous.delete()
            current.renameTo(previous)
        }
        current.appendText(line)
        if (BuildConfig.DEBUG) Log.i("Firenet", line.trimEnd())
    }

    private fun line(message: String) = "${LocalDateTime.now().format(TIME)} $message\n"

    /** A full disk must not take the app down. */
    private fun <T> quietly(block: () -> T): T? = try {
        block()
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MAX_BYTES = 512 * 1024
        const val SNAPSHOT = "last-"
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT)
    }
}
