package studio.aurelia.domain

import java.time.*
import java.util.UUID

enum class Category { Personal, Work, Study, Health, Home, Finance, Other }
// Keep persisted enum names compatible with existing Room rows and exports.
enum class Priority(val label:String) { Soft("Low"), Important("Important"), Urgent("Urgent") }
enum class Energy(val label: String) { Quick("Quick"), Normal("Normal"), Deep("Deep Focus") }
enum class Repeat { None, Daily, Weekdays, Weekly, Monthly, Custom }
enum class Alert(val label: String) {
    Off("Off"), At("At time"), Ten("10 min before"), Hour("1 hour before"), Morning("Morning of · 8 AM"), Evening("Evening before · 6 PM"), Custom("Custom · minutes before")
}
enum class Importance { Gentle, Important, Alarm }
enum class Shortcut { None, Link, Phone, Location, Document }
enum class Ambience { Silent, Rain, Library }
enum class TaskFilter(val label:String) {
    Inbox("Inbox"), Today("Today"), Upcoming("Upcoming"), Calendar("Calendar"), Later("Later"),
    Review("Weekly review"), Closeout("Daily closeout"), All("All"), Completed("Completed"), Wins("Small Wins"), Archived("Archived")
}

data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: Category = Category.Personal,
    val priority: Priority = Priority.Soft,
    val reminderAt: Long? = null,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val notes: String = "",
    val dueAt: Long? = reminderAt,
    val allDay: Boolean = false,
    val recurrence: Repeat = Repeat.None,
    val intervalDays: Int = 2,
    val monthDay: Int = 0,
    val alert: Alert = if (reminderAt == null) Alert.Off else Alert.At,
    val energy: Energy = Energy.Normal,
    val steps: String = "",
    val inbox: Boolean = false,
    val archived: Boolean = false,
    val completedAt: Long? = null,
    val focusedMinutes: Int = 0,
    val creditedSession: Long? = null,
    val pinnedDay: Long? = null,
    val habit: Boolean = false,
    val deliveredAt: Long? = null,
    val estimate: Int = 15,
    val leadMinutes: Int = 30,
    val importance: Importance = Importance.Gentle,
    val shortcut: Shortcut = Shortcut.None,
    val destination: String = "",
    val seriesId: String? = null,
    val lastCompletion: Long? = null
)

fun Long.local() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
fun LocalDate.at(time: LocalTime) = atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun Task.active() = !done && !archived
fun Task.overdue(now: Long) = active() && dueAt != null &&
    if (allDay) dueAt.local().toLocalDate() < now.local().toLocalDate() else dueAt < now

fun Alert.timestamp(due: Long?, custom:Int = 30): Long? {
    if (due == null) return null
    val date = due.local().toLocalDate()
    return when (this) {
        Alert.Off -> null
        Alert.At -> due
        Alert.Ten -> due - 600_000
        Alert.Hour -> due - 3_600_000
        Alert.Morning -> date.at(LocalTime.of(8, 0))
        Alert.Evening -> date.minusDays(1).at(LocalTime.of(18, 0))
        Alert.Custom -> due-custom.coerceIn(1,10080)*60_000L
    }
}

fun Task.following(due: Long): Long {
    val current = due.local()
    val next = when (recurrence) {
        Repeat.None -> return due
        Repeat.Daily -> current.plusDays(1)
        Repeat.Weekdays -> generateSequence(current.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek.value <= 5 }
        Repeat.Weekly -> current.plusWeeks(1)
        Repeat.Monthly -> current.plusMonths(1).let {
            it.withDayOfMonth(monthAnchor().coerceAtMost(it.toLocalDate().lengthOfMonth()))
        }
        Repeat.Custom -> current.plusDays(intervalDays.coerceIn(1,365).toLong())
    }
    return next.toInstant().toEpochMilli()
}

private fun Task.monthAnchor() = monthDay.takeIf { it in 1..31 } ?: dueAt?.local()?.dayOfMonth ?: 1

