package studio.aurelia.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import studio.aurelia.domain.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable fun timeNow(interval: Long = 60_000L): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), interval, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(interval - value % interval)
            }
        }
    }.value
}
fun localTime(at: Long, pattern: String): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))

@Composable
fun TodayScreen(tasks: List<Task>, settings: Settings, toggle: (Task) -> Unit, add: () -> Unit,
                openPlate: () -> Unit, edit: (Task)->Unit = {},
                snooze:(Task,String)->Unit={_,_->},intention:(String)->Unit={},
                prioritize:(List<String>)->Unit={},
                capture:(String)->Unit={},openFocus:()->Unit={},planTomorrow:()->Unit={},focusMinutes:Int=25) {
    val now=timeNow()
    val today=now.local().toLocalDate()
    val plate=settings.currentPlate(now)
    val top=tasks.today(now).take(3)
    val next=top.firstOrNull() ?: tasks.ranked(now).firstOrNull()
    val reminderNow=remember(now,next?.reminderAt) {System.currentTimeMillis()}
    val line=settings.intention.takeIf {settings.intentionDay==null || settings.intentionDay==today.toEpochDay()}.orEmpty()
    val finished=tasks.count {it.completedAt?.local()?.toLocalDate()==today}
    val planned=tasks.count {it.active() && (it.pinnedDay==today.toEpochDay() || it.dueAt?.local()?.toLocalDate()?.let {d->d<=today}==true)}
    var changeIntention by rememberSaveable {mutableStateOf(false)}
    var choosing by rememberSaveable {mutableStateOf(false)}
    var snoozing by rememberSaveable {mutableStateOf(false)}
    var thought by rememberSaveable {mutableStateOf("")}
    val tick=feedback()
    fun saveThought() {if(thought.isNotBlank()) {tick();capture(thought.trim());thought=""}}
    if(choosing) Priorities(tasks,today,{choosing=false},prioritize)
    if(snoozing && next!=null) SnoozeDialog(settings.reminders,{snoozing=false}) {snoozing=false;snooze(next,it)}
    if(changeIntention) {
        var value by rememberSaveable {mutableStateOf(line)}
        AlertDialog({changeIntention=false},title={Title("Daily intention",25.sp)},text={
            OutlinedTextField(value,{value=it.take(100)},label={Text("What matters today?")},maxLines=3)
        },confirmButton={TextButton({tick();intention(value.trim());changeIntention=false}) {Text("Save")}},
            dismissButton={TextButton({changeIntention=false}) {Text("Cancel")}})
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val clockSize=with(LocalDensity.current) {((maxWidth-64.dp)/3.6f).toSp().value.coerceAtMost(76f).sp}
        Artwork(plate,Modifier.fillMaxWidth().height(330.dp),settings.depth)
        Box(Modifier.fillMaxWidth().height(350.dp).background(Brush.verticalGradient(
            listOf(Ink.copy(.48f),Ink.copy(.56f),Ground))))
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal=22.dp).padding(top=10.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Column {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Label("Today",Modifier.weight(1f),Paper)
                    IconButton(openPlate,Modifier.semantics {contentDescription="View artwork"}) {Glyph(Mark.Art,20.dp,Paper)}
                }
                Row(verticalAlignment=Alignment.Bottom) {
                    Text(localTime(now,if(settings.clock24)"HH:mm" else "h:mm"),fontFamily=Display,
                        fontSize=clockSize,lineHeight=clockSize*1.12,letterSpacing=(-3).sp,color=Paper)
                    if(!settings.clock24) Label(localTime(now,"a"),Modifier.padding(start=8.dp,bottom=12.dp),Paper)
                }
                Text(localTime(now,"EEEE, MMMM d"),fontSize=16.sp,color=Paper)
                TextButton({changeIntention=true},contentPadding=PaddingValues(vertical=6.dp)) {
                    Text(line.ifBlank {"Finish one meaningful thing with care."},fontFamily=Display,
                        fontStyle=FontStyle.Italic,fontSize=16.sp,color=Paper)
                }
            }
            GlassPanel(Modifier.fillMaxWidth(),backdrop=plate) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Label("Now")
                    if(next!=null) {
                        Text(next.title,Modifier.fillMaxWidth().clickable(role=Role.Button){edit(next)},
                            fontFamily=Display,fontSize=26.sp,lineHeight=32.sp)
                        Text(next.category.name,color=Muted,fontSize=13.sp)
                        next.dueAt?.let {due->
                            val reminder=next.reminderAt?.takeIf {it>reminderNow && it!=next.deliveredAt}
                            val minutes=reminder?.let {(it-reminderNow+59_999)/60_000}
                            val dueText=localTime(due,if(next.allDay)"EEE, MMM d" else if(settings.clock24)"EEE · HH:mm" else "EEE · h:mm a")
                            Text(if(minutes!=null && settings.reminders) "$dueText · reminder in ${if(minutes>=60) "${minutes/60}h ${minutes%60}m" else "${minutes}m"}"
                                else dueText,color=Muted,fontSize=13.sp)
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Button({tick();toggle(next)},Modifier.heightIn(min=48.dp)) {Glyph(Mark.Check,17.dp);Spacer(Modifier.width(8.dp));Text("Complete")}
                            Spacer(Modifier.weight(1f))
                            TextButton({snoozing=true}) {Text("Snooze")}
                        }
                    } else {
                        Title("Your day is clear.",26.sp)
                        Text("Make room for something meaningful, or leave a little space.",color=Muted,fontSize=14.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            TextButton(add) {Text("Add a task")}
                            TextButton(planTomorrow) {Text("Plan tomorrow")}
                        }
                    }
                }
            }
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Title("Your Top 3",25.sp,Modifier.weight(1f))
                    TextButton({choosing=true}) {Text("Choose")}
                }
                GlassPanel(Modifier.fillMaxWidth(),backdrop=plate) {
                    Column(Modifier.padding(horizontal=14.dp,vertical=6.dp)) {
                        if(top.isEmpty()) Text("Choose up to three things. The rest can wait.",
                            Modifier.padding(vertical=14.dp),fontSize=14.sp,color=Muted)
                        top.forEach {task->TaskLine(task,settings.clock24,{toggle(task)},open={edit(task)},divider=false,compact=true)}
                    }
                }
            }
            OutlinedTextField(thought,{thought=it.take(80)},Modifier.fillMaxWidth(),
                placeholder={Text("Add a thought…")},singleLine=true,
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={saveThought()}),
                trailingIcon={IconButton(::saveThought,enabled=thought.isNotBlank(),modifier=Modifier.semantics {contentDescription="Save thought to Inbox"}) {Glyph(Mark.Plus)}},
                shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            if(settings.focusEnabled) TextButton(openFocus,Modifier.fillMaxWidth()) {
                Glyph(Mark.Focus,20.dp);Spacer(Modifier.width(10.dp))
                Text("Focus for $focusMinutes min",Modifier.weight(1f));Glyph(Mark.Arrow,18.dp)
            }
            Text("$finished of ${finished+planned} complete today",color=Muted,fontSize=13.sp)
        }
    }
}

