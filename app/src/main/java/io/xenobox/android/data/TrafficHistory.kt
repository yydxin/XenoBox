package io.xenobox.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Usage(val uploaded: Long = 0, val downloaded: Long = 0) {
    operator fun plus(other: Usage) = Usage(uploaded + other.uploaded, downloaded + other.downloaded)
}

data class DailyUsage(val date: LocalDate, val usage: Usage)

data class UsageSummary(val days: List<DailyUsage>, val today: Usage, val total: Usage)

data class UsageSample(val from: Long, val until: Long, val usage: Usage)

class TrafficHistory private constructor(context: Context) :
    SQLiteOpenHelper(context, "xenobox_traffic.db", null, 1) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE daily (day TEXT PRIMARY KEY NOT NULL, uploaded INTEGER NOT NULL, downloaded INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history_settings (id INTEGER PRIMARY KEY, cleared_at INTEGER NOT NULL)")
        db.execSQL("INSERT INTO history_settings VALUES (1, 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Missing traffic migration $oldVersion to $newVersion")
    }

    fun add(samples: List<UsageSample>) {
        if (samples.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val clearedAt = db.rawQuery("SELECT cleared_at FROM history_settings WHERE id = 1", null)
                .use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L }
            val zone = ZoneId.systemDefault()
            val days = samples.asSequence().filter { it.from >= clearedAt }
                .groupingBy { Instant.ofEpochMilli(it.until).atZone(zone).toLocalDate().toString() }
                .fold(Usage()) { sum, sample -> sum + sample.usage }
            for ((day, usage) in days) {
                db.execSQL("INSERT OR IGNORE INTO daily VALUES (?, 0, 0)", arrayOf(day))
                db.execSQL(
                    "UPDATE daily SET uploaded = uploaded + ?, downloaded = downloaded + ? WHERE day = ?",
                    arrayOf<Any>(usage.uploaded, usage.downloaded, day)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun read(): UsageSummary {
        val days = readableDatabase.rawQuery("SELECT day, uploaded, downloaded FROM daily ORDER BY day DESC", null)
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(DailyUsage(LocalDate.parse(cursor.getString(0)), Usage(cursor.getLong(1), cursor.getLong(2))))
                    }
                }
            }
        val today = LocalDate.now()
        return UsageSummary(
            days, days.firstOrNull { it.date == today }?.usage ?: Usage(),
            days.fold(Usage()) { sum, day -> sum + day.usage },
        )
    }

    fun clear() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("daily", null, null)
            val values = ContentValues().apply { put("cleared_at", System.currentTimeMillis()) }
            db.update("history_settings", values, "id = 1", null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        @Volatile private var instance: TrafficHistory? = null
        fun get(context: Context): TrafficHistory = instance ?: synchronized(this) {
            instance ?: TrafficHistory(context.applicationContext).also { instance = it }
        }
    }
}