fun Task.nextDue(after: Long, advance: Boolean = false): Long? {
    val first = dueAt ?: return null
    if (recurrence == Repeat.None) return first
    val initial = first.local()
    val day = initial.toLocalDate()
    val target = after.local().toLocalDate()
    if (!advance && (first >= after || allDay && target == day)) return first
    // Jump to the target calendar period. Calendar grids also project long-running series.
    val distance = (target.toEpochDay() - day.toEpochDay()).coerceAtLeast(0)
    val minAdvance = if (advance) 1L else 0L
    val projected = when (recurrence) {
        Repeat.Monthly -> {
            val months = java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(day), YearMonth.from(target))
            val month = YearMonth.from(day).plusMonths(months.coerceAtLeast(minAdvance))
            month.atDay(monthAnchor().coerceAtMost(month.lengthOfMonth()))
        }
        Repeat.Weekdays -> {
            val next = day.plusDays(distance.coerceAtLeast(minAdvance))
            if (next != day && next.dayOfWeek.value > 5) next.plusDays(8L - next.dayOfWeek.value) else next
        }
        else -> {
            val interval = when (recurrence) {
                Repeat.Weekly -> 7L
                Repeat.Custom -> intervalDays.coerceIn(1,365).toLong()
                else -> 1L
            }
            day.plusDays(((distance + interval - 1) / interval).coerceAtLeast(minAdvance) * interval)
        }
    }
    val candidate = if (projected == day) first else projected.at(initial.toLocalTime())
    return if (candidate >= after || allDay && projected == target) candidate else following(candidate)
}

fun Task.nextAlert(after: Long): Long? {
    if (recurrence == Repeat.None || alert == Alert.Off) return null
    // A morning reminder can fall after an early due time, on the same calendar day.
    val start = if (alert == Alert.Morning) after.local().toLocalDate().at(LocalTime.MIDNIGHT) else after
    var due = nextDue(start) ?: return null
    while (true) {
        val at = alert.timestamp(due,leadMinutes) ?: return null
        if (at > after) return at
        due = following(due)
    }
}

/** Keep today's undelivered job intact if Doze, a reboot or an update delayed it. */
fun Task.pendingReminder(now: Long, enabledSince: Long): Long? {
    if (!active()) return null
    val at = reminderAt ?: return nextAlert(now)
    if (at > now && at != deliveredAt) return at
    val cutoff = maxOf(enabledSince, createdAt, now - 24 * 60 * 60_000L)
    if (at >= cutoff && at != deliveredAt) return at
    return nextAlert(now)
}

fun Task.reminderOn(date: LocalDate): Long? {
    if (!active()) return null
    val start = date.at(LocalTime.MIDNIGHT)
    val actual = reminderAt ?: return nextAlert(start-1)?.takeIf {it.local().toLocalDate()==date}
    val candidate = if (actual >= start) actual else nextAlert(start - 1) ?: return null
    return candidate.takeIf { it.local().toLocalDate() == date }
}

fun Task.occurrenceOn(date: LocalDate): Long? =
    nextDue(date.at(LocalTime.MIDNIGHT))?.takeIf { it.local().toLocalDate() == date }

/** A lead-time alert may belong to an occurrence on another day, even another week. */
fun Task.dueForReminderOn(date: LocalDate): Long? {
    val at=reminderOn(date) ?: return null
    if (recurrence==Repeat.None || alert==Alert.Off) return dueAt
    val day=when(alert) {
        Alert.Evening -> date.plusDays(1)
        Alert.Ten -> (at+600_000).local().toLocalDate()
        Alert.Hour -> (at+3_600_000).local().toLocalDate()
        Alert.Custom -> (at+leadMinutes.coerceIn(1,10080)*60_000L).local().toLocalDate()
        else -> date
    }
    // A manual snooze stays attached to the current occurrence.
    return occurrenceOn(day)?.takeIf { alert.timestamp(it,leadMinutes)==at } ?: dueAt
}

fun Task.afterCompletion(now: Long): Task {
    if (recurrence == Repeat.None || dueAt == null) return copy(done=true, completedAt=now,lastCompletion=now)
    val next = nextDue(now, advance=true)
    val reminder = alert.timestamp(next,leadMinutes)
    return copy(dueAt=next, reminderAt=if (reminder!=null && reminder<=now) copy(dueAt=next).nextAlert(now) else reminder,
        deliveredAt=null,pinnedDay=null,lastCompletion=now,creditedSession=null,
        focusedMinutes=0, steps=steps.lines().joinToString("\n") { it.removePrefix("✓ ") })
}

fun snoozeAt(action:String, now: Long):Long? = when(action) {
    "Snooze 10 min" -> now+600_000
    "Snooze 1 hour" -> now+3_600_000
    "Tomorrow" -> now.local().plusDays(1).toInstant().toEpochMilli()
    else -> null
}

fun Task.reschedule(day:LocalDate, now:Long=System.currentTimeMillis()):Task {
    val oldTime=dueAt?.local()?.toLocalTime() ?: LocalTime.of(9,0)
    val due=if(day==now.local().toLocalDate() && day.at(oldTime)<now && !allDay)
        minOf(now+3600_000,day.at(LocalTime.of(23,59))) else day.at(oldTime)
    val moved = copy(dueAt=due,inbox=false,deliveredAt=null,monthDay=day.dayOfMonth)
    val alertAt = alert.timestamp(due,leadMinutes)
    return moved.copy(reminderAt=if (alertAt!=null && alertAt<=now) moved.nextAlert(now) else alertAt)
}

