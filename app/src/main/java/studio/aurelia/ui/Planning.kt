package studio.aurelia.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import studio.aurelia.domain.*
import java.time.*

@Composable fun TaskShortcut(type:Shortcut, destination:String, update:(Shortcut,String)->Unit) {
    val context=LocalContext.current
    var failure by rememberSaveable { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) {
            failure=uri.scheme!="content" || !context.canRead(uri)
            if (!failure) update(Shortcut.Document,uri.toString())
        }
    }
    Label("Shortcut")
    DropChoice(type.name,Shortcut.entries.map { it.name }) {
        val selected=Shortcut.valueOf(it)
        if(type!=selected) { update(selected,"");failure=false }
    }
    if(type==Shortcut.Document) {
        TextButton({runCatching {picker.launch(arrayOf("*/*"))}.onFailure {failure=true}}) {
            Text(if(destination.isEmpty())"Choose document" else "Change document")
        }
    } else if(type!=Shortcut.None) {
        OutlinedTextField(destination,{update(type,it.take(1500));failure=false},Modifier.fillMaxWidth(),
            label={Text(when(type) {Shortcut.Phone->"Phone number"; Shortcut.Location->"Address or place";else->"Website URL"})},singleLine=true)
    }
    if(type!=Shortcut.None && destination.isNotBlank()) {
        ShortcutButton(type,destination)
    }
    if(failure) Text("Choose a document that allows read access.",color=Muted)
}

private fun android.content.Context.canRead(uri:Uri) =
    checkUriPermission(uri,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==
        android.content.pm.PackageManager.PERMISSION_GRANTED

@Composable fun ShortcutButton(type:Shortcut,destination:String) {
    val context=LocalContext.current
    var failure by remember(type,destination) { mutableStateOf(false) }
    OutlinedButton({
            val text=destination.trim()
            val intent=when(type) {
                Shortcut.Link -> {
                    val uri=Uri.parse(if("://" in text) text else "https://$text")
                    if(uri.scheme in setOf("http","https") && !uri.host.isNullOrBlank()) Intent(Intent.ACTION_VIEW,uri) else null
                }
                Shortcut.Phone -> if (text.any(Char::isDigit)) Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",text.filter {it.isDigit()||it=='+'},"")) else null
                Shortcut.Location -> Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q=${Uri.encode(text)}"))
                Shortcut.Document -> Uri.parse(text).takeIf { it.scheme=="content" && context.canRead(it) }
                    ?.let { Intent(Intent.ACTION_VIEW,it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                else -> null
            }
            failure=try { if(intent!=null) context.startActivity(intent); intent==null }
                catch(_:ActivityNotFoundException) {true} catch(_:SecurityException) {true}
    }) {Text(when(type){Shortcut.Phone->"Open dialer";Shortcut.Location->"Open map";Shortcut.Document->"View document";else->"Open link"})}
    if(failure) Text("This shortcut isn’t available. Check the details or choose another app.",color=Muted)
}

@Composable fun Closeout(tasks:List<Task>,history:List<Entry>,today:LocalDate,save:(LocalDate,String,String)->Unit) {
    val key="close/$today"
    val previous=history.find {it.key==key}
    val options=tasks.filter(Task::active)
    var firstId by rememberSaveable(key) {mutableStateOf(previous?.subject.orEmpty())}
    var reflection by rememberSaveable(key) {mutableStateOf(previous?.detail.orEmpty())}
    var choosing by remember {mutableStateOf(false)}
    val first=options.find {it.id==firstId}
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(12.dp))
        Label("First task for tomorrow")
        OutlinedButton({choosing=true},Modifier.fillMaxWidth()) {Text(first?.title ?: "Choose a task")}
        if(first!=null) Text("Saving moves this task to tomorrow, keeping its time and reminder preference.",color=Muted,fontSize=13.sp)
        OutlinedTextField(reflection,{reflection=it.take(240)},Modifier.fillMaxWidth(),label={Text("One-line reflection")},singleLine=true)
        Primary(if(previous==null)"Save closeout" else "Update closeout",{
            save(today,first?.id.orEmpty(),reflection)
        })
        if(previous!=null) Text("Saved privately on this device.",color=Muted,fontSize=13.sp)
    }
    if(choosing) AlertDialog({choosing=false},title={Title("Tomorrow",26.sp)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({firstId="";choosing=false}) {Text("Leave open")}
            options.forEach { task -> TextButton({firstId=task.id;choosing=false}) {Text(task.title)} }
        }
    },confirmButton={TextButton({choosing=false}){Text("Close")}})
}

