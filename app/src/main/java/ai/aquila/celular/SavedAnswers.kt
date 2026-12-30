package ai.aquila.celular

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

class Source(val title: String, val url: String)

class SavedAnswer(val id: Long, val question: String, val text: String, val sources: List<Source>, val created: Long, val expires: Long)

/** Respostas guardadas no celular, com data e validade. */
class SavedAnswers(private val context: Context) {
    fun find(key: String): SavedAnswer? = read("key = ?", arrayOf(key)).firstOrNull()

    fun all(): List<SavedAnswer> = read(null, null)

    fun save(key: String, question: String, text: String, sources: List<Source>, created: Long, expires: Long) {
        val json = JSONArray(sources.map { JSONObject().put("title", it.title).put("url", it.url) })
        write {
            insertWithOnConflict("answers", null, ContentValues().apply {
                put("key", key); put("question", question); put("text", text); put("sources", json.toString())
                put("created", created); put("expires", expires)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            execSQL("DELETE FROM answers WHERE id NOT IN (SELECT id FROM answers ORDER BY created DESC LIMIT 500)")
        }
        prune(created)
    }

    /** Previsão velha não serve mais; o resto ainda ajuda sem internet, por até 90 dias. */
    fun prune(now: Long) = write {
        delete("answers", "created < ? OR (key LIKE 'tempo|%' AND created < ?)", arrayOf((now - 90 * DAY).toString(), (now - 2 * DAY).toString()))
        Unit
    }

    fun delete(id: Long) = write { delete("answers", "id = ?", arrayOf(id.toString())); Unit }

    fun clear() = write { delete("answers", null, null); Unit }

    private fun read(where: String?, args: Array<String>?) = Database(context).use { helper ->
        helper.readableDatabase.query("answers", arrayOf("id", "question", "text", "sources", "created", "expires"), where, args, null, null, "created DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    val json = JSONArray(c.getString(3))
                    val sources = (0 until json.length()).map { json.getJSONObject(it) }.map { Source(it.getString("title"), it.getString("url")) }
                    add(SavedAnswer(c.getLong(0), c.getString(1), c.getString(2), sources, c.getLong(4), c.getLong(5)))
                }
            }
        }
    }

    private companion object { const val DAY = 24 * 60 * 60 * 1000L }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context).use { it.writableDatabase.block() }
}