fun List<Task>.ranked(now: Long): List<Task> {
    val day = now.local().toLocalDate()
    return filter(Task::active).sortedWith(
        compareByDescending<Task> { it.pinnedDay == day.toEpochDay() }
            .thenByDescending { it.dueAt?.local()?.toLocalDate()?.let { d -> d <= day } == true }
            .thenByDescending { it.priority }
            .thenBy { it.dueAt ?: Long.MAX_VALUE }
            .thenByDescending { it.createdAt }
    )
}

fun List<Task>.today(now: Long): List<Task> {
    val date = now.local().toLocalDate()
    return ranked(now).filter { it.pinnedDay == date.toEpochDay() || (it.dueAt != null && it.dueAt.local().toLocalDate() <= date) }.take(3)
}

fun demoTasks(): List<Task> {
    val now = System.currentTimeMillis()
    fun time(hour: Int, minute: Int) = LocalDate.now().atTime(hour, minute)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return listOf(
        Task(title="Pay electricity bill", category=Category.Finance, priority=Priority.Important, reminderAt=time(17,30), createdAt=now),
        Task(title="Submit assignment", category=Category.Study, reminderAt=time(18,0), createdAt=now-1),
        Task(title="Call family", reminderAt=time(19,30), createdAt=now-2),
        Task(title="Buy groceries", category=Category.Home, createdAt=now-3, inbox=true),
        Task(title="Plan weekly review",category=Category.Work, createdAt=now-4,dueAt=LocalDate.now().plusDays(3).at(LocalTime.of(11,0))),
        Task(title="25-minute focus session", category=Category.Other, createdAt=now-5, estimate=25, dueAt=LocalDate.now().plusDays(1).at(LocalTime.of(9,0)))
    )
}

data class TaskTemplate(val name:String,val category:Category,val minutes:Int,val steps:String)
val templates=listOf(
    TaskTemplate("Morning routine",Category.Personal,15,"Drink water\nReview today’s plan\nChoose a first task"),
    TaskTemplate("Grocery list",Category.Home,30,"Check the fridge\nList essentials\nBring bags"),
    TaskTemplate("Study session",Category.Study,30,"Choose a topic\nReview notes\nSummarize key points"),
    TaskTemplate("Weekly review",Category.Personal,15,"Review completed work\nPlan loose ends\nChoose next week’s first task"),
    TaskTemplate("Pay a bill",Category.Finance,5,"Check amount and date\nMake payment\nSave receipt"),
    TaskTemplate("Workout",Category.Health,30,"Warm up\nExercise\nCool down")
)

/** A newly chosen time denotes its next local occurrence, including across DST changes. */
fun nextReminder(time: LocalTime): Long {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone).atTime(time).atZone(zone)
    val instant = if (today.toInstant().toEpochMilli() > System.currentTimeMillis()) today else today.plusDays(1)
    return instant.toInstant().toEpochMilli()
}

val intendedUses = listOf("Work","Study","Personal","Everything")

data class Settings(
    val clock24: Boolean = false,
    val depth: Boolean = true,
    val warm: Boolean = true,
    val reminders: Boolean = false,
    val plate: String = "renaissance",
    val favorites: Set<String> = emptySet(),
    val use: String = "",
    val details: Boolean = false,
    val capture: Boolean = false,
    val nano: Boolean = false,
    val intention: String = "",
    val focusEnabled: Boolean = true,
    val gatesEnabled: Boolean = false,
    val look:Appearance=Appearance(),
    val downloads:Set<String> = emptySet(),
    val remindersSince:Long=0L,
    val intentionDay:Long?=null
) {
    val captureCategory get() = Category.entries.find { it.name==use } ?: Category.Personal
}

data class FocusSession(
    val minutes: Int = 25,
    val taskId: String? = null,
    val subject: String = "",
    val ambience: Ambience = Ambience.Silent,
    val deadline: Long? = null,
    val pausedMillis: Long? = null,
    val breakMinutes: Int = 5,
    val resting: Boolean = false,
    val intention:String = "",
    val taskDue:Long? = null,
    val gateApp:String? = null
) {
    val started get() = deadline != null || pausedMillis != null
    val durationMillis get() = (if (resting) breakMinutes else minutes) * 60_000L
    fun remaining(now: Long) = (deadline?.minus(now) ?: pausedMillis ?: durationMillis).coerceAtLeast(0L)
}

data class Entry(
    val key:String=UUID.randomUUID().toString(),
    val kind:String, val stamp:Long=System.currentTimeMillis(), val subject:String="",
    val detail:String="", val minutes:Int=0
)