@Composable fun TaskDetails(
    task:Task,settings:Settings,close:()->Unit,edit:()->Unit,complete:()->Unit,focus:()->Unit,
    snooze:(String)->Unit,step:(Int,String)->Unit,archive:()->Unit
) {
    var snoozing by rememberSaveable(task.id) {mutableStateOf(false)}
    val time=if(settings.clock24) "HH:mm" else "h:mm a"
    val now=timeNow()
    AlertDialog(onDismissRequest=close,
        text={
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Title(task.title,26.sp)
                Label("${task.category} · ${task.priority.label}")
                Text("${task.estimate} min · ${task.energy.label}"+if (task.focusedMinutes>0)" · ${task.focusedMinutes} min focused" else "")
                if(task.notes.isNotBlank()) Text(task.notes,color=Paper)
                if(task.dueAt!=null) {
                    Rule()
                    val pattern=if(task.allDay)"EEE, MMM d, yyyy" else "EEE, MMM d · $time"
                    Text("Due ${localTime(task.dueAt,pattern)}")
                    if(task.recurrence!=Repeat.None) Text(if(task.recurrence==Repeat.Custom)"Every ${task.intervalDays} days" else task.recurrence.name,color=Muted)
                }
                if(task.active() && task.reminderAt!=null) {
                    val description=when {
                        !settings.reminders -> "Reminders off in Settings"
                        task.reminderAt==task.deliveredAt -> "Reminder delivered"
                        task.reminderAt<now -> "Reminder time passed"
                        else -> "Reminder · ${localTime(task.reminderAt,"MMM d · $time")}"
                    }
                    Text(description,color=Accent)
                }
                if(task.shortcut!=Shortcut.None && task.destination.isNotBlank()) ShortcutButton(task.shortcut,task.destination)
                if(task.steps.isNotBlank()) {
                    Rule()
                    Label("Subtasks")
                    task.steps.lines().forEachIndexed {i,line->
                        if(line.isNotBlank()) {
                            if (task.active()) CheckLine(line.removePrefix("✓ "),line.startsWith("✓ ")) {step(i,line)}
                            else Text(line)
                        }
                    }
                }
                Rule()
                if (task.active()) {
                    Primary("Complete task",complete)
                    if(settings.focusEnabled) OutlinedButton(focus,Modifier.fillMaxWidth()) {Text("Focus on this task")}
                    TextButton({snoozing=true}) { Text("Snooze reminder") }
                } else if(task.done && !task.archived) TextButton(complete) {Text("Reopen task")}
                TextButton(archive) {Text(if(task.archived)"Restore task" else "Archive task")}
            }
        },
        confirmButton={TextButton(edit) {Text("Edit task")}},
        dismissButton={TextButton(close) {Text("Close")}}
    )
    if(snoozing) SnoozeDialog(settings.reminders,{snoozing=false}) { choice->
        snoozing=false
        snooze(choice)
    }
}

@Composable fun SnoozeDialog(enabled:Boolean,close:()->Unit,apply:(String)->Unit) {
    AlertDialog(close,title={Title("Snooze",25.sp)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if(!enabled) Text("Turn on reminders in Settings to receive this notification.",color=Muted)
            listOf("Snooze 10 min","Snooze 1 hour","Tomorrow").forEach { choice ->
                TextButton({apply(choice)}) {Text(choice)}
            }
        }
    },confirmButton={TextButton(close){Text("Cancel")}})
}

@Composable fun Priorities(tasks:List<Task>,today:LocalDate,close:()->Unit,save:(List<String>)->Unit) {
    val options=tasks.ranked(System.currentTimeMillis())
    var ids by rememberSaveable(today) {mutableStateOf(options.filter { it.pinnedDay==today.toEpochDay() }.take(3).map {it.id})}
    AlertDialog(close,title={Title("Today’s top 3",25.sp)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Choose up to three tasks for today. Due dates stay the same. Open places are filled by priority and due time.",color=Muted)
            options.forEach {task->
                CheckLine(task.title,task.id in ids,enabled=task.id in ids || ids.size<3) {checked->
                    ids=if(checked) ids+task.id else ids-task.id
                }
            }
        }
    },confirmButton={TextButton({save(ids);close()}) {Text("Save")}},dismissButton={TextButton(close) {Text("Cancel")}})
}

@Composable fun StillRelevant(task:Task, plan:(Task)->Unit, edit:()->Unit, archive:()->Unit) {
    var open by rememberSaveable(task.id) {mutableStateOf(false)}
    TextButton({open=true}) {Text("Still relevant?")}
    if(open) AlertDialog({open=false},title={Title("Still relevant?",25.sp)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(task.title)
            TextButton({open=false;plan(task.reschedule(LocalDate.now()).copy(pinnedDay=LocalDate.now().toEpochDay()))}) {Text("Do today")}
            TextButton({open=false;plan(task.reschedule(LocalDate.now().plusDays(1)).copy(pinnedDay=null))}) {Text("Move to tomorrow")}
            TextButton({open=false;edit()}) {Text("Break into smaller steps")}
            TextButton({open=false;archive()}) {Text("Archive")}
        }
    },confirmButton={TextButton({open=false}) {Text("Keep as is")}})
}

@Composable fun NumberField(input:String,label:String, update:(String)->Unit) {
    OutlinedTextField(input,{update(it.filter(Char::isDigit).take(5))},Modifier.fillMaxWidth(),singleLine=true,
        label={Text(label)},keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
}