@Composable
fun TaskLine(task: Task, clock24: Boolean, complete: () -> Unit, edit: (() -> Unit)? = null,
             open: (() -> Unit)? = edit, divider:Boolean=true, displayedDue:Long?=task.dueAt,
             previewOccurrence:Boolean=false,compact:Boolean=false) {
    val tick=feedback()
    val stacked=LocalDensity.current.fontScale>1.35f
    val due: @Composable ()->Unit = {
        displayedDue?.let {
            val pattern=if(it.local().toLocalDate()==LocalDate.now() && !task.allDay) {if(clock24)"HH:mm" else "h:mm a"} else "MMM d"
            Text(localTime(it,pattern),if(stacked)Modifier else Modifier.padding(start=8.dp),color=Muted,fontSize=12.sp)
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min=if(compact)56.dp else 64.dp),verticalAlignment=Alignment.CenterVertically) {
        if(previewOccurrence) Box(Modifier.size(48.dp),contentAlignment=Alignment.CenterStart) {Glyph(Mark.Clock,21.dp,Muted)}
        else Box(Modifier.size(48.dp).toggleable(task.done,enabled=!task.archived,role=Role.Checkbox,onValueChange={tick();complete()})
            .semantics {contentDescription=task.title},contentAlignment=Alignment.CenterStart) {
            Box(Modifier.size(22.dp).border(1.dp,if(task.done)Accent else Muted,CircleShape),contentAlignment=Alignment.Center) {
                if(task.done) Glyph(Mark.Check,15.dp,Accent)
            }
        }
        Column(Modifier.weight(1f).heightIn(min=48.dp).then(if(open!=null)Modifier.clickable(onClickLabel="View ${task.title}",onClick=open) else Modifier)
            .padding(vertical=10.dp)) {
            Text(task.title,fontSize=16.sp,lineHeight=23.sp,color=if(task.done)Muted else Paper,
                textDecoration=if(task.done)TextDecoration.LineThrough else null)
            if(!compact) {
                val steps=task.steps.lines().filter(String::isNotBlank)
                val detail=when {
                    steps.isNotEmpty() -> "${steps.count {it.startsWith("✓ ")}}/${steps.size} steps"
                    task.priority!=Priority.Soft -> task.priority.label
                    task.focusedMinutes>0 -> "${task.focusedMinutes} min focused"
                    task.category!=Category.Personal -> task.category.name
                    else -> null
                }
                detail?.let {Text(it,fontSize=12.sp,color=Muted)}
            }
            if(stacked) due()
        }
        if(!stacked) due()
    }
    if(divider) HorizontalDivider(color=Hairline.copy(.35f),thickness=Dp.Hairline)
}

@Preview(widthDp=360,heightDp=740)
@Composable private fun TodayPreview() = AureliaTheme {TodayScreen(demoTasks(),Settings(),{},{},{})}
