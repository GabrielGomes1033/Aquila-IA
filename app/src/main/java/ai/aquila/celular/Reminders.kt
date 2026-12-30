package ai.aquila.celular

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

data class Reminder(val id: Long, val text: String, val at: LocalDateTime, val days: Set<DayOfWeek>) {
    /** Passou da hora e continua na lista porque o aviso não pôde aparecer. */
    fun missed(now: LocalDateTime) = days.isEmpty() && at < now
}

class Reminders(context: Context) {
    private val context = context.applicationContext
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun add(text: String, at: LocalDateTime, days: Set<DayOfWeek>): Reminder {
        val id = write { insertOrThrow("reminders", null, values(text, at, days)) }
        return Reminder(id, text, at, days).also(::schedule)
    }

    fun all(): List<Reminder> = Database(context).use { helper ->
        helper.readableDatabase.query("reminders", null, null, null, null, null, "at").use { c ->
            buildList {
                while (c.moveToNext()) {
                    val days = c.getString(3).split(",").filter { it.isNotEmpty() }.map { DayOfWeek.of(it.toInt()) }.toSet()
                    add(Reminder(c.getLong(0), c.getString(1), LocalDateTime.parse(c.getString(2)), days))
                }
            }
        }
    }

    fun delete(id: Long) {
        alarms.cancel(pending(id))
        write { delete("reminders", "id = ?", arrayOf(id.toString())) }
    }

    fun rescheduleAll() = all().forEach(::schedule)

    fun canNotify(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Mostra o lembrete e prepara o próximo, se ele se repete. */
    fun fire(id: Long, now: LocalDateTime = LocalDateTime.now()) {
        val reminder = all().find { it.id == id } ?: return
        val shown = notify(reminder)
        if (reminder.days.isNotEmpty()) {
            // sem permissão de notificar, esta vez vira um item da lista, um só por lembrete
            if (!shown && all().none { it.text == reminder.text && it.missed(now) }) write { insertOrThrow("reminders", null, values(reminder.text, reminder.at, emptySet())) }
            val next = reminder.copy(at = nextOccurrence(reminder.at.toLocalTime(), reminder.days, now))
            write { update("reminders", values(next.text, next.at, next.days), "id = ?", arrayOf(id.toString())) }
            schedule(next)
        } else if (shown) {
            delete(id)
        } // sem permissão de notificar, ele continua na lista para não se perder
    }

    /** Com as notificações de volta, mostra o que ficou para trás. */
    fun showMissed(now: LocalDateTime = LocalDateTime.now()) {
        if (canNotify()) all().filter { it.missed(now) }.forEach { fire(it.id, now) }
    }

    fun clear() {
        all().forEach { delete(it.id) }
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    private fun notify(reminder: Reminder): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.inAppLanguage().getString(R.string.channel), NotificationManager.IMPORTANCE_HIGH),
        )
        if (!canNotify()) return false
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            reminder.id.toInt(),
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.primary))
                .setContentTitle(reminder.text)
                .setStyle(Notification.BigTextStyle().bigText(reminder.text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        return true
    }

    /** Sem a permissão do Android, o aviso pode atrasar alguns minutos. */
    fun onTime() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private fun schedule(reminder: Reminder) {
        val millis = reminder.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (onTime()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending(reminder.id))
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending(reminder.id))
        }
    }

    private fun pending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, id.toInt(),
        Intent(context, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun values(text: String, at: LocalDateTime, days: Set<DayOfWeek>) = ContentValues().apply {
        put("text", text)
        put("at", at.toString())
        put("days", days.map { it.value }.sorted().joinToString(","))
    }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context).use { it.writableDatabase.block() }

    private companion object { const val CHANNEL = "reminders" }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders(context).fire(intent.getLongExtra("id", -1))
}

/** O Android esquece os alarmes ao reiniciar e ao atualizar o aplicativo. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in ACTIONS) Reminders(context).rescheduleAll()
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
