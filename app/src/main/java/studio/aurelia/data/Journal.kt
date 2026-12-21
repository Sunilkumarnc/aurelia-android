package studio.aurelia.data

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import studio.aurelia.domain.*
import androidx.room.withTransaction
import java.util.UUID
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import android.database.Cursor
import studio.aurelia.reminders.Reminders
import studio.aurelia.reminders.FocusNotice
import studio.aurelia.reminders.channelFor
import studio.aurelia.widget.GlanceWidget
import studio.aurelia.gates.GateAccess
import studio.aurelia.gates.SessionLimit

class Journal(private val context: Context) {
    private val db = JournalDatabase.open(context)
    private val dao = db.tasks()
    val prefs = Preferences(context)
    val tasks = dao.observe()
    val history=dao.history()
    private val writes = Mutex()
    private val reminders = Reminders(context)
    private val focusNotice=FocusNotice(context)

    suspend fun save(task: Task, isNew: Boolean) = writes.withLock {
        val current = dao.find(task.id)
        val title = task.title.trim().take(80)
        if (title.isBlank() || isNew != (current == null)) return@withLock
        if(prefs.captured.first()?.id==task.id) {
            prefs.captured(null)
            reminders.cancelCaptureConfirmation()
        }
        val now = System.currentTimeMillis()
        val sameAlert = current != null && current.dueAt == task.dueAt && current.reminderAt == task.reminderAt &&
            current.recurrence == task.recurrence && current.alert == task.alert
        // An explicitly edited past time is not an undelivered, delayed reminder.
        val normalized = if (!sameAlert && (task.reminderAt ?: Long.MAX_VALUE) <= now)
            task.copy(reminderAt=task.nextAlert(now)) else task
        if (current == null) dao.insert(TaskRecord(normalized.copy(title=title)))
        else {
            // An edit to either a series or its completed occurrence supersedes the old Undo action.
            db.withTransaction {
                invalidateSeriesUndo(current)
                dao.update(TaskRecord(normalized.copy(title=title, done=current.done, completedAt=current.completedAt,
                    seriesId=current.seriesId, focusedMinutes=current.focusedMinutes, creditedSession=current.creditedSession,
                    lastCompletion=null, deliveredAt=if (sameAlert) current.deliveredAt else null)))
            }
            releaseUnusedDocument(current)
        }
        syncTask(task.id)
    }

    private suspend fun invalidateSeriesUndo(task: Task) {
        if (task.seriesId != null && task.completedAt != null) dao.invalidateUndo(task.seriesId, task.completedAt)
    }

