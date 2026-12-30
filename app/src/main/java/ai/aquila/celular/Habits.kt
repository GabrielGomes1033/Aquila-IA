package ai.aquila.celular

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

enum class HabitKind { APP, MUSIC, CLOCK, WEATHER }

/** [phrase] é o pedido que repete a ação. */
class Habit(val kind: HabitKind, val label: String, val phrase: String) {
    val key = "$kind|${fold(label)}"
}

/** Um costume e as vezes em que apareceu, da mais nova para a mais antiga. */
class Learned(val habit: Habit, val times: List<LocalDateTime>)

/** Anota o que a pessoa abre, ouve e pede. Fica só neste celular e não vai para nenhum serviço. */
class Habits(private val context: Context) {
    fun record(habit: Habit, now: LocalDateTime = LocalDateTime.now()) = write {
        insertOrThrow("habits", null, ContentValues().apply {
            put("key", habit.key); put("kind", habit.kind.name); put("label", habit.label); put("phrase", habit.phrase); put("at", now.toString())
        })
        // o que é antigo deixa de contar
        delete("habits", "at < ? OR id NOT IN (SELECT id FROM habits ORDER BY id DESC LIMIT 2000)", arrayOf(now.minusDays(180).toString()))
        Unit
    }

    /** Do mais frequente para o menos. */
    fun all(): List<Learned> = Database(context).use { helper ->
        val rows = helper.readableDatabase.query("habits", arrayOf("kind", "label", "phrase", "at"), null, null, null, null, "at DESC").use { c ->
            buildList {
                while (c.moveToNext()) add(Habit(HabitKind.valueOf(c.getString(0)), c.getString(1), c.getString(2)) to LocalDateTime.parse(c.getString(3)))
            }
        }
        rows.groupBy { it.first.key }.values.map { group -> Learned(group.first().first, group.map { it.second }) }.sortedByDescending { it.times.size }
    }

    fun delete(habit: Habit) = write { delete("habits", "key = ?", arrayOf(habit.key)); Unit }

    fun clear() = write { delete("habits", null, null); Unit }

    /** O que mais combina com este momento. Só conta o que já aconteceu pelo menos duas vezes. */
    fun suggest(now: LocalDateTime, count: Int = 3, kind: HabitKind? = null): List<Habit> = all()
        .filter { it.times.size >= 2 && (kind == null || it.habit.kind == kind) }
        // com um tipo pedido, repetir o que acabou de tocar não é problema
        .filter { kind != null || Duration.between(it.times.first(), now).toMinutes() >= 10 }
        .sortedByDescending { score(it.times, now) }.take(count).map { it.habit }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context).use { it.writableDatabase.block() }

    companion object {
        /** Pesa mais o que é recente, na mesma hora e no mesmo tipo de dia. */
        fun score(times: List<LocalDateTime>, now: LocalDateTime): Double = times.sumOf { t ->
            val days = Duration.between(t, now).toHours().coerceAtLeast(0) / 24.0
            val gap = abs(t.toLocalTime().toSecondOfDay() - now.toLocalTime().toSecondOfDay()) / 3600.0
            val sameHour = if (min(gap, 24 - gap) <= 2) 4.0 else 1.0
            val sameDay = if ((t.dayOfWeek.value > 5) == (now.dayOfWeek.value > 5)) 1.5 else 1.0
            0.5.pow(days / 14) * sameHour * sameDay
        }
    }
}
