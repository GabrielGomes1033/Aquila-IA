package ai.aquila.celular

import android.annotation.TargetApi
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
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Reminder(val id: Long, val text: String, val at: LocalDateTime, val days: Set<DayOfWeek>) {
    /** Passou da hora e continua na lista porque o aviso não pôde aparecer. */
    fun missed(now: LocalDateTime) = days.isEmpty() && at < now
}

/** Lembretes de um perfil. Eles avisam mesmo quando outra pessoa está usando a AQUILA. */
class Reminders(context: Context, private val user: Int = Profiles.active(context)) {
    private val context = context.applicationContext
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun add(text: String, at: LocalDateTime, days: Set<DayOfWeek>): Reminder {
        val id = write { insertOrThrow("reminders", null, values(text, at, days)) }
        return Reminder(id, text, at, days).also(::schedule)
    }

    fun all(): List<Reminder> = Database(context, user).use { helper ->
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

    /** Só a próxima vez não avisa: o que se repete já fica marcado para a seguinte. */
    fun skip(reminder: Reminder): Reminder {
        val next = reminder.copy(at = nextOccurrence(reminder.at.toLocalTime(), reminder.days, reminder.at))
        write { update("reminders", values(next.text, next.at, next.days), "id = ?", arrayOf(next.id.toString())) }
        return next.also(::schedule)
    }

    /** Fecha o aviso deste lembrete, se ele ainda está na tela. */
    fun dismiss(text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { n -> n.id / RANGE == user - 1 && listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).any { n.notification.extras.getCharSequence(it)?.toString() == text } }.forEach { manager.cancel(it.id) }
    }

    /** O botão "Adiar" do aviso. O que se repete não muda: é um aviso a mais, só desta vez. */
    fun snooze(text: String, now: LocalDateTime = LocalDateTime.now()) = add(text, now.plusMinutes(SNOOZE_MINUTES), emptySet())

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
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.id / RANGE == user - 1 }.forEach { manager.cancel(it.id) }
    }

    private fun notify(reminder: Reminder): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.inAppLanguage().getString(R.string.channel), NotificationManager.IMPORTANCE_HIGH),
        )
        if (!canNotify()) return false
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            code(reminder.id),
            Notification.Builder(context, CHANNEL)
                // num celular dividido, diz de quem é
                .setSubText(Profiles(context).all().takeIf { it.size > 1 }?.find { it.id == user }?.name)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.primary))
                .apply {
                    // o título tem uma linha só: um texto comprido vai para o corpo, que mostra tudo
                    if (reminder.text.length <= TITLE_LENGTH) setContentTitle(reminder.text)
                    else setContentTitle(context.inAppLanguage().getString(R.string.reminder_title)).setContentText(reminder.text).setStyle(Notification.BigTextStyle().bigText(reminder.text))
                }
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(button(R.string.reminder_done, DONE, reminder))
                .addAction(button(R.string.reminder_snooze, SNOOZE, reminder))
                .build(),
        )
        return true
    }

    /** O lembrete de uma vez só já saiu do banco quando o aviso aparece: o botão leva o texto. */
    private fun button(label: Int, action: String, reminder: Reminder) = Notification.Action.Builder(
        null, context.inAppLanguage().getString(label),
        PendingIntent.getBroadcast(
            context, code(reminder.id),
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra("user", user).putExtra("text", reminder.text).putExtra("shown", code(reminder.id)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ),
    ).build()

    /** Sem a permissão do Android, o aviso pode atrasar até uma hora. */
    fun onTime() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** A tela do Android que dá essa permissão. */
    @TargetApi(31)
    fun onTimeSettings() = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))

    private fun schedule(reminder: Reminder) {
        val millis = reminder.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (onTime()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending(reminder.id))
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending(reminder.id))
        }
    }

    private fun pending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, code(id),
        Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("user", user),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Cada perfil tem a sua faixa de números; a do perfil 1 é a das versões anteriores. */
    private fun code(id: Long) = ((user - 1) * RANGE + id % RANGE).toInt()

    private fun values(text: String, at: LocalDateTime, days: Set<DayOfWeek>) = ContentValues().apply {
        put("text", text)
        put("at", at.toString())
        put("days", days.map { it.value }.sorted().joinToString(","))
    }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context, user).use { it.writableDatabase.block() }

    companion object {
        private const val CHANNEL = "reminders"
        private const val RANGE = 1_000_000
        private const val SNOOZE_MINUTES = 10L
        private const val TITLE_LENGTH = 30
        const val DONE = "ai.aquila.celular.DONE"
        const val SNOOZE = "ai.aquila.celular.SNOOZE"

        /** De todos os perfis. Um que já passou da hora avisa em seguida. */
        fun rescheduleEveryone(context: Context) = Profiles(context).all().map { it.id }.ifEmpty { listOf(1) }.forEach { Reminders(context, it).rescheduleAll() }

        /** "A cada 8 horas" são três horários guardados à parte, mas para a pessoa é um lembrete só. */
        fun together(all: List<Reminder>): List<List<Reminder>> = all.groupBy { if (it.days.isEmpty()) it.id else it.text to it.days }.values.toList()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = Reminders(context, intent.getIntExtra("user", 1))
        if (intent.action != Reminders.DONE && intent.action != Reminders.SNOOZE) return reminders.fire(intent.getLongExtra("id", -1))
        // tocar em um botão não fecha o aviso sozinho
        context.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("shown", -1))
        if (intent.action == Reminders.DONE) return
        val at = reminders.snooze(intent.getStringExtra("text") ?: return).at
        Toast.makeText(context, context.inAppLanguage().getString(R.string.reminder_snoozed, at.format(DateTimeFormatter.ofPattern("HH:mm"))), Toast.LENGTH_LONG).show()
    }
}

/** O Android esquece os alarmes ao reiniciar e ao atualizar o aplicativo. Depois de "Forçar parada", quem remarca é a [MainActivity]. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        Reminders.rescheduleEveryone(context)
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
