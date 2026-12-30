package fr.rgld.firenet.history

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.history.Activity
import fr.rgld.firenet.core.history.Reading
import fr.rgld.firenet.core.history.toReading
import fr.rgld.firenet.core.model.StoveData
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Firenet keeps no history: this one is made of the readings of the app, its background checks and its widget. */
class HistoryStore(context: Context, private val journal: EventLog) :
    SQLiteOpenHelper(context, "history.db", null, 1) {

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "history").apply { isDaemon = true } }
    private val latest = HashMap<String, Reading>() // only used by [writer]

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE reading (stove TEXT NOT NULL, at INTEGER NOT NULL, room REAL, target INTEGER, flame INTEGER NOT NULL, " +
                "activity TEXT NOT NULL, pellets INTEGER NOT NULL, logs INTEGER NOT NULL, PRIMARY KEY (stove, at)) WITHOUT ROWID",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Keeps a reading every five minutes, and each change of activity. */
    fun record(stoveId: String, data: StoveData) {
        if (!data.isOnline) return // outdated values
        val reading = data.toReading(System.currentTimeMillis())
        writer.execute {
            try {
                val last = latest[stoveId]
                if (last != null && last.activity == reading.activity && reading.at - last.at in 0 until FIVE_MINUTES) return@execute
                val row = ContentValues().apply {
                    put("stove", stoveId)
                    put("at", reading.at)
                    put("room", reading.room)
                    put("target", reading.target)
                    put("flame", reading.flame)
                    put("activity", reading.activity.name)
                    put("pellets", reading.pelletsKg)
                    put("logs", reading.logMinutes)
                }
                writableDatabase.insertWithOnConflict("reading", null, row, SQLiteDatabase.CONFLICT_REPLACE)
                if (last == null) {
                    writableDatabase.delete("reading", "at < ?", arrayOf("${reading.at - KEPT}"))
                }
                latest[stoveId] = reading
            } catch (e: Exception) { // such as a full disk
                journal.log("History not written: $e")
            }
        }
    }

    fun forget() = writer.execute {
        try {
            latest.clear()
            writableDatabase.delete("reading", null, null)
        } catch (e: Exception) {
            journal.log("History not deleted: $e")
        }
    }

    /** Readings since [from], preceded by the last one before it, from which the use of the first day is counted. */
    suspend fun since(stoveId: String, from: Long): List<Reading> = withContext(Dispatchers.IO) {
        try {
            readableDatabase.rawQuery(
                "SELECT at, room, target, flame, activity, pellets, logs FROM reading WHERE stove = ?1 AND at >= " +
                    "COALESCE((SELECT MAX(at) FROM reading WHERE stove = ?1 AND at < CAST(?2 AS INTEGER)), CAST(?2 AS INTEGER)) ORDER BY at",
                arrayOf(stoveId, "$from"),
            ).use { row ->
                buildList {
                    while (row.moveToNext()) {
                        add(
                            Reading(
                                at = row.getLong(0),
                                room = if (row.isNull(1)) null else row.getDouble(1),
                                target = if (row.isNull(2)) null else row.getInt(2),
                                flame = row.getInt(3),
                                activity = Activity.entries.firstOrNull { it.name == row.getString(4) } ?: Activity.IDLE,
                                pelletsKg = row.getInt(5),
                                logMinutes = row.getInt(6),
                            ),
                        )
                    }
                }
            }
        } catch (e: Exception) {
            journal.log("History not read: $e")
            emptyList()
        }
    }

    private companion object {
        val FIVE_MINUTES = TimeUnit.MINUTES.toMillis(5)
        val KEPT = TimeUnit.DAYS.toMillis(400)
    }
}
