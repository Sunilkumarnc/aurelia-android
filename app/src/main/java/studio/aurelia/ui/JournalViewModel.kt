package studio.aurelia.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import studio.aurelia.art.applyStill
import studio.aurelia.domain.*
import studio.aurelia.intelligence.*
import studio.aurelia.journal

data class JournalState(val tasks: List<Task>, val settings: Settings, val focus: FocusSession, val history: List<Entry>,val rules:List<GateRule>)
data class Completed(val id:String,val token:Long)

class JournalViewModel(app: Application) : AndroidViewModel(app) {
    private val journal = app.journal
    private val prefs = journal.prefs
    private val assistant=Assistant(Nano())
    private val _available=MutableStateFlow(false)
    val available=_available.asStateFlow()
    fun checkIntelligence()=launch {
        _available.value=assistant.available()
    }
    fun nano(enabled:Boolean)=launch {prefs.intelligence(enabled && available.value)}
    suspend fun suggest(request:Request,text:String,tasks:List<Task>,minutes:Int):Draft? {
        if(!available.value || !prefs.settings.first().nano) return null
        return assistant.suggest(true,request,text,tasks,minutes)
    }
    fun top(ids:List<String>)=launch {journal.prioritize(ids);notices.send("Today’s priorities updated.")}
    fun focusLine(value:String)=launch {prefs.focusIntention(value)}
    val state: StateFlow<JournalState?> = combine(journal.tasks,prefs.settings,prefs.focus,journal.history,prefs.rules,::JournalState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val notices = Channel<String>(Channel.BUFFERED)
    val messages = notices.receiveAsFlow()
    private val completions=Channel<Completed>(Channel.BUFFERED)
    val completed=completions.receiveAsFlow()
    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notices.send(e.localizedMessage ?: "The change could not be saved.") }
        }
    }
    fun save(task: Task, isNew: Boolean) = launch { journal.save(task, isNew) }
    fun captureThought(text:String)=launch {
        if(text.isBlank())return@launch
        journal.save(Task(title=text.trim().take(80),inbox=true),true)
        notices.send("Saved to Inbox")
    }
    fun delete(task: Task) = launch { journal.delete(task.id) }
    fun toggle(task: Task) = launch {
        val token=journal.complete(task.id,!task.done,task.dueAt)
        if(!task.done && token!=null) completions.send(Completed(task.id,token))
    }
    fun undo(item:Completed)=launch { journal.undo(item.id,item.token) }
    fun snooze(task:Task,action:String)=launch {
        val time=journal.snooze(task,action) ?:return@launch
        val settings=prefs.settings.first()
        val stamp=localTime(time,if(settings.clock24)"MMM d · HH:mm" else "MMM d · h:mm a")
        notices.send(if(settings.reminders) "Reminder set for $stamp." else "Saved for $stamp. Reminders are off.")
    }
    fun closeout(day:java.time.LocalDate,id:String,reflection:String)=launch {
        journal.closeout(day,id,reflection)
        notices.send("Closeout saved.")
    }
    fun step(id:String,index:Int,expected:String)=launch { journal.toggleStep(id,index,expected) }
    fun intention(value:String)=launch {prefs.intention(value)}
    fun intendedUse(value:String)=launch {prefs.intendedUse(value)}
    fun startFocus(task:Task)=launch { journal.startFocus(task) }
    fun gate(rule:GateRule,remove:Boolean=false)=launch {journal.editGate(rule,remove)}
    fun gateFocus(rule:GateRule)=launch {journal.startFocus(gate=rule)}
    fun leaveGate(app:String)=launch {journal.endFocus(app)}
    fun gatePass(rule:GateRule,kind:String,reason:String,minutes:Int,redirected:Int)=launch {
        journal.recordGate(rule,kind,reason,minutes,redirected)
    }
    fun onboarding(use:String,show:Boolean,allow:Boolean,focus:Boolean,gates:Boolean)=launch {
        prefs.onboarding(use,show,allow,focus,gates)
        journal.reconcile()
    }
    fun resume()=launch {journal.reconcile()}
    fun favorite(id: String) = launch { prefs.favorite(id) }
    fun select(id: String) = launch { prefs.selectPlate(id) }
    fun appearance(look:Appearance)=launch {prefs.appearance(look)}
    fun download(plate:Plate,uri:android.net.Uri)=launch {
        studio.aurelia.art.download(getApplication(),plate,uri)
        prefs.downloaded(plate.id)
        notices.send("Wallpaper saved.")
    }
    fun still(plate: Plate,target:WallpaperTarget) = launch {
        applyStill(getApplication(), plate,target)
        notices.send("${plate.title} applied to your ${target.description}.")
    }
    fun reset() = launch { journal.reset(); notices.send("Local data cleared.") }
    fun export(uri:android.net.Uri)=launch {journal.export(uri);notices.send("Local data exported.")}
    fun setting(key: Preference, value: Boolean) = launch {
        when (key) {
            Preference.Clock -> journal.clock24(value)
            Preference.Depth -> prefs.depth(value)
            Preference.Warm -> prefs.palette(value)
            Preference.Details -> journal.privacy(value)
            Preference.Capture -> journal.capture(value)
            Preference.Focus -> prefs.focusEnabled(value)
            Preference.Gates -> journal.enableGates(value)
            Preference.Reminders -> journal.enableReminders(value)
        }
    }
    fun focus(command: FocusAction) = launch {
        when (command) {
            is FocusAction.Duration -> prefs.duration(command.minutes)
            is FocusAction.BreakLength -> prefs.breakDuration(command.minutes)
            is FocusAction.Sound -> prefs.sound(command.sound)
            is FocusAction.Intention -> prefs.focusIntention(command.text)
            is FocusAction.Subject -> prefs.selectTask(command.task)
            FocusAction.Begin -> journal.startFocus()
            FocusAction.Pause -> journal.pauseFocus()
            FocusAction.End -> journal.endFocus()
            FocusAction.Credit -> journal.creditFocus()
            is FocusAction.Reflection -> journal.reflect(command.value,command.rest)
        }
    }
}
