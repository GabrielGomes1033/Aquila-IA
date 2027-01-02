package ai.aquila.celular

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDateTime

/** O que a pessoa queria quando tocou em "Não era isso". A ordem é a de R.array.miss_wants. */
enum class Want { CHAT, QUESTION, ACTION, REPLY }

/** [before] é a frase anterior da pessoa, porque "e ela também" só faz sentido com ela. */
class Miss(val phrase: String, val before: String?, val reply: String, val want: Want, val at: LocalDateTime, val id: Long = 0)

/** Frases mal entendidas, guardadas só quando a pessoa toca no botão. Ficam neste celular até ela apagar ou compartilhar. */
class Misses(private val context: Context) {
    fun add(miss: Miss) = write {
        insertOrThrow("misses", null, ContentValues().apply {
            put("phrase", flat(miss.phrase)); put("before", miss.before?.let(::flat)); put("reply", flat(miss.reply))
            put("want", miss.want.name); put("at", miss.at.toString())
        })
        // cabe inteira num compartilhamento do Android
        delete("misses", "id NOT IN (SELECT id FROM misses ORDER BY id DESC LIMIT $LIMIT)", null)
        Unit
    }

    /** Da mais nova para a mais antiga. */
    fun all(): List<Miss> = Database(context).use { helper ->
        helper.readableDatabase.query("misses", arrayOf("phrase", "before", "reply", "want", "at", "id"), null, null, null, null, "id DESC").use { c ->
            buildList {
                while (c.moveToNext()) add(Miss(c.getString(0), c.getString(1), c.getString(2), Want.valueOf(c.getString(3)), LocalDateTime.parse(c.getString(4)), c.getLong(5)))
            }
        }
    }

    fun delete(id: Long) = write { delete("misses", "id = ?", arrayOf(id.toString())); Unit }

    fun clear() = write { delete("misses", null, null); Unit }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context).use { it.writableDatabase.block() }

    companion object {
        const val LIMIT = 300

        private fun flat(text: String) = text.replace(Regex("\\s+"), " ").trim().take(300)

        /** Uma por linha, no formato "queria|antes|frase|resposta", para entrar no treino sem digitar de novo. */
        fun export(misses: List<Miss>): String = misses.asReversed().joinToString("\n", "AQUILA ${BuildConfig.VERSION_NAME}\n") { m ->
            listOf(m.want.name, m.before.orEmpty(), m.phrase, m.reply).joinToString("|") { it.replace('|', '/') }
        }
    }
}