    private suspend fun releaseUnusedDocument(task: Task) {
        if (task.shortcut != Shortcut.Document || task.destination.isEmpty() || dao.documentUses(task.destination) != 0) return
        val uri = android.net.Uri.parse(task.destination)
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    suspend fun complete(id: String, done: Boolean, expectedDue:Long?, fromWidget:Boolean=false):Long? = writes.withLock {
        val task = dao.find(id) ?: return@withLock null
        if (task.archived || task.dueAt!=expectedDue || task.done==done) return@withLock null
        val token=setDone(task,done)
        if (fromWidget && done && prefs.settings.first().reminders) reminders.undoNotice(id,token,channelFor(task))
        token
    }

    private suspend fun setDone(task: Task, done: Boolean):Long {
        if(prefs.captured.first()?.id==task.id) {
            prefs.captured(null)
            reminders.cancelCaptureConfirmation()
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            invalidateSeriesUndo(task)
            if (done && task.recurrence != Repeat.None && task.dueAt != null) {
                dao.insert(TaskRecord(task.copy(id=UUID.randomUUID().toString(),done=true,completedAt=now,
                    seriesId=task.id,lastCompletion=null)))
            }
            dao.update(TaskRecord(if (done) task.afterCompletion(now) else task.copy(done=false,completedAt=null,lastCompletion=null,
                recurrence=if (task.seriesId==null) task.recurrence else Repeat.None,seriesId=null)))
        }
        syncTask(task.id)
        return now
    }

    suspend fun undo(id:String,stamp:Long) = writes.withLock {
        val task=dao.find(id) ?: return@withLock
        if(task.lastCompletion!=stamp) return@withLock
        val original=dao.occurrence(id,stamp)
        if (original == null && !task.done) return@withLock
        db.withTransaction {
            if(original!=null) dao.delete(original.id)
            dao.update(TaskRecord((original ?: task).copy(id=id,done=false,completedAt=null,seriesId=null,lastCompletion=null)))
        }
        syncTask(id)
    }

    suspend fun snooze(expected:Task,action:String):Long?=writes.withLock {
        val task=dao.find(expected.id)?.takeIf {it.active() && it.dueAt==expected.dueAt} ?: return@withLock null
        val at=snoozeAt(action,System.currentTimeMillis()) ?: return@withLock null
        dao.update(TaskRecord(task.copy(reminderAt=at,deliveredAt=null,lastCompletion=null)))
        syncTask(task.id)
        at
    }

    suspend fun enableGates(enabled:Boolean)=writes.withLock {
        prefs.gates(enabled)
        if(!enabled) {
            prefs.focus.first().gateApp?.let {stopTimer(it)}
            SessionLimit.clear(context)
        }
    }

    suspend fun editGate(rule:GateRule,remove:Boolean)=writes.withLock {
        if(!remove && (!prefs.settings.first().gatesEnabled ||
                withContext(Dispatchers.IO) { GateAccess(context).resolve(rule.app) }==null)) return@withLock
        prefs.gate(rule.copy(until=0),remove)
        stopTimer(rule.app)
        SessionLimit.cancel(context,rule.app)
        GateAccess(context).updateShortcut(rule.app,remove)
    }

    suspend fun recordGate(rule:GateRule,kind:String,reason:String,minutes:Int,redirected:Int)=writes.withLock {
        if (!prefs.settings.first().gatesEnabled || rule !in prefs.rules.first()) return@withLock
        if (kind !in setOf("skip","task","wait","focus","limit")) return@withLock
        val detail = if(kind=="skip") reason.trim().take(120) else ""
        dao.log(HistoryRecord(Entry(kind="Gate/$kind",subject=rule.name,detail=detail,minutes=redirected.coerceIn(0,180))))
        if(kind=="limit" && minutes in 1..180) {
            val until=System.currentTimeMillis()+minutes*60_000L
            prefs.gate(rule.copy(until=until))
            SessionLimit.schedule(context,rule.app,until)
        }
    }

    /** Changing the first task replaces tomorrow's pin, without undoing any other plans. */
    suspend fun closeout(day:LocalDate, firstId:String, reflection:String)=writes.withLock {
        val key="close/$day"
        val tomorrow=day.plusDays(1)
        val pinned=tomorrow.toEpochDay()
        val next=db.withTransaction {
            val previous=dao.entry(key)?.subject
            val first=firstId.takeIf(String::isNotBlank)?.let { dao.find(it) }?.takeIf(Task::active)
            if (!previous.isNullOrBlank() && previous!=first?.id) {
                dao.find(previous)?.takeIf { it.pinnedDay==pinned && it.active() }?.let {
                    dao.update(TaskRecord(it.copy(pinnedDay=null)))
                }
            }
            val moving=first?.takeIf { it.id!=previous || it.pinnedDay!=pinned }
            if (moving!=null) dao.update(TaskRecord(moving.reschedule(tomorrow).copy(pinnedDay=pinned,lastCompletion=null)))
            dao.log(HistoryRecord(Entry(key,"Closeout",subject=first?.id.orEmpty(),detail=reflection.trim().take(240))))
            moving
        }
        if (next!=null) syncTask(next.id) else publishWidgets()
    }

    suspend fun toggleStep(id:String,index:Int,expected:String)=writes.withLock {
        val item=dao.find(id)?.takeIf(Task::active) ?: return@withLock
        val steps=item.steps.lines().toMutableList()
        if (steps.getOrNull(index)!=expected) return@withLock
        steps[index]=if (expected.startsWith("✓ ")) expected.removePrefix("✓ ") else "✓ $expected"
        dao.update(TaskRecord(item.copy(steps=steps.joinToString("\n"),lastCompletion=null)))
    }

    suspend fun prioritize(ids:List<String>)=writes.withLock {
        val today=java.time.LocalDate.now().toEpochDay()
        db.withTransaction { dao.unpin(today); dao.pin(ids.distinct().take(3),today) }
        publishWidgets()
    }

    suspend fun notificationAction(id: String, stamp: Long, action: String) = writes.withLock {
        val task = dao.find(id) ?: return@withLock
        if (!task.active() || task.deliveredAt != stamp || !prefs.settings.first().reminders) return@withLock
        val now = System.currentTimeMillis()
        if (action=="Complete") {
            val token=setDone(task,true)
            reminders.undoNotice(task.id,token,channelFor(task))
        } else {
            val at=snoozeAt(action,now) ?:return@withLock
            dao.update(TaskRecord(task.copy(reminderAt=at, deliveredAt=null,lastCompletion=null)))
            syncTask(id)
        }
    }

    suspend fun delete(id: String) = writes.withLock {
        val item=dao.find(id) ?:return@withLock
        db.withTransaction {
            invalidateSeriesUndo(item)
            dao.delete(id)
        }
        releaseUnusedDocument(item)
        syncTask(id)
    }

    private suspend fun syncTask(id: String) {
        reminders.cancel(id)
        val settings=prefs.settings.first()
        if (settings.reminders) dao.find(id)?.let { scheduleOne(it,settings) }
        publishWidgets()
    }

    suspend fun reconcile() = writes.withLock {
        if (prefs.needsReset.first()) finishReset()
        val settings = prefs.settings.first()
        reminders.capture(settings.capture)
        if (settings.reminders) schedulePending(settings)
        val focus=prefs.focus.first()
        if(focus.started) {
            if(focus.remaining(System.currentTimeMillis())==0L) credit(focus)
            focusNotice.sync(focus)
        }
        publishWidgets()
    }

    private suspend fun scheduleOne(task: Task, settings:Settings) {
        val now=System.currentTimeMillis()
        val at=task.pendingReminder(now,settings.remindersSince) ?:return
        val next=if (at==task.reminderAt) task else task.copy(reminderAt=at)
        if (task!=next) dao.update(TaskRecord(next))
        // A batched job may be overdue when the user opens the app. Do not wait for another batch.
        if (at<=now) postReminder(next,at,settings.details,now) else reminders.schedule(next)
    }

    private suspend fun schedulePending(settings:Settings) {
        for (task in dao.pendingAlerts()) scheduleOne(task,settings)
    }

    suspend fun enableReminders(value: Boolean) = writes.withLock {
        prefs.allowReminders(value)
        if (!value) {
            dao.all().forEach { reminders.cancelAlarm(it.id) }
            reminders.clear()
        } else schedulePending(prefs.settings.first())
        reminders.capture(prefs.settings.first().capture)
    }

    suspend fun privacy(value: Boolean) = writes.withLock {
        prefs.privacy(value)
        reminders.removeTaskNotices()
    }

    suspend fun capture(value: Boolean) = writes.withLock {
        if(!value)prefs.captured(null)
        prefs.quickCapture(value)
        reminders.capture(value)
    }
    suspend fun captureReply(text:String)=writes.withLock {
        val settings=prefs.settings.first()
        if(!settings.capture || text.isBlank())return@withLock
        val task=Task(title=text.trim().take(80),inbox=true)
        dao.insert(TaskRecord(task))
        prefs.captured(task)
        publishWidgets()
        reminders.capture(true)
        reminders.captured(task)
    }

    /** Undo only this fresh, untouched capture. Edits, completion, reset and timeout make it inert. */
    suspend fun undoCapture(id:String,stamp:Long)=writes.withLock {
        val receipt=prefs.captured.first() ?:return@withLock
        if(receipt.id!=id || receipt.createdAt!=stamp)return@withLock
        prefs.captured(null)
        reminders.cancelCaptureConfirmation()
        if(System.currentTimeMillis()-stamp !in 0..30_000L || dao.find(id)!=receipt)return@withLock
        dao.delete(id)
        syncTask(id)
    }

    private suspend fun credit(focus:FocusSession,reflection:String="") {
        val end=focus.deadline ?:return
        if(focus.resting || focus.remaining(System.currentTimeMillis())>0L)return
        val entry=HistoryRecord(Entry("focus/$end","Focus",end,focus.subject,reflection,focus.minutes))
        db.withTransaction {
            val firstCredit = dao.recordOnce(entry) != -1L
            if (firstCredit && focus.taskId != null) {
                // If a repeating task advanced while the timer ran, credit the completed occurrence.
                val current = dao.find(focus.taskId)
                val target = if (focus.taskDue != null && current?.dueAt != focus.taskDue)
                    dao.completedOccurrence(focus.taskId,focus.taskDue) ?: current?.takeIf { it.recurrence==Repeat.None }
                else current
                if (target != null) dao.credit(target.id,focus.minutes,end)
            }
            if(!firstCredit && reflection.isNotEmpty()) dao.log(entry)
        }
    }
    suspend fun creditFocus() = writes.withLock {credit(prefs.focus.first())}
    suspend fun startFocus(task:Task?=null, gate:GateRule?=null)=writes.withLock {
        val current=prefs.focus.first()
        if (current.deadline!=null || (current.started && (task!=null || gate!=null))) return@withLock
        if (gate!=null) prefs.startGate(gate)
        else {
            if (task!=null) prefs.selectTask(task)
            prefs.start(dao.all())
        }
        focusNotice.sync(prefs.focus.first())
    }
    suspend fun pauseFocus()=writes.withLock {
        prefs.pause()
        focusNotice.sync(prefs.focus.first())
    }
    suspend fun endFocus(gateApp:String?=null)=writes.withLock { stopTimer(gateApp) }
    private suspend fun stopTimer(gateApp:String?) {
        val current=prefs.focus.first()
        if (gateApp!=null && current.gateApp!=gateApp) return
        credit(current)
        prefs.end()
        focusNotice.cancel()
    }
    suspend fun reflect(reflection:String,breakAfter:Boolean)=writes.withLock {
        val session=prefs.focus.first()
        if(session.resting || session.deadline==null || session.remaining(System.currentTimeMillis())>0) return@withLock
        credit(session,reflection)
        if(reflection=="Finished" && session.taskId!=null) {
            dao.find(session.taskId)?.takeIf {it.active() && it.dueAt==session.taskDue}
                ?.let {setDone(it,true)}
        }
        prefs.end()
        if(breakAfter) prefs.startBreak()
        else if(reflection=="Need another session") prefs.start(dao.all())
        focusNotice.sync(prefs.focus.first())
    }

    /** False asks WorkManager to retry if the wall clock was moved backwards. */
    suspend fun deliver(id: String, timestamp: Long, now:Long=System.currentTimeMillis()):Boolean = writes.withLock {
        if (prefs.needsReset.first()) return@withLock true
        val task = dao.find(id) ?:return@withLock true
        val settings = prefs.settings.first()
        if (!task.active() || task.reminderAt!=timestamp || !settings.reminders || task.deliveredAt==timestamp) return@withLock true
        if (timestamp > now) return@withLock false
        if (task.pendingReminder(now,settings.remindersSince) != timestamp) {
            scheduleOne(task,settings)
            return@withLock true
        }
        postReminder(task,timestamp,settings.details,now)
        true
    }

    private suspend fun postReminder(task:Task,timestamp:Long,details:Boolean,now:Long) {
        if (!reminders.notify(task,details,timestamp)) return
        if (task.importance==Importance.Alarm) reminders.cancelAlarm(task.id)
        val next = task.copy(deliveredAt=timestamp,reminderAt=task.nextAlert(now) ?: timestamp)
        dao.update(TaskRecord(next))
        if (next.reminderAt!=timestamp) reminders.schedule(next)
    }

    suspend fun clock24(value: Boolean) = writes.withLock {
        prefs.clock24(value)
        publishWidgets()
    }

    suspend fun refreshWidgets() = writes.withLock {
        if (prefs.needsReset.first()) finishReset()
        publishWidgets()
    }

    private suspend fun publishWidgets() {
        GlanceWidget.render(context, dao.all().ranked(System.currentTimeMillis()), prefs.settings.first().clock24)
    }

    suspend fun reset() = writes.withLock {
        prefs.markReset()
        finishReset()
        publishWidgets()
    }

    suspend fun export(destination:android.net.Uri)=withContext(Dispatchers.IO) {
        val output=writes.withLock {
            val data=JSONObject().put("format","Aurelia 2").put("exportedAt",System.currentTimeMillis())
            for(name in listOf("tasks","history")) {
                val rows=JSONArray()
                db.openHelper.readableDatabase.query("SELECT * FROM $name").use {cursor->
                    val names=cursor.columnNames
                    while(cursor.moveToNext()) {
                        val row=JSONObject()
                        names.forEachIndexed {index,key->
                            when(cursor.getType(index)) {
                                Cursor.FIELD_TYPE_NULL -> row.put(key,JSONObject.NULL)
                                Cursor.FIELD_TYPE_INTEGER -> row.put(key,cursor.getLong(index))
                                else -> row.put(key,cursor.getString(index))
                            }
                        }
                        rows.put(row)
                    }
                }
                data.put(name,rows)
            }
            data.put("preferences",prefs.export()).toString(2)
        }
        checkNotNull(context.contentResolver.openOutputStream(destination)).bufferedWriter().use {it.write(output)}
    }

    private suspend fun finishReset() {
        dao.all().forEach { reminders.cancelAlarm(it.id) }
        db.withTransaction { dao.clear(); dao.clearHistory() }
        reminders.clear()
        focusNotice.cancel()
        SessionLimit.clear(context)
        val gates=GateAccess(context)
        prefs.rules.first().forEach {gates.updateShortcut(it.app,removed=true)}
        reminders.capture(false)
        context.contentResolver.persistedUriPermissions.filter {it.isReadPermission}.forEach {
            runCatching { context.contentResolver.releasePersistableUriPermission(it.uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs.clear()
    }
}
