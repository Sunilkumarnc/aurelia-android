package studio.aurelia.ui

import android.app.TimePickerDialog
import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import studio.aurelia.domain.*
import java.time.*
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(tasks: List<Task>, clock24: Boolean, complete: (Task) -> Unit, edit: (Task?) -> Unit,
                archive:(Task)->Unit={}, plan:(Task)->Unit={},history:List<Entry> = emptyList(),
                closeout:(LocalDate,String,String)->Unit={_,_,_->}, assistant:(@Composable ()->Unit)?=null,
                details:(Task)->Unit=edit, initialFilter:TaskFilter=TaskFilter.Inbox,
                snooze:(Task,String)->Unit={_,_->}) {
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var searching by rememberSaveable {mutableStateOf(false)}
    var query by rememberSaveable {mutableStateOf("")}
    var category by rememberSaveable {mutableStateOf("Any category")}
    var priority by rememberSaveable {mutableStateOf("Any priority")}
    var energy by rememberSaveable {mutableStateOf("Any energy")}
    var dueFilter by rememberSaveable {mutableStateOf("Any date")}
    var completion by rememberSaveable {mutableStateOf("Any status")}
    var lists by remember {mutableStateOf(false)}
    var moving by rememberSaveable {mutableStateOf<String?>(null)}
    val now=timeNow()
    val today=now.local().toLocalDate()
    var selectedDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val filtered=tasks.filter {
        "${it.title}\n${it.notes}\n${it.steps}".contains(query.trim(),ignoreCase=true) &&
            (category=="Any category" || it.category.name==category) && (priority=="Any priority" || it.priority.label==priority) &&
            (energy=="Any energy" || it.energy.label==energy) &&
            (completion=="Any status" || if(completion=="Completed")it.done else it.active()) &&
            when(dueFilter) {
                "Today" -> it.dueAt?.local()?.toLocalDate()==today || it.pinnedDay==today.toEpochDay()
                "Tomorrow" -> it.dueAt?.local()?.toLocalDate()==today.plusDays(1)
                "Overdue" -> it.overdue(now)
                "No date" -> it.dueAt==null
                else -> true
            }
    }
    val active=filtered.ranked(now)
    val date=LocalDate.ofEpochDay(selectedDay)
    val weekStart=today.minusDays(6).at(LocalTime.MIDNIGHT)
    val weekEnd=today.plusDays(1).at(LocalTime.MIDNIGHT)
    val completed=filtered.filter { it.done }.sortedByDescending { it.completedAt }
    val groups = when(filter) {
        TaskFilter.Inbox -> listOf("To plan" to active.filter { it.inbox })
        TaskFilter.Today -> listOf("Today & overdue" to active.filter { it.pinnedDay==today.toEpochDay() || (it.dueAt!=null && it.dueAt.local().toLocalDate()<=today) })
        TaskFilter.Upcoming -> (0L..6).map { day ->
            val d=today.plusDays(day)
            d.format(DateTimeFormatter.ofPattern("EEE, MMM d")) to active.filter { it.occurrenceOn(d)!=null }
        }
        TaskFilter.Calendar -> listOf("Scheduled reminders" to active.filter { it.reminderOn(date)!=null }.sortedBy {it.reminderOn(date)},
            "Other tasks due" to active.filter {it.occurrenceOn(date)!=null && it.reminderOn(date)==null})
        TaskFilter.Later -> listOf("No due date" to active.filter { it.dueAt==null && !it.inbox },
            "Beyond this week" to active.filter {it.dueAt?.local()?.toLocalDate()?.isAfter(today.plusDays(6))==true})
        TaskFilter.Review -> listOf("Completed · last 7 days" to completed.filter { (it.completedAt ?: 0) in weekStart until weekEnd },
            "Overdue" to active.filter { it.overdue(now) }, "Plan or archive" to active.filter { it.dueAt==null || it.inbox },
            "Coming up" to active.filter {it.dueAt!=null && it.dueAt.local().toLocalDate() in today..today.plusDays(6) && !it.overdue(now) && !it.inbox})
        TaskFilter.All -> listOf("All tasks" to filtered.filterNot { it.archived })
        TaskFilter.Completed -> listOf("Completed tasks" to completed.filterNot { it.archived })
        TaskFilter.Wins -> listOf("Private timeline" to completed)
        TaskFilter.Closeout -> listOf("Completed today" to completed.filter { it.completedAt?.local()?.toLocalDate()==today },
            "Unfinished" to active.filter { it.pinnedDay==today.toEpochDay() || (it.dueAt!=null && it.dueAt.local().toLocalDate()<=today) })
        TaskFilter.Archived -> listOf("Archived tasks" to filtered.filter { it.archived })
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding=PaddingValues(horizontal=22.dp, vertical=10.dp)) {
        item { Header("02","PLANNER","Tasks") {
            IconButton({searching=true},Modifier.semantics {contentDescription="Search and filter tasks"}) {Glyph(Mark.Search)}
            IconButton({edit(null)},Modifier.semantics {contentDescription="Add task"}) {Glyph(Mark.Plus)}
        } }
        item { Box {
            TextButton({lists=true}) {Text(filter.label);Spacer(Modifier.width(8.dp));Glyph(Mark.Chevron,16.dp)}
            DropdownMenu(lists,{lists=false}) {
                (listOf(TaskFilter.Today,TaskFilter.Inbox,TaskFilter.Upcoming,TaskFilter.Later,TaskFilter.Completed)+
                    TaskFilter.entries.filter {it !in listOf(TaskFilter.Today,TaskFilter.Inbox,TaskFilter.Upcoming,TaskFilter.Later,TaskFilter.Completed)})
                    .forEach {list->DropdownMenuItem(text={Text(list.label)},onClick={filter=list;lists=false})}
            }
        } }
        if(query.isNotBlank() || category!="Any category" || priority!="Any priority" || energy!="Any energy" || dueFilter!="Any date" || completion!="Any status")
            item {TextButton({searching=true}) {Text("Filtered results · Edit")}}
        if(filter==TaskFilter.Closeout) item { Closeout(tasks,history,today,closeout) }
        if(filter==TaskFilter.Review) item {
            val sessions=history.filter {it.kind=="Focus" && it.stamp in weekStart until weekEnd}
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Label("Last 7 days")
                    Text("${sessions.sumOf {it.minutes}} focus minutes",fontFamily=Display,fontSize=25.sp)
                    Text("${groups.first().second.size} tasks completed · ${sessions.size} focus sessions",color=Muted)
                    TextButton({filter=TaskFilter.Wins}) {Text("Open Small Wins")}
                }
            }
        }
        if(filter==TaskFilter.Wins) {
            val moments=history.filter {it.kind=="Focus" || (it.kind=="Closeout" && it.detail.isNotBlank())}
                .filter { !searching || it.detail.contains(query.trim(),true) || it.subject.contains(query.trim(),true) }
            val days=(completed.map {it.completedAt?.local()?.toLocalDate()}+moments.map {it.stamp.local().toLocalDate()})
                .distinct().sortedWith(nullsLast(reverseOrder()))
            item {
                Text("A private record of finished tasks, focus sessions and daily reflections.",color=Muted)
                if(days.isEmpty()) Text("Your first small win will appear here.",Modifier.padding(vertical=20.dp))
            }
            days.forEach {day->
                item {
                    Spacer(Modifier.height(22.dp))
                    Label(day?.format(DateTimeFormatter.ofPattern("EEE, MMM d · yyyy")) ?: "Earlier")
                }
                items(completed.filter {it.completedAt?.local()?.toLocalDate()==day},key={it.id}) {task->
                    TaskLine(task,clock24,{complete(task)},open={details(task)})
                }
                items(moments.filter {it.stamp.local().toLocalDate()==day},key={it.key}) {entry->
                    Column(Modifier.fillMaxWidth().padding(vertical=12.dp)) {
                        if(entry.kind=="Focus") Text("${entry.minutes} min · ${entry.subject.ifBlank {"Open focus"}}",color=Accent)
                        else Label("Daily reflection")
                        if(entry.detail.isNotBlank())Text(entry.detail,color=Muted)
                    }
                    Rule()
                }
            }
            return@LazyColumn
        }
        if (assistant!=null) item { assistant() }
        if (filter==TaskFilter.Calendar) item { Month(date, active) { selectedDay=it.toEpochDay() } }
        for ((dayIndex,group) in groups.withIndex()) {
            val (heading,visible)=group
            item { Spacer(Modifier.height(20.dp)); Label("$heading · ${visible.size}"); Spacer(Modifier.height(8.dp)); Rule() }
            items(visible,key={"$heading-${it.id}"}) { task ->
                val occurrence=when(filter) {
                    TaskFilter.Upcoming -> task.occurrenceOn(today.plusDays(dayIndex.toLong()))
                    TaskFilter.Calendar -> task.dueForReminderOn(date) ?: task.occurrenceOn(date)
                    else -> task.dueAt
                }
                val isProjection=task.recurrence!=Repeat.None && occurrence!=null && occurrence!=task.dueAt
                if(isProjection || task.archived) TaskLine(task,clock24,{complete(task)},open={details(task)},
                    displayedDue=occurrence ?:task.dueAt,previewOccurrence=isProjection)
                else SwipeTask(task,{complete(task)},{moving=task.id}) {
                    TaskLine(task,clock24,{complete(task)},open={details(task)},displayedDue=occurrence ?:task.dueAt)
                }
                if (filter==TaskFilter.Calendar) {
                    val at=task.reminderOn(date)
                    if (at!=null) Text("Reminder · "+localTime(at,if(clock24)"HH:mm" else "h:mm a"),fontSize=13.sp,color=Accent)
                }
                if (isProjection) Text("Repeating preview · Tap to view the current task",color=Muted,fontSize=12.sp)
                else if (filter==TaskFilter.Closeout && task.active()) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton({ plan(task.reschedule(today.plusDays(1)).copy(pinnedDay=null)) }) { Text("Tomorrow") }
                        TextButton({ edit(task) }) {Text("Reschedule")}
                        TextButton({ archive(task) }) { Text("Archive") }
                    }
                }
                else if(task.overdue(now) && filter==TaskFilter.Review) StillRelevant(task,plan,{edit(task)},{archive(task)})
                else if(filter==TaskFilter.Archived || (filter==TaskFilter.Review && !task.done))
                    TextButton({ archive(task) }) { Text(if(task.archived) "Restore" else "Archive") }
            }
            if(visible.isEmpty()) item { Text(if(filter==TaskFilter.Inbox) "Capture a task here. Plan it when you’re ready." else "Nothing scheduled.",
                Modifier.padding(vertical=12.dp),color=Muted) }
        }
    }
    if(searching) ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={searching=false}) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Title("Find a task",28.sp)
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Search tasks and notes")},singleLine=true)
            DropChoice(category,listOf("Any category")+Category.entries.map {it.name}) {category=it}
            DropChoice(dueFilter,listOf("Any date","Today","Tomorrow","Overdue","No date")) {dueFilter=it}
            DropChoice(priority,listOf("Any priority")+Priority.entries.map {it.label}) {priority=it}
            DropChoice(energy,listOf("Any energy")+Energy.entries.map {it.label}) {energy=it}
            DropChoice(completion,listOf("Any status","Open","Completed")) {completion=it}
            Primary("Show results",{filter=TaskFilter.All;searching=false})
            TextButton({query="";category="Any category";priority="Any priority";energy="Any energy";dueFilter="Any date";completion="Any status"}) {Text("Clear filters")}
        }
    }
    tasks.find {it.id==moving}?.let {task->
        ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={moving=null}) {
            Column(Modifier.fillMaxWidth().padding(22.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Title("Snooze or move",27.sp)
                Text(task.title,color=Muted)
                if(task.active()) {
                    listOf("Snooze 10 min","Snooze 1 hour").forEach {choice->
                        TextButton({moving=null;snooze(task,choice)}) {Text(choice)}
                    }
                    TextButton({moving=null;plan(task.reschedule(today.plusDays(1)).copy(inbox=false,pinnedDay=null))}) {Text("Move to tomorrow")}
                    TextButton({moving=null;plan(task.copy(inbox=true,pinnedDay=null))}) {Text("Move to Inbox")}
                }
                TextButton({moving=null;edit(task)}) {Text("Edit schedule & details")}
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SwipeTask(task:Task,complete:()->Unit,move:()->Unit,content:@Composable ()->Unit) {
    val tick=feedback()
    val currentComplete by rememberUpdatedState(complete)
    val currentMove by rememberUpdatedState(move)
    val swipe=rememberSwipeToDismissBoxState(confirmValueChange={value->
        when(value) {
            SwipeToDismissBoxValue.StartToEnd -> {tick();currentComplete()}
            SwipeToDismissBoxValue.EndToStart -> {tick();currentMove()}
            else -> Unit
        }
        false // Keep the row until Room publishes the confirmed change.
    })
    SwipeToDismissBox(swipe,backgroundContent={
        Box(Modifier.fillMaxSize().background(Ground),contentAlignment=if(swipe.dismissDirection==SwipeToDismissBoxValue.StartToEnd)Alignment.CenterStart else Alignment.CenterEnd) {
            Text(if(swipe.dismissDirection==SwipeToDismissBoxValue.StartToEnd) if(task.done)"Reopen" else "Complete" else "Snooze / Move",
                Modifier.padding(horizontal=16.dp),color=Accent)
        }
    }) {Box(Modifier.background(Ground)) {content()}}
}

@Composable private fun Month(date:LocalDate,tasks:List<Task>, select:(LocalDate)->Unit) {
    val first=date.withDayOfMonth(1)
    Row(verticalAlignment=Alignment.CenterVertically) {
        IconAction(Mark.Back,"Previous month",{select(first.minusMonths(1))})
        Text(date.format(DateTimeFormatter.ofPattern("MMMM yyyy")),Modifier.weight(1f),fontFamily=Display,fontSize=20.sp)
        IconAction(Mark.Arrow,"Next month",{select(first.plusMonths(1))})
    }
    Row { listOf("M","T","W","T","F","S","S").forEach { Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Label(it)} } }
    val offset=first.dayOfWeek.value-1
    repeat((first.lengthOfMonth()+offset+6)/7) { row ->
        Row { repeat(7) { col ->
            val d=first.plusDays((row*7+col-offset).toLong())
            val has=tasks.any { it.reminderOn(d)!=null || it.occurrenceOn(d)!=null }
            if(d.month!=date.month) Spacer(Modifier.weight(1f)) else
                Box(Modifier.weight(1f).heightIn(min=48.dp).background(if(d==date) Wine else Ground)
                    .semantics { selected=d==date;contentDescription=d.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy"))+if(has)", scheduled" else "" }
                    .clickable(role=Role.Button,onClickLabel="View day") { select(d) },contentAlignment=Alignment.Center) {
                    Text("${d.dayOfMonth}${if(has) "·" else ""}",color=if(has) Accent else Paper,fontSize=14.sp)
                }
        } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditor(original: Task?, clock24: Boolean, close: () -> Unit, save: (Task) -> Unit, delete: (Task) -> Unit,
                settings:Settings=Settings(), fast:Boolean=false, suggestion:Boolean=false,
                structure:((String)->Unit)?=null,initialDay:Long?=null) {
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(original?.notes.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(original?.category ?: if(fast)Category.Personal else settings.captureCategory) }
    var priority by rememberSaveable { mutableStateOf(original?.priority ?: Priority.Soft) }
    var energy by rememberSaveable { mutableStateOf(original?.energy ?: Energy.Normal) }
    var estimate by rememberSaveable { mutableStateOf((original?.estimate ?: 15).toString()) }
    var customEstimate by rememberSaveable { mutableStateOf(estimate !in listOf("5","15","30","60")) }
    var lead by rememberSaveable { mutableStateOf((original?.leadMinutes ?: 30).toString()) }
    var importance by rememberSaveable { mutableStateOf(original?.importance ?: Importance.Gentle) }
    var shortcut by rememberSaveable {mutableStateOf(original?.shortcut ?: Shortcut.None)}
    var destination by rememberSaveable {mutableStateOf(original?.destination.orEmpty())}
    var documentFailure by rememberSaveable(destination) {mutableStateOf(false)}
    var date by rememberSaveable { mutableStateOf(original?.dueAt?.local()?.toLocalDate() ?: initialDay?.let(LocalDate::ofEpochDay)) }
    var time by rememberSaveable { mutableStateOf(original?.dueAt?.local()?.toLocalTime()?.takeUnless { original.allDay }) }
    var recurrence by rememberSaveable { mutableStateOf(original?.recurrence ?: Repeat.None) }
    var interval by rememberSaveable { mutableStateOf((original?.intervalDays ?: 2).toString()) }
    var alert by rememberSaveable { mutableStateOf(original?.alert ?: Alert.Off) }
    var steps by rememberSaveable { mutableStateOf(original?.steps.orEmpty()) }
    var newStep by rememberSaveable { mutableStateOf("") }
    var compact by rememberSaveable { mutableStateOf(!suggestion) }
    var pin by rememberSaveable { mutableStateOf(original?.pinnedDay==LocalDate.now().toEpochDay()) }
    var inbox by rememberSaveable { mutableStateOf(original?.inbox ?: (initialDay==null)) }
    var placementChanged by rememberSaveable {mutableStateOf(false)}
    var confirming by rememberSaveable { mutableStateOf(false) }
    val titleFocus=remember {FocusRequester()}
    LaunchedEffect(Unit) { if(fast)titleFocus.requestFocus() }
    val context = LocalContext.current
    val due=date?.at(time ?: LocalTime.of(9,0))
    val lines=steps.lines().filter(String::isNotBlank)
    val shortcutValid=when(shortcut) {
        Shortcut.None -> true
        Shortcut.Phone -> destination.any(Char::isDigit)
        Shortcut.Link -> {
            val text=destination.trim()
            val uri=android.net.Uri.parse(if("://" in text)text else "https://$text")
            uri.scheme in setOf("https","http") && !uri.host.isNullOrBlank() && !text.any(Char::isWhitespace)
        }
        Shortcut.Document -> destination.startsWith("content://")
        Shortcut.Location -> destination.isNotBlank()
    }
    val valid=title.isNotBlank() && shortcutValid && (recurrence!=Repeat.Custom || interval.toIntOrNull() in 1..365) &&
        estimate.toIntOrNull() in 1..1440 && (alert!=Alert.Custom || lead.toIntOrNull() in 1..10080)
    val at=alert.timestamp(due,lead.toIntOrNull() ?: 30)
    val tick=feedback()
    fun saveDraft() {
        if(!valid)return
        if(shortcut==Shortcut.Document && original?.destination!=destination) {
            documentFailure=runCatching {context.contentResolver.takePersistableUriPermission(
                android.net.Uri.parse(destination),android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}.isFailure
            if(documentFailure) {compact=false;return}
        }
        val unchanged=original!=null && original.dueAt==due && original.alert==alert && original.recurrence==recurrence &&
            original.intervalDays==interval.toIntOrNull() && original.leadMinutes==lead.toIntOrNull()
        tick()
        save((original ?: Task(title=title)).copy(title=title.trim(),category=category,priority=priority,energy=energy,
            notes=notes,steps=(lines+newStep.trim()).filter(String::isNotBlank).joinToString("\n"),
            dueAt=due,allDay=time==null,alert=alert,reminderAt=if(unchanged)original?.reminderAt else at,
            recurrence=recurrence,intervalDays=interval.toIntOrNull() ?: 2,
            monthDay=if(unchanged)original!!.monthDay else date?.dayOfMonth ?: 0,
            inbox=inbox,pinnedDay=if(!placementChanged && original!=null)original.pinnedDay else if(pin)LocalDate.now().toEpochDay() else null,
            estimate=estimate.toInt(),importance=importance,shortcut=shortcut,destination=destination,leadMinutes=lead.toIntOrNull() ?: 30))
    }
    fun chooseDateTime() {
        val d=date ?: LocalDate.now()
        DatePickerDialog(context,{_,y,m,day->
            date=LocalDate.of(y,m+1,day);inbox=false;pin=false;placementChanged=true
            val t=time ?: LocalTime.now().plusHours(1).withSecond(0)
            TimePickerDialog(context,{_,h,min->time=LocalTime.of(h,min);alert=Alert.At},t.hour,t.minute,clock24).show()
        },d.year,d.monthValue-1,d.dayOfMonth).show()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(horizontal=22.dp, vertical=16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconAction(Mark.Back, "Discard and go back", close)
                Spacer(Modifier.width(8.dp)); Label("THE DAYBOOK   /   ENTRY")
            }
            Spacer(Modifier.height(8.dp))
            Title(if(suggestion)"Review suggestion" else if(original==null)"Quick Add" else "Edit task",33.sp)
            if(!compact && original==null) {
                DropChoice("Start with a template",templates.map {it.name}) {name ->
                    val template=templates.first {it.name==name}
                    title=name;category=template.category;estimate=template.minutes.toString();customEstimate=false;steps=template.steps
                }
            }
            OutlinedTextField(title, { title=it.take(80) }, Modifier.fillMaxWidth().focusRequester(titleFocus), label={ Text("Task title") },
                singleLine=true, keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={saveDraft()}))
            VoiceInput { title=it.take(80); if(it.length>80) {notes=listOf(notes,it).filter(String::isNotBlank).joinToString("\n").take(4000); compact=false} }
            Label("When?")
            val whenLabel=when(date) {
                null -> "No reminder"
                LocalDate.now() -> "Today"
                LocalDate.now().plusDays(1) -> "Tomorrow"
                else -> "Pick date/time"
            }
            val chooseWhen:(String)->Unit={choice->
                when(choice) {
                    "Pick date/time" -> chooseDateTime()
                    "No reminder" -> {date=null;time=null;alert=Alert.Off;recurrence=Repeat.None;inbox=true;pin=false;placementChanged=true}
                    else -> {
                        date=LocalDate.now().plusDays(if(choice=="Tomorrow")1 else 0);time=null
                        alert=Alert.Off;inbox=false;pin=choice=="Today";placementChanged=true
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("Today","Tomorrow","Pick date/time","No reminder").forEach {choice->
                    FilterChip(whenLabel==choice,{tick();chooseWhen(choice)},{Text(choice)},
                        shape=androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                        colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Accent,selectedLabelColor=Ink),
                        border=BorderStroke(1.dp,if(whenLabel==choice)Accent else Hairline))
                }
            }
            if(date!=null) TextButton(::chooseDateTime) {
                Text(date!!.format(DateTimeFormatter.ofPattern("EEE, MMM d"))+
                    (time?.format(DateTimeFormatter.ofPattern(if(clock24)" · HH:mm" else " · h:mm a")) ?: " · No alert"))
            }
            TextButton({compact=!compact}) {Text(if(compact)"More details" else "Hide details");Spacer(Modifier.width(8.dp));Glyph(Mark.Chevron,16.dp)}
            if(!compact) {
            OutlinedTextField(notes,{notes=it.take(4000)},Modifier.fillMaxWidth(),label={Text("Notes")},maxLines=5)
            Label("Schedule")
            Row(verticalAlignment=Alignment.CenterVertically) {
                OutlinedButton({
                    val d=date ?: LocalDate.now()
                    DatePickerDialog(context,{_,y,m,day -> date=LocalDate.of(y,m+1,day); inbox=false;pin=false;placementChanged=true },d.year,d.monthValue-1,d.dayOfMonth).show()
                }) { Text(date?.format(DateTimeFormatter.ofPattern("MMM d, yyyy")) ?: "Due date") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton({
                    val t=time ?: LocalTime.now()
                    TimePickerDialog(context,{_,h,m ->
                        val chosen=LocalTime.of(h,m)
                        if(date==null) date=nextReminder(chosen).local().toLocalDate()
                        time=chosen; inbox=false;pin=false;placementChanged=true
                        if(alert==Alert.Off) alert=Alert.At
                    },t.hour,t.minute,clock24).show()
                }) { Text(time?.format(DateTimeFormatter.ofPattern(if(clock24)"HH:mm" else "h:mm a")) ?: "Time") }
            }
            if(date!=null) {
                Row {
                    TextButton({date=null; time=null; alert=Alert.Off; recurrence=Repeat.None}) { Text("Clear date") }
                    if(time!=null) TextButton({time=null}) { Text("All day") }
                }
                Label("Repeat");DropChoice(recurrence.name,Repeat.entries.map { it.name }) { recurrence=Repeat.valueOf(it) }
                if(recurrence==Repeat.Custom) OutlinedTextField(interval,{interval=it.filter(Char::isDigit).take(3)},label={Text("Every 1–365 days")},
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                Label("Reminder");DropChoice(alert.label,Alert.entries.map { it.label }) { choice -> alert=Alert.entries.first { it.label==choice } }
                if(alert==Alert.Custom) NumberField(lead,"Minutes before · 1–10080") {lead=it}
                if(alert!=Alert.Off && original?.habit!=true) {
                    Label("Notification level")
                    Choices(Importance.entries.map { it.name },importance.name) {importance=Importance.valueOf(it)}
                    if(importance==Importance.Alarm) Text("Requests an exact alert at your selected time. Android may delay it without Alarms & reminders access.",fontSize=13.sp,color=Muted)
                }
                if(time==null && alert!=Alert.Off) Text("All-day alerts use 9 AM as the due time.",color=Muted,fontSize=13.sp)
                if(!settings.reminders && alert!=Alert.Off) Text("Enable task reminders in Settings for notifications.",color=Muted,fontSize=13.sp)
            }
            Label("CATEGORY"); DropChoice(category.name, Category.entries.map { it.name }) { category=Category.valueOf(it) }
            Label("PRIORITY"); DropChoice(priority.label, Priority.entries.map { it.label }) { value->priority=Priority.entries.first {it.label==value} }
            Label("Energy");Choices(Energy.entries.map { it.label },energy.label) { value -> energy=Energy.entries.first { it.label==value } }
            Label("Estimated duration")
            val durations=mapOf("5 min" to "5","15 min" to "15","30 min" to "30","1 hour" to "60")
            Choices(durations.keys.toList()+"Custom",if(customEstimate)"Custom" else durations.entries.firstOrNull {it.value==estimate}?.key.orEmpty()) {
                customEstimate=it=="Custom"
                durations[it]?.let { minutes->estimate=minutes }
            }
            if(customEstimate) NumberField(estimate,"Minutes · 1–1440") {estimate=it}
            Label("Destination")
            DropChoice(if(inbox)"Save to Inbox" else if(pin)"Add to Today" else "Schedule for later",
                listOf("Add to Today","Save to Inbox","Schedule for later")) {
                placementChanged=true
                inbox=it=="Save to Inbox";pin=it=="Add to Today"
                if(it=="Schedule for later" && date==null) date=LocalDate.now().plusDays(1)
            }
            Label("Subtasks")
            lines.forEachIndexed { index, line ->
                val name=line.removePrefix("✓ ")
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { CheckLine(name,line.startsWith("✓ ")) { done ->
                        steps=lines.toMutableList().apply { this[index]=if(done)"✓ $name" else name }.joinToString("\n")
                    } }
                    IconAction(Mark.Close,"Remove $name",{steps=lines.filterIndexed { i,_ -> i!=index }.joinToString("\n")})
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                OutlinedTextField(newStep,{newStep=it.take(120)},Modifier.weight(1f),label={Text("Add a step")},singleLine=true)
                IconAction(Mark.Plus,"Add step",{steps=(lines+newStep.trim()).joinToString("\n");newStep=""})
            }
            TaskShortcut(shortcut,destination) {type,value->shortcut=type;destination=value}
            if(!shortcutValid) Text("Finish the shortcut or select None.",color=Accent,fontSize=13.sp)
            if(documentFailure) Text("This document doesn’t allow lasting access. Choose another file or select None.",color=Accent)
            if(structure!=null) TextButton({structure(title)}) {Text("Suggest tasks with Aurelia Intelligence")}
            }
            if(at!=null && at<=System.currentTimeMillis() && recurrence==Repeat.None)
                Text("This reminder time has passed. Choose a future time to receive an alert.",color=Accent,fontSize=13.sp)
            Spacer(Modifier.height(12.dp))
            Primary("Save",::saveDraft,valid)
            if(!valid && compact && title.isNotBlank()) Text("Review More details to finish this task.",color=Muted)
            if (original != null && !suggestion) TextButton({ confirming=true }, Modifier.fillMaxWidth()) {
                Text("Delete task", color=MaterialTheme.colorScheme.tertiary)
            }
    }
    if (confirming && original != null) Confirmation("Delete task?", "“${original.title}” and its reminder will be removed.",
        "Delete", { confirming=false }) { delete(original) }
}

@Composable
fun DropChoice(selected: String, options: List<String>, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val tick=feedback()
    Box {
        OutlinedButton({ expanded=true }, Modifier.fillMaxWidth()) {
            Text(selected, Modifier.weight(1f)); Glyph(Mark.Chevron, 18.dp)
        }
        DropdownMenu(expanded, { expanded=false }) {
            options.forEach { DropdownMenuItem(text={ Text(it) }, onClick={ tick();expanded=false; select(it) }) }
        }
    }
}

@Composable
fun Confirmation(title: String, message: String, verb: String, close: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest=close, title={ Title(title, 25.sp) }, text={ Text(message) },
        confirmButton={ TextButton(accept) { Text(verb) } }, dismissButton={ TextButton(close) { Text("Cancel") } })
}

@Preview(widthDp=393, heightDp=760)
@Composable private fun TasksPreview() = AureliaTheme { TasksScreen(demoTasks(), false, {}, {}) }
