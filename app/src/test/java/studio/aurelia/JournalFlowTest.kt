package studio.aurelia

import android.appwidget.AppWidgetManager
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.Manifest
import androidx.lifecycle.ViewModelProvider
import studio.aurelia.ui.JournalViewModel
import android.widget.TextClock
import android.widget.TextView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import studio.aurelia.domain.*
import studio.aurelia.reminders.ALARM_CHANNEL
import studio.aurelia.reminders.REMINDER_CHANNEL
import studio.aurelia.reminders.notificationAccess
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import studio.aurelia.widget.GlanceWidget

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h830dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JournalFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private fun background(block:suspend ()->Unit) {
        val job=CoroutineScope(Dispatchers.IO).async {block()}
        try {
            ui.waitUntil(20_000) {ui.waitForIdle(); job.isCompleted}
            runBlocking {job.await()}
        } finally {job.cancel()}
    }
    @Before fun enter() {
        ui.waitUntil(15_000) {
            ui.onAllNodesWithText("Continue").fetchSemanticsNodes().isNotEmpty() ||
                ui.onAllNodesWithText("Add a thought…").fetchSemanticsNodes().isNotEmpty()
        }
        if(ui.onAllNodesWithText("Continue").fetchSemanticsNodes().isNotEmpty())
            ui.onNodeWithText("Continue").performScrollTo().performClick()
        awaitText("Add a thought…")
    }

    private fun awaitText(text: String) {
        try {
            ui.waitUntil(15_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: ComposeTimeoutException) {
            val state=ViewModelProvider(ui.activity)[JournalViewModel::class.java].state.value
            throw AssertionError("Missing '$text', model: ${state?.tasks?.map { it.title to it.done }}\n${ui.onAllNodes(isRoot())[0].printToString()}", e)
        }
    }

    @Test fun taskSurvivesRecreationAndCanBeCompletedFromGlance() {
        ui.onNodeWithText("Tasks").performClick()
        ui.onNodeWithContentDescription("Add task").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("Return book")
        ui.onNodeWithText("Save").performScrollTo().performClick()
        awaitText("Return book")
        ui.activityRule.scenario.recreate()
        awaitText("Return book")
        ui.onNodeWithContentDescription("Return book").performScrollTo().performClick()
        ui.onNode(hasText("Inbox") and hasClickAction()).performClick()
        ui.onNodeWithText("Completed").performClick()
        awaitText("Return book")
        ui.onNodeWithText("Pay electricity bill").assertDoesNotExist()
    }

    @Test fun wallpaperConfirmationCanBeCancelledAndFocusRestoresItsTask() {
        val model=ViewModelProvider(ui.activity)[JournalViewModel::class.java]
        model.save(Task(title="Prepare outline"),true)
        ui.onNodeWithText("Wallpapers").performClick()
        ui.onNodeWithText("Dutch Still Life").performScrollTo().performClick()
        ui.onNodeWithText("Use wallpaper").performScrollTo().performClick()
        ui.onNodeWithText("Apply to home screen?").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Focus").performClick()
        ui.onNodeWithText("Choose a task").performScrollTo().performClick()
        awaitText("Prepare outline")
        ui.onNodeWithText("Prepare outline").performScrollTo().performClick()
        ui.onNodeWithText("Start focus").performScrollTo().performClick()
        awaitText("Pause focus")
        ui.activityRule.scenario.recreate()
        awaitText("Pause focus")
        ui.onNodeWithText("Prepare outline").assertExists()
        ui.onNodeWithText("Pause focus").performClick()
        awaitText("Resume focus")
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Privacy & Data").performClick()
        ui.onNodeWithText("Reset all local data").performScrollTo().performClick()
        ui.onNodeWithText("Reset all data").performClick()
        awaitText("Continue")
        ui.onNodeWithText("Continue").performScrollTo().performClick()
        awaitText("Your day is clear.")
    }

    @Test fun widgetCompletionUpdatesRoomAndCancelsTheScheduledReminder() {
        val context = ui.activity.application
        val model=ViewModelProvider(ui.activity)[JournalViewModel::class.java]
        org.junit.Assert.assertSame(context.journal,model.getApplication<Aurelia>().journal)
        val task = Task(title = "Widget reminder", reminderAt = System.currentTimeMillis() + 3_600_000,
            priority=Priority.Urgent,pinnedDay=java.time.LocalDate.now().toEpochDay())
        val work = WorkManager.getInstance(context)
        val host = shadowOf(AppWidgetManager.getInstance(context))
        val widget = ui.runOnUiThread { host.createWidget(GlanceWidget::class.java, R.layout.glance_widget) }
        background {
            context.journal.clock24(true)
            context.journal.enableReminders(true)
        }
        model.save(task,true)
        awaitText(task.title)
        ui.waitUntil(15_000) {ui.waitForIdle(); host.getViewFor(widget).findViewById<TextView>(R.id.title1).text.toString()==task.title}
        val view = host.getViewFor(widget)
        assertEquals(task.title, view.findViewById<TextView>(R.id.title1).text.toString())
        assertEquals("HH:mm", view.findViewById<TextClock>(R.id.clock).format12Hour)
        val workId = work.getWorkInfosByTag("task-${task.id}").get().single().id
        assertEquals(WorkInfo.State.ENQUEUED, work.getWorkInfoById(workId).get()?.state)
        ui.runOnUiThread { view.findViewById<TextView>(R.id.check1).performClick() }
        ui.waitUntil(15_000) {
            ui.waitForIdle()
            work.getWorkInfoById(workId).get()?.state == WorkInfo.State.CANCELLED
        }
        background {assertEquals(true,context.journal.tasks.first().first {it.id==task.id}.done)}
        ui.onNodeWithText("Tasks").performClick()
        ui.onNode(hasText("Inbox") and hasClickAction()).performClick()
        ui.onNodeWithText("Completed").performClick()
        awaitText(task.title)
    }

    @Test fun notificationRequiresACurrentTokenAndUndoRestoresRecurringTask() {
        val context=ui.activity.applicationContext
        val at=System.currentTimeMillis()-100
        val item=Task(title="Sensitive appointment",reminderAt=at,recurrence=Repeat.Daily)
        val repo=context.journal
        shadowOf(ui.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        background {
            repo.enableReminders(true)
            repo.privacy(false)
            repo.save(item.copy(reminderAt=at+3_600_000,dueAt=at+3_600_000),true)
            val trigger=at+3_600_000
            assertEquals(false,repo.deliver(item.id,trigger,trigger-1))
            repo.deliver(item.id,trigger,trigger)
            val notifications=context.getSystemService(NotificationManager::class.java)
            val notice=notifications.activeNotifications.first {it.tag==item.id}.notification
            assertEquals("Aurelia reminder",notice.extras.getString(Notification.EXTRA_TITLE))
            assertEquals(Notification.VISIBILITY_PRIVATE,notice.visibility)
            assertEquals("Aurelia reminder",notice.publicVersion.extras.getString(Notification.EXTRA_TITLE))
            repo.deliver(item.id,trigger,trigger+1)
            assertEquals(1,notifications.activeNotifications.count {it.tag==item.id})
            repo.notificationAction(item.id,at,"Complete")
            assertEquals(null,repo.tasks.first().first {it.id==item.id}.lastCompletion)
            repo.notificationAction(item.id,trigger,"Complete")
            val advanced=repo.tasks.first().first {it.id==item.id}
            assertEquals(true,advanced.dueAt!! > trigger)
            repo.undo(item.id,requireNotNull(advanced.lastCompletion))
            assertEquals(trigger,repo.tasks.first().first {it.id==item.id}.dueAt)
            assertEquals(false,repo.tasks.first().any {it.seriesId==item.id})
            repo.delete(item.id)
        }
    }

    @Test fun undoNeverOverwritesLaterEditsOrAnotherCompletion() {
        val repo=ui.activity.application.journal
        val item=Task(title="Morning call",recurrence=Repeat.Daily,dueAt=System.currentTimeMillis()+60_000)
        background {
            repo.save(item,true)
            val stamp=requireNotNull(repo.complete(item.id,true,item.dueAt))
            assertEquals(null,repo.complete(item.id,true,item.dueAt))
            val next=repo.tasks.first().first {it.id==item.id}
            repo.save(next.copy(title="Afternoon call"),false)
            repo.undo(item.id,stamp)
            assertEquals("Afternoon call",repo.tasks.first().first {it.id==item.id}.title)
            assertEquals(1,repo.tasks.first().count {it.seriesId==item.id})
        }
    }

    @Test fun notificationSnoozesReplaceTheOldJobAndNeverDeleteTasks() {
        val context=ui.activity.application
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val repo=context.journal
        background {
            repo.enableReminders(true)
            val origin=System.currentTimeMillis()
            for ((i,action) in listOf("Snooze 10 min","Snooze 1 hour","Tomorrow").withIndex()) {
                val at=origin+3_000+i
                val item=Task(title="Test $i",reminderAt=at)
                repo.save(item,true)
                repo.deliver(item.id,at,at)
                repo.notificationAction(item.id,at,"Delete")
                assertEquals(at,repo.tasks.first().single {it.id==item.id}.reminderAt)
                repo.notificationAction(item.id,at,action)
                repo.notificationAction(item.id,at,"Complete")
                val snoozed=repo.tasks.first().single {it.id==item.id}
                assertEquals(false,snoozed.done)
                assertEquals(null,snoozed.deliveredAt)
                assertEquals(at,snoozed.dueAt)
                org.junit.Assert.assertTrue(snoozed.reminderAt!!>at)
                assertEquals(1,WorkManager.getInstance(context).getWorkInfosByTag("task-${item.id}").get().count { !it.state.isFinished })
            }
        }
    }

    @Test fun finishedFocusIsCreditedExactlyOnceEvenAcrossRestoreAndReflection() {
        val repo=ui.activity.application.journal
        val item=Task(title="Make a plan")
        background {
            repo.save(item,true)
            repo.prefs.selectTask(item)
            repo.prefs.duration(20)
            repo.prefs.breakDuration(8)
            repo.prefs.start(listOf(item),System.currentTimeMillis()-21*60_000L)
            repo.creditFocus()
            repo.reconcile()
            repo.reflect("Finished",true)
            repo.creditFocus()
            val task=repo.tasks.first().single {it.id==item.id}
            assertEquals(20,task.focusedMinutes)
            assertEquals(true,task.done)
            val session=repo.history.first().single {it.kind=="Focus"}
            assertEquals(20,session.minutes)
            assertEquals("Finished",session.detail)
            val rest=repo.prefs.focus.first()
            assertEquals(true,rest.resting)
            assertEquals(8*60_000L,rest.durationMillis)
            repo.pauseFocus()
            val left=repo.prefs.focus.first().pausedMillis!!
            org.junit.Assert.assertTrue(left in 1..8*60_000L)
            repo.startFocus()
            assertEquals(true,repo.prefs.focus.first().resting)
            repo.endFocus()
            assertEquals(false,repo.prefs.focus.first().started)
            assertEquals(1,repo.history.first().count {it.kind=="Focus"})
        }
    }

    @Test fun completionDuringFocusDoesNotCompleteNextRecurringOccurrence() {
        val repo=ui.activity.application.journal
        val item=Task(title="Practice",dueAt=System.currentTimeMillis()+300_000,recurrence=Repeat.Daily)
        background {
            repo.save(item,true)
            repo.prefs.selectTask(item)
            repo.prefs.start(listOf(item),System.currentTimeMillis()-26*60_000L)
            repo.complete(item.id,true,item.dueAt)
            repo.reflect("Finished",false)
            val tasks=repo.tasks.first()
            val next=tasks.single {it.id==item.id}
            assertEquals(0,next.focusedMinutes)
            assertEquals(25,tasks.single {it.seriesId==item.id}.focusedMinutes)
            assertEquals(item.following(item.dueAt!!),next.dueAt)
        }
    }

    @Test fun closeoutReplacesTomorrowChoiceAndKeepsOneDailyReflection() {
        val repo=ui.activity.application.journal
        val day=LocalDate.now()
        val first=Task(title="Call friend",inbox=true)
        val second=Task(title="Lunch",inbox=true)
        background {
            repo.save(first,true)
            repo.save(second,true)
            repo.closeout(day,first.id,"A small step")
            repo.closeout(day,second.id,"Two steps")
            val history=repo.history.first().single {it.kind=="Closeout"}
            assertEquals(second.id,history.subject)
            assertEquals("Two steps",history.detail)
            val tasks=repo.tasks.first()
            assertEquals(null,tasks.single {it.id==first.id}.pinnedDay)
            val planned=tasks.single {it.id==second.id}
            assertEquals(day.plusDays(1),planned.dueAt!!.local().toLocalDate())
            assertEquals(day.plusDays(1).toEpochDay(),planned.pinnedDay)
            assertEquals(false,planned.inbox)
        }
    }

    @Test fun gateTimerIsOptionalAndDoesNotChangeRegularTimerOrTask() {
        val repo=ui.activity.application.journal
        val item=Task(title="Read")
        val rule=GateRule("com.google.android.youtube","Video",action=GateAction.Focus,focus=5)
        background {
            repo.prefs.duration(30)
            repo.prefs.selectTask(item)
            repo.prefs.gate(rule)
            assertEquals(rule,repo.prefs.rules.first().single())
            repo.startFocus(gate=rule)
            assertEquals(false,repo.prefs.focus.first().started)
            repo.prefs.gates(true)
            repo.startFocus(gate=rule)
            val gate=repo.prefs.focus.first()
            assertEquals(true,gate.started)
            assertEquals(5,gate.minutes)
            assertEquals(null,gate.taskId)
            repo.endFocus(rule.app)
            val after=repo.prefs.focus.first()
            assertEquals(item.id,after.taskId)
            assertEquals(30,after.minutes)
            assertEquals(false,after.started)
            repo.prefs.gate(rule,remove=true)
            assertEquals(0,repo.prefs.rules.first().size)
        }
    }

    @Test fun disablingGatesCancelsSessionAndRejectsStaleLaunchEvents() {
        val context=ui.activity.application
        val repo=context.journal
        val rule=GateRule("com.imdb.mobile","Example",action=GateAction.Limit)
        background {
            repo.prefs.gate(rule)
            repo.enableGates(true)
            repo.recordGate(rule,"limit","Unsubmitted text",10,0)
            val session=repo.prefs.rules.first().single()
            org.junit.Assert.assertTrue(session.until>System.currentTimeMillis())
            assertEquals("",repo.history.first().single().detail)
            val work=WorkManager.getInstance(context)
            val job=work.getWorkInfosByTag("gate").get().single()
            assertEquals(WorkInfo.State.ENQUEUED,job.state)
            repo.enableGates(false)
            assertEquals(0L,repo.prefs.rules.first().single().until)
            assertEquals(WorkInfo.State.CANCELLED,work.getWorkInfoById(job.id).get()?.state)
            repo.recordGate(session,"skip","Private",0,0)
            assertEquals(1,repo.history.first().size)
            repo.enableGates(true)
            repo.editGate(rule,remove=true)
            repo.recordGate(rule,"limit","",10,0)
            assertEquals(0,repo.prefs.rules.first().size)
            assertEquals(1,repo.history.first().size)
        }
    }

    @Test fun staleUndatedWidgetCannotCompleteOrSnoozeANewSchedule() {
        val repo=ui.activity.application.journal
        val note=Task(title="Schedule visit",inbox=true)
        val planned=note.reschedule(LocalDate.now().plusDays(1))
        background {
            repo.save(note,true)
            repo.save(planned,false)
            assertEquals(null,repo.complete(note.id,true,null,fromWidget=true))
            assertEquals(null,repo.snooze(note,"Tomorrow"))
            assertEquals(planned,repo.tasks.first().single {it.id==note.id})
        }
    }

    @Test fun notificationOptOutAndResetInvalidatePendingCaptureAndReminders() {
        val context=ui.activity.application
        val repo=context.journal
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager=context.getSystemService(NotificationManager::class.java)
        background {
            val time=System.currentTimeMillis()+3_600_000L
            val alarm=Task(title="Check plans",reminderAt=time,importance=Importance.Alarm)
            repo.enableReminders(true)
            repo.save(alarm,true)
            val job=WorkManager.getInstance(context).getWorkInfosByTag("task-${alarm.id}").get().single()
            assertEquals(WorkInfo.State.ENQUEUED,job.state)
            repo.enableReminders(false)
            repo.deliver(alarm.id,time,time)
            assertEquals(null,repo.tasks.first().single {it.id==alarm.id}.deliveredAt)
            assertEquals(false,manager.activeNotifications.any {it.tag==alarm.id})
            repo.capture(true)
            repo.captureReply("  Capture a detail  ")
            assertEquals(true,repo.tasks.first().single {it.title=="Capture a detail"}.inbox)
            repo.capture(false)
            repo.captureReply("Should be ignored")
            assertEquals(false,repo.tasks.first().any { it.title=="Should be ignored" })
            repo.reset()
            repo.deliver(alarm.id,time,time)
            repo.captureReply("Stale reply")
            assertEquals(0,repo.tasks.first().size)
            assertEquals(0,manager.activeNotifications.size)
            assertEquals(false,repo.prefs.settings.first().capture)
        }
    }

    @Suppress("DEPRECATION") // Robolectric's typed alarm field; getType() is also deprecated.
    @Test fun onlyAlarmLevelRemindersWakeTheDeviceAndRespectSpecialAccess() {
        val context=ui.activity.application
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val alarms=shadowOf(context.getSystemService(AlarmManager::class.java))
        val manager=context.getSystemService(NotificationManager::class.java)
        val repo=context.journal
        val time=System.currentTimeMillis()+2_100_000L
        val task=Task(title="Catch the train",reminderAt=time,importance=Importance.Alarm)
        fun matching()=alarms.scheduledAlarms.filter {it.triggerAtMs==time && it.type==AlarmManager.RTC_WAKEUP}
        background {
            ShadowAlarmManager.setCanScheduleExactAlarms(false)
            repo.enableReminders(true)
            repo.save(task.copy(importance=Importance.Important),true)
            assertEquals(0,matching().size)
            repo.save(task,false)
            assertEquals(ShadowAlarmManager.WINDOW_HEURISTIC,matching().single().windowLengthMs)
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
            repo.reconcile()
            assertEquals(ShadowAlarmManager.WINDOW_EXACT,matching().single().windowLengthMs)
            assertEquals(true,matching().single().isAllowWhileIdle)
            val work=WorkManager.getInstance(context)
            assertEquals(1,work.getWorkInfosByTag("task-${task.id}").get().count { !it.state.isFinished })
            manager.deleteNotificationChannel(ALARM_CHANNEL)
            repo.reconcile()
            assertEquals(0,matching().size)
            assertEquals(false,notificationAccess(context,ALARM_CHANNEL))
            assertEquals(true,notificationAccess(context,REMINDER_CHANNEL))
            repo.deliver(task.id,time,time)
            assertEquals(null,repo.tasks.first().single {it.id==task.id}.deliveredAt)
            repo.delete(task.id)
        }
    }

    @Test fun capturedThoughtsStayNeutralRegardlessOfPlannerDefaults() {
        val repo=ui.activity.application.journal
        background {
            repo.capture(true)
            repo.captureReply("  Read a paper  ")
            assertEquals(Category.Personal, repo.tasks.first().single {it.title=="Read a paper"}.category)
            repo.prefs.intendedUse("Study")
            repo.captureReply("Revise notes")
            assertEquals(Category.Personal, repo.tasks.first().single {it.title=="Revise notes"}.category)
            repo.prefs.intendedUse("Everything")
            repo.captureReply("Water plants")
            assertEquals(Category.Personal, repo.tasks.first().single {it.title=="Water plants"}.category)
            repo.prefs.intendedUse("Unknown")
            assertEquals("Everything", repo.prefs.settings.first().use)
        }
    }

    @Test fun collapsedEditorPreservesHiddenFieldsAndReminderAcrossRecreation() {
        val repo=ui.activity.application.journal
        val due=LocalDate.now().plusDays(2).at(java.time.LocalTime.of(14,30))
        val task=Task(title="Prepare portfolio",notes="Use the original artwork.",category=Category.Other,
            priority=Priority.Urgent,energy=Energy.Deep,estimate=50,steps="✓ Select work\nWrite captions",
            shortcut=Shortcut.Link,destination="https://example.org/portfolio",dueAt=due,
            reminderAt=due-600_000,alert=Alert.Ten,recurrence=Repeat.Weekly,inbox=true,focusedMinutes=12)
        background {repo.save(task,true)}
        ui.onNodeWithText("Tasks").performClick()
        awaitText(task.title)
        ui.onNodeWithText(task.title).performClick()
        ui.onNodeWithText("Edit task").performClick()
        ui.onNodeWithText("Notes").assertDoesNotExist()
        ui.onNodeWithText("More details").performScrollTo().performClick()
        ui.onNodeWithText("Notes").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Hide details").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("Prepare final portfolio")
        ui.activityRule.scenario.recreate()
        awaitText("Prepare final portfolio")
        ui.onNodeWithText("Save").performScrollTo().performClick()
        background {
            val saved=repo.tasks.first {all->all.any {it.id==task.id && it.title=="Prepare final portfolio"}}.single {it.id==task.id}
            assertEquals(task.copy(title="Prepare final portfolio"),saved)
        }
    }

    @Test fun quickAddTodayAndTomorrowAreExclusiveDestinations() {
        val repo=ui.activity.application.journal
        ui.onNodeWithText("Tasks").performClick()
        ui.onNodeWithContentDescription("Add task").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("One meaningful thing")
        ui.onNode(hasText("Today") and hasClickAction()).performClick()
        ui.onNodeWithText("Save").performScrollTo().performClick()
        background {
            val task=repo.tasks.first {all->all.any {it.title=="One meaningful thing"}}.single {it.title=="One meaningful thing"}
            assertEquals(false,task.inbox)
            assertEquals(LocalDate.now().toEpochDay(),task.pinnedDay)
            assertEquals(LocalDate.now(),task.dueAt?.local()?.toLocalDate())
            assertEquals(null,task.reminderAt)
        }
        ui.onNodeWithContentDescription("Add task").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("A little space tomorrow")
        ui.onNodeWithText("Tomorrow").performClick()
        ui.onNodeWithText("Save").performScrollTo().performClick()
        background {
            val task=repo.tasks.first {all->all.any {it.title=="A little space tomorrow"}}.single {it.title=="A little space tomorrow"}
            assertEquals(false,task.inbox)
            assertEquals(null,task.pinnedDay)
            assertEquals(LocalDate.now().plusDays(1),task.dueAt?.local()?.toLocalDate())
        }
    }

    @Test fun captureUndoIsPrivateSingleUseAndCannotRemoveAnEditedTask() {
        val context=ui.activity.application
        val repo=context.journal
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager=context.getSystemService(NotificationManager::class.java)
        background {
            repo.capture(true)
            repo.captureReply("Private thought")
            val task=repo.tasks.first().single {it.title=="Private thought"}
            val notice=manager.activeNotifications.single {it.id==6}.notification
            assertEquals("Saved to Inbox",notice.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("Undo",notice.actions.single().title)
            assertEquals(30_000L,notice.timeoutAfter)
            repo.undoCapture(task.id,task.createdAt)
            assertEquals(false,repo.tasks.first().any {it.id==task.id})
            repo.undoCapture(task.id,task.createdAt)
            repo.captureReply("Keep this thought")
            val edited=repo.tasks.first().single {it.title=="Keep this thought"}
            repo.save(edited.copy(notes="A detail worth keeping"),false)
            repo.undoCapture(edited.id,edited.createdAt)
            assertEquals("A detail worth keeping",repo.tasks.first().single {it.id==edited.id}.notes)
            assertEquals(false,manager.activeNotifications.any {it.id==6})
            repo.captureReply("Expired thought")
            val expired=repo.tasks.first().single {it.title=="Expired thought"}
            repo.prefs.captured(expired.copy(createdAt=System.currentTimeMillis()-31_000))
            val receipt=repo.prefs.captured.first()!!
            repo.undoCapture(receipt.id,receipt.createdAt)
            assertEquals(true,repo.tasks.first().any {it.id==expired.id})
        }
    }

    @Test fun todayReflectsCompletionAndSnoozeWithoutReopening() {
        val context=ui.activity.application
        val repo=context.journal
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val task=Task(title="Next useful action",dueAt=System.currentTimeMillis()+3_600_000,
            reminderAt=System.currentTimeMillis()+3_600_000,priority=Priority.Urgent,
            pinnedDay=LocalDate.now().toEpochDay())
        background {repo.enableReminders(true);repo.save(task,true)}
        awaitText(task.title)
        ui.onNodeWithText("Snooze").performScrollTo().performClick()
        ui.onNodeWithText("Snooze 10 min").performClick()
        ui.waitUntil(15_000) {
            ui.onAllNodes(hasText("reminder in 10m",substring=true)).fetchSemanticsNodes().isNotEmpty()
        }
        background {assertEquals(task.dueAt,repo.tasks.first().single {it.id==task.id}.dueAt)}
        ui.onNodeWithText("Complete").performScrollTo().performClick()
        ui.waitUntil(15_000) {ui.onAllNodesWithText(task.title).fetchSemanticsNodes().isEmpty()}
        awaitText("Undo")
        ui.onNodeWithText("Undo").performClick()
        awaitText(task.title)
    }

    @Test fun widgetUndoRestoresTheOccurrenceAndItsFutureReminder() {
        val context=ui.activity.application
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager=context.getSystemService(NotificationManager::class.java)
        val repo=context.journal
        val task=Task(title="Practice violin",reminderAt=System.currentTimeMillis()+3_600_000,recurrence=Repeat.Daily)
        background {
            repo.enableReminders(true)
            repo.save(task,true)
            val stamp=repo.complete(task.id,true,task.dueAt,fromWidget=true)
            val undo=manager.activeNotifications.single {it.tag==task.id}.notification
            assertEquals("Task completed",undo.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("Undo completion",undo.actions.single().title.toString())
            assertEquals(30_000L,undo.timeoutAfter)
            repo.undo(task.id,requireNotNull(stamp))
            assertEquals(false,manager.activeNotifications.any {it.tag==task.id})
            assertEquals(task,repo.tasks.first().single {it.id==task.id})
            val jobs=WorkManager.getInstance(context).getWorkInfosByTag("task-${task.id}").get()
            assertEquals(1,jobs.count {it.state==WorkInfo.State.ENQUEUED})
        }
    }
}
