package ai.aquila.celular

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Banco local, um para cada perfil. */
class Database(context: Context, user: Int = Profiles.active(context)) : SQLiteOpenHelper(context, file(user), null, 5) {
    companion object {
        fun file(user: Int) = Profiles.file("aquila", user) + ".db"
    }

    override fun onCreate(db: SQLiteDatabase) {
        // "at" é a hora local: mudar de fuso não muda a hora do lembrete
        db.execSQL("CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at TEXT NOT NULL, days TEXT NOT NULL)")
        createAnswers(db)
        createHabits(db)
        createMisses(db)
        createNotes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createAnswers(db)
        if (oldVersion < 3) createHabits(db)
        if (oldVersion < 4) createMisses(db)
        if (oldVersion < 5) createNotes(db)
    }

    private fun createNotes(db: SQLiteDatabase) = db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at TEXT NOT NULL)")

    private fun createMisses(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE misses (id INTEGER PRIMARY KEY AUTOINCREMENT, phrase TEXT NOT NULL, before TEXT, reply TEXT NOT NULL, " +
            "want TEXT NOT NULL, at TEXT NOT NULL)",
    )

    private fun createHabits(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE habits (id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT NOT NULL, kind TEXT NOT NULL, label TEXT NOT NULL, " +
            "phrase TEXT NOT NULL, at TEXT NOT NULL)",
    )

    private fun createAnswers(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE answers (id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT NOT NULL UNIQUE, question TEXT NOT NULL, " +
            "text TEXT NOT NULL, sources TEXT NOT NULL, created INTEGER NOT NULL, expires INTEGER NOT NULL)",
    )
}
