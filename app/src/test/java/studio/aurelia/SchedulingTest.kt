package studio.aurelia

import org.junit.Assert.*
import org.junit.Test
import studio.aurelia.domain.*
import studio.aurelia.reminders.*
import java.time.*
import java.util.TimeZone

class SchedulingTest {
    private val friday=LocalDate.of(2026,1,30)
    private val time=LocalTime.of(10,30)
    private val at=friday.at(time)

    @Test fun nextOccurrenceUsesCalendarDaysAndSkipsWeekends() {
        val task=Task(title="Call",reminderAt=at,recurrence=Repeat.Weekdays)
        assertEquals(friday.plusDays(3).at(time),task.following(at))
        assertEquals(friday.plusDays(1).at(time),task.copy(recurrence=Repeat.Daily).following(at))
        assertEquals(friday.plusWeeks(1).at(time),task.copy(recurrence=Repeat.Weekly).following(at))
        assertEquals(friday.plusDays(9).at(time),task.copy(recurrence=Repeat.Custom,intervalDays=9).following(at))
    }
    @Test fun monthlyClampsFebruaryThenReturnsToAnchor() {
        val first=friday.plusDays(1).at(time)
        val task=Task(title="Pay",reminderAt=first,recurrence=Repeat.Monthly,monthDay=31)
        val second=task.following(first)
        assertEquals(28,second.local().dayOfMonth)
        assertEquals(31,task.following(second).local().dayOfMonth)
    }
    @Test fun reminderOffsetsAndCustomLeadAreSeparateFromDueTime() {
        assertNull(Alert.Off.timestamp(at))
        assertEquals(at,Alert.At.timestamp(at))
        assertEquals(at-600_000,Alert.Ten.timestamp(at))
        assertEquals(at-3_600_000,Alert.Hour.timestamp(at))
        assertEquals(at-42*60_000,Alert.Custom.timestamp(at,42))
        assertEquals(friday.at(LocalTime.of(8,0)),Alert.Morning.timestamp(at))
        assertEquals(friday.minusDays(1).at(LocalTime.of(18,0)),Alert.Evening.timestamp(at))
        val repeating=Task(title="Class",dueAt=at,recurrence=Repeat.Weekly,alert=Alert.Hour)
        assertEquals(friday.plusDays(7).at(time.minusHours(1)),repeating.nextAlert(at))
        assertNull(repeating.copy(alert=Alert.Off).nextAlert(at))
    }
    @Test fun snoozeTomorrowUsesLocalTimeAcrossDaylightSaving() {
        val original=TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val noon=LocalDate.of(2026,3,7).at(LocalTime.NOON)
            assertEquals(noon+23*3_600_000L,snoozeAt("Tomorrow",noon))
            assertEquals(noon+600_000,snoozeAt("Snooze 10 min",noon))
            assertEquals(noon+3_600_000,snoozeAt("Snooze 1 hour",noon))
            assertNull(snoozeAt("Delete",noon))
        } finally { TimeZone.setDefault(original) }
    }
    @Test fun recurrenceDoesNotCarryCompletedStepsOrFocusIntoNextTask() {
        val task=Task(title="Routine",steps="✓ Walk\nRead",reminderAt=at,recurrence=Repeat.Daily,focusedMinutes=20)
        val next=task.afterCompletion(at)
        assertTrue(next.active())
        assertEquals("Walk\nRead",next.steps)
        assertEquals(0,next.focusedMinutes)
        assertEquals(friday.plusDays(1).at(time),next.dueAt)
    }
    @Test fun rankingIsBoundedAndHonorsIntentionalChoices() {
        val tasks=List(6) {Task(title="Task $it",dueAt=at)}
        val pin=Task(title="Next",pinnedDay=friday.toEpochDay())
        val ranked=(tasks+pin+pin.copy(done=true)+pin.copy(archived=true)).today(at)
        assertEquals(3,ranked.size)
        assertEquals(pin,ranked.first())
        assertTrue(ranked.all(Task::active))
    }
    @Test fun habitsAlwaysUseTheQuietChannel() {
        val alarm=Task(title="Appointment",importance=Importance.Alarm)
        assertEquals(ALARM_CHANNEL,channelFor(alarm))
        assertEquals("habits",channelFor(alarm.copy(habit=true)))
        assertEquals(IMPORTANT_CHANNEL,channelFor(alarm.copy(importance=Importance.Important)))
    }
    @Test fun delayedAlertsSurviveReconciliationWithoutReplayingOldOnes() {
        val task=Task(title="Time",reminderAt=at,createdAt=at-100_000,recurrence=Repeat.Daily)
        val now=at+60_000L
        val tomorrow=friday.plusDays(1).at(time)
        assertEquals(at,task.pendingReminder(now,at-20_000))
        assertEquals(tomorrow,task.pendingReminder(now,at+20_000))
        assertEquals(tomorrow,task.copy(deliveredAt=at).pendingReminder(now,at-1))
        assertNull(task.copy(recurrence=Repeat.None,deliveredAt=at).pendingReminder(now,0))
        assertNull(task.copy(archived=true).pendingReminder(now,0))
        assertNull(task.copy(done=true).pendingReminder(now,0))
        assertNull(task.copy(recurrence=Repeat.None).pendingReminder(at+25*3_600_000,0))
    }
    @Test fun calendarProjectsRepeatAndPreviousEveningIndependently() {
        val task=Task(title="Lecture",dueAt=at,alert=Alert.Evening,reminderAt=Alert.Evening.timestamp(at),recurrence=Repeat.Weekly)
        assertEquals(at,task.occurrenceOn(friday))
        assertNull(task.reminderOn(friday))
        assertEquals(friday.plusDays(6).at(LocalTime.of(18,0)),task.reminderOn(friday.plusDays(6)))
        assertEquals(friday.plusWeeks(1).at(time),task.dueForReminderOn(friday.plusDays(6)))
        assertEquals(friday.plusWeeks(1).at(time),task.occurrenceOn(friday.plusWeeks(1)))
        assertNull(task.occurrenceOn(friday.plusDays(1)))
        val early=task.copy(dueAt=friday.at(LocalTime.of(6,0)),alert=Alert.Morning)
        assertEquals(friday.at(LocalTime.of(8,0)),early.nextAlert(friday.at(LocalTime.of(7,0))))
    }

    @Test fun calendarJumpsAgreeWithSteppingThroughRecurrences() {
        for (pattern in Repeat.entries.filter { it!=Repeat.None }) {
            val task=Task(title="Routine",dueAt=at,recurrence=pattern,intervalDays=13,monthDay=30)
            var occurrence=at
            for (offset in 0L..800L) {
                val start=friday.plusDays(offset).at(LocalTime.MIDNIGHT)
                while (occurrence<start) occurrence=task.following(occurrence)
                assertEquals("$pattern at day $offset",occurrence,task.nextDue(start))
                assertEquals("$pattern at its own deadline",occurrence,task.nextDue(occurrence))
                assertEquals(task.following(occurrence),task.nextDue(occurrence+1))
                assertEquals(occurrence,task.copy(allDay=true).nextDue(occurrence+1))
            }
        }
    }

    @Test fun oldSeriesAndAllDayTasksProjectByLocalDate() {
        val date=LocalDate.of(2060,2,29)
        val later=date.at(LocalTime.NOON)
        val task=Task(title="Long running",dueAt=at,recurrence=Repeat.Daily,allDay=true)
        assertEquals(date.at(time),task.nextDue(later))
        assertEquals(date.plusDays(1).at(time),task.copy(allDay=false).nextDue(later))
        assertEquals(friday.plusDays(1).at(time),task.nextDue(at-1,advance=true))
        val monthly=task.copy(dueAt=friday.plusDays(1).at(time),recurrence=Repeat.Monthly)
        assertEquals(date.at(time),monthly.occurrenceOn(date))
        assertEquals(date.plusMonths(1).withDayOfMonth(31).at(time),monthly.following(date.at(time)))
    }

    @Test fun movingATaskDoesNotInventAnAlertInThePast() {
        val task=Task(title="Morning alert",dueAt=at,alert=Alert.Morning)
        val today=friday.plusDays(3)
        val afternoon=today.at(LocalTime.of(14,0))
        val single=task.reschedule(today,afternoon)
        assertNull(single.reminderAt)
        assertTrue(single.dueAt!!>afternoon)
        val series=task.copy(recurrence=Repeat.Daily).reschedule(today,afternoon)
        assertEquals(today.plusDays(1).at(LocalTime.of(8,0)),series.reminderAt)
    }

    @Test fun seedAndThemeCatalogAreStableAndLocal() {
        val tasks=demoTasks()
        assertEquals(listOf("Pay electricity bill","Submit assignment","Call family","Buy groceries",
            "Plan weekly review","25-minute focus session"), tasks.map {it.title})
        assertEquals(7, Category.entries.size)
        assertEquals(listOf("Quiet Luxury","Monsoon Room","Sunday Morning","Midnight Library","Celestial Atlas"),
            Theme.entries.map {it.title})
        assertEquals(collection.size,collection.map {it.id}.distinct().size)
        assertTrue(Theme.entries.all { theme->collection.any {it.id==theme.artwork} })
        assertEquals(collection.toSet(),collection.indices.map { dailyPlate(friday.plusDays(it.toLong())) }.toSet())
        assertEquals(listOf("atlas","dawn","sunday","train","atlas"),listOf(4,5,12,17,21).map {rotatedPlate(it).id})
        listOf("Dark","Minimal","Art","Warm","Nature","Cinematic").forEach {tag->assertTrue(collection.any { it.matches(tag) })}
    }
}
