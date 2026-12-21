package studio.aurelia.ui

import android.content.Context
import android.media.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import studio.aurelia.R
import studio.aurelia.domain.*
import java.util.Locale
import kotlin.math.*

fun quantity(value:Int, noun:String) = "$value $noun${if(value==1) "" else "s"}"

sealed interface FocusAction {
    data class Duration(val minutes: Int) : FocusAction
    data class BreakLength(val minutes:Int):FocusAction
    data class Reflection(val value:String,val rest:Boolean):FocusAction
    data object Credit:FocusAction
    data class Subject(val task: Task?) : FocusAction
    data class Sound(val sound: Ambience) : FocusAction
    data class Intention(val text:String) : FocusAction
    data object Begin : FocusAction
    data object Pause : FocusAction
    data object End : FocusAction
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(focus: FocusSession, tasks: List<Task>, zen: Boolean, setZen: (Boolean) -> Unit, action: (FocusAction) -> Unit,
                history:List<Entry> = emptyList(),enabled:Boolean=true,enable:()->Unit={},habit:(Task)->Unit={},edit:(Task)->Unit={},
                assistant:(@Composable ()->Unit)?=null) {
    val now = if (focus.deadline != null) timeNow(1000) else System.currentTimeMillis()
    val left = focus.remaining(now)
    val seconds = (left + 999) / 1000
    val complete = focus.started && left == 0L
    val subject = if (focus.resting) "Time for a break" else if (focus.started) focus.subject else tasks.find { it.id == focus.taskId && it.active() }?.title.orEmpty()
    val status = when {
        complete -> if(focus.resting) "Break complete" else "Session complete"
        focus.started && focus.pausedMillis!=null -> "Paused"
        focus.resting -> "Break"
        focus.deadline!=null -> "In session"
        else -> "Ready"
    }
    var editDuration by rememberSaveable { mutableStateOf(false) }
    var choosingTask by rememberSaveable { mutableStateOf(false) }
    var end by rememberSaveable { mutableStateOf(false) }
    var restLength by rememberSaveable {mutableStateOf(false)}
    var intentionEditor by rememberSaveable {mutableStateOf(false)}
    var current by rememberSaveable {mutableStateOf("Timer")}
    var more by remember {mutableStateOf(false)}
    var sound by rememberSaveable {mutableStateOf(false)}
    var reflection by rememberSaveable(focus.deadline) {mutableStateOf("Progressed")}
    LaunchedEffect(focus.started) { if(focus.started) current="Timer" }
    LaunchedEffect(complete,focus.deadline) { if(complete && !focus.resting)action(FocusAction.Credit) }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=22.dp, vertical=10.dp),
        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=if (zen) Arrangement.Center else Arrangement.Top) {
        if (!zen) {
            Header("04", "BE HERE NOW", if(current=="Timer")"Focus" else current) {
                Box {
                    IconButton({more=true},Modifier.semantics {contentDescription="More focus options"}) {Glyph(Mark.More)}
                    DropdownMenu(more,{more=false}) {
                        listOf("Timer","History","Habits","Break length").forEach {choice->
                            DropdownMenuItem(text={Text(choice)},onClick={more=false;if(choice=="Break length")restLength=true else current=choice})
                        }
                    }
                }
            }
            if(current!="Timer") TextButton({current="Timer"}) {Text("Back to focus")}
            if(current=="Habits") { Habits(tasks,habit,edit); return@Column }
            if(current=="History") {
                val logs=history.filter {it.kind=="Focus"}
                if(logs.isEmpty()) Text("Completed sessions will appear here.",Modifier.padding(vertical=18.dp),color=Muted)
                logs.forEach {entry->
                    Column(Modifier.fillMaxWidth().padding(vertical=15.dp)) {
                        Label(localTime(entry.stamp,"MMM d, yyyy")+" · ${entry.minutes} min")
                        Text(entry.subject.ifBlank {"Open focus"},fontFamily=Display,fontSize=21.sp)
                        if(entry.detail.isNotBlank()) Text(entry.detail,color=Muted)
                    }
                    Rule()
                }
                return@Column
            }
            if(!enabled && !focus.started) {
                Text("Make room for one task at a time.",Modifier.padding(vertical=22.dp),fontFamily=Display,fontSize=23.sp)
                Primary("Enable focus timer",enable);return@Column
            }
        }
        Spacer(Modifier.height(if (zen) 64.dp else 12.dp))
        if(!focus.started) {
            Title("What deserves your attention?",32.sp)
            Spacer(Modifier.height(22.dp))
            TextButton({choosingTask=true},Modifier.fillMaxWidth().heightIn(min=64.dp)) {
                Text(subject.ifBlank {"Choose a task"},Modifier.weight(1f),fontFamily=Display,fontSize=23.sp)
                Glyph(Mark.Chevron,18.dp)
            }
            Spacer(Modifier.height(14.dp))
            val tick=feedback()
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("10 min","25 min","50 min").forEach {choice->
                    val selected="${focus.minutes} min"==choice
                    FilterChip(selected,{tick();action(FocusAction.Duration(choice.substringBefore(' ').toInt()))},{Text(choice)},
                        shape=androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                        colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Accent,selectedLabelColor=Ink),
                        border=BorderStroke(1.dp,if(selected)Accent else Hairline))
                }
            }
            TextButton({editDuration=true}) {Text("Custom · ${quantity(focus.minutes,"minute")}",color=Muted)}
            Label("Ready")
        } else {
        GlassPanel(Modifier.sizeIn(maxWidth=236.dp).fillMaxWidth().aspectRatio(1f),shape=androidx.compose.foundation.shape.CircleShape) {
        Box(Modifier.fillMaxSize(), contentAlignment=Alignment.Center) {
            val gold = Accent
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension/2 - 3.dp.toPx()
                drawCircle(Brush.radialGradient(listOf(Wine.copy(.37f), Color.Transparent), radius=r), r)
                drawCircle(Hairline, r, style=Stroke(1.dp.toPx()))
                repeat(60) { i ->
                    val a = i*PI/30; val major = i%5==0
                    fun at(d: Float) = Offset(center.x + sin(a).toFloat()*d, center.y - cos(a).toFloat()*d)
                    drawLine(if (i < 60f * left / focus.durationMillis || !focus.started) gold else Hairline,
                        at(r-5.dp.toPx()), at(r-(if (major) 14.dp else 9.dp).toPx()), 1.dp.toPx())
                }
            }
            Column(Modifier.padding(horizontal=25.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Glyph(Mark.Focus, 17.dp, Accent); Spacer(Modifier.height(4.dp))
                val clockSize=with(LocalDensity.current) { (if(seconds>=6000) 46.dp else 56.dp).toSp().value.coerceAtMost(48f).sp }
                Text(String.format(Locale.getDefault(), "%02d:%02d", seconds/60, seconds%60),
                    Modifier.clearAndSetSemantics {
                        contentDescription="${quantity((seconds/60).toInt(),"minute")} and ${quantity((seconds%60).toInt(),"second")} remaining"
                    },
                    fontFamily=Display,fontSize=clockSize,letterSpacing=(-2).sp,maxLines=1)
                Text(status.uppercase(),color=Accent,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,
                    textAlign=TextAlign.Center,fontSize=11.sp,lineHeight=15.sp,letterSpacing=1.sp)
            }
        }
        }
        }
        Spacer(Modifier.height(20.dp))
        if (focus.started || zen) Text(subject.ifBlank { "Open focus" }, fontFamily=Display, fontSize=21.sp)
        if(!focus.resting && focus.intention.isNotBlank() && (focus.taskId==null || subject.isNotBlank()))
            Text(focus.intention,Modifier.padding(vertical=8.dp),fontFamily=Display,color=Muted,fontSize=17.sp)
        Spacer(Modifier.height(18.dp))
        if(complete && !focus.resting && focus.gateApp==null) {
            Label("How did it go?")
            DropChoice(reflection,listOf("Finished","Progressed","Need another session")) {reflection=it}
            if(reflection=="Finished" && focus.taskId!=null) {
                val unchanged=tasks.any { it.id==focus.taskId && it.active() && it.dueAt==focus.taskDue }
                Text(if(unchanged)"Saving also completes the selected task." else "The original task has changed. Only this session will be saved.",
                    fontSize=13.sp,color=Muted)
            }
            Primary("Save & start ${focus.breakMinutes}-minute break",{action(FocusAction.Reflection(reflection,true));setZen(false)})
            TextButton({action(FocusAction.Reflection(reflection,false));setZen(false)}) {
                Text(if(reflection=="Need another session") "Save & begin again" else "Save & finish")
            }
        } else Primary(when { complete -> if(focus.resting)"Finish break" else "Finish focus"; focus.deadline!=null -> if(focus.resting)"Pause break" else "Pause focus"
            focus.started -> if(focus.resting)"Resume break" else "Resume focus"; else -> "Start focus" }, {
            if(complete) setZen(false)
            action(when { complete -> FocusAction.End; focus.deadline!=null -> FocusAction.Pause; else -> FocusAction.Begin })
        })
        if (zen || focus.started) Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.Center,
            verticalAlignment=Alignment.CenterVertically) {
            TextButton({ setZen(!zen) }) { Text(if (zen) "Show controls" else "Hide distractions") }
            if (!zen && !complete) TextButton({ end=true }) { Text("End session") }
        }
        if (!zen) {
            if(!focus.started) {
                TextButton({intentionEditor=true}) {Text(if(focus.intention.isBlank())"Set a focus intention" else "Edit focus intention")}
                assistant?.invoke()
            }
            if (!complete && !focus.resting && focus.gateApp==null) {
                TextButton({sound=true}) {Text("Ambience · ${focus.ambience.name}",color=Muted)}
            }
            if (!focus.started) TextButton({ setZen(true) }) { Text("Hide distractions") }
        }
    }
    if(sound) ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={sound=false}) {
        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Title("A quieter space",27.sp)
            Text("Sound plays only while Aurelia is visible.",color=Muted)
            Choices(Ambience.entries.map {it.name},focus.ambience.name) {action(FocusAction.Sound(Ambience.valueOf(it)))}
            TextButton({sound=false}) {Text("Done")}
        }
    }
    if(intentionEditor) {
        var line by rememberSaveable {mutableStateOf(focus.intention)}
        AlertDialog({intentionEditor=false},title={Title("Focus intention",25.sp)},text={
            OutlinedTextField(line,{line=it.take(160)},Modifier.fillMaxWidth(),label={Text("What will you work on?")},maxLines=4)
        },confirmButton={TextButton({action(FocusAction.Intention(line));intentionEditor=false}){Text("Save")}},
            dismissButton={TextButton({intentionEditor=false}){Text("Cancel")}})
    }
    if (end) Confirmation("End this session?", "The current timer will be cleared.", "End session", { end=false }) { end=false; action(FocusAction.End) }
    if (choosingTask) AlertDialog(onDismissRequest={ choosingTask=false }, title={ Title("Choose a task", 26.sp) }, text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ choosingTask=false; action(FocusAction.Subject(null)) }) { Text("Open focus · no task") }
            tasks.filter(Task::active).forEach { task ->
                TextButton({ choosingTask=false; action(FocusAction.Subject(task)) }) { Text(task.title) }
            }
        }
    }, confirmButton={ TextButton({ choosingTask=false }) { Text("Close") } })
    if (editDuration) {
        var input by rememberSaveable { mutableStateOf(focus.minutes.toString()) }
        val minutes = input.toIntOrNull()
        AlertDialog(onDismissRequest={ editDuration=false }, title={ Title("Session length", 25.sp) }, text={
            OutlinedTextField(input, { input=it.filter(Char::isDigit).take(3) }, singleLine=true, label={ Text("Minutes · 1 to 180") },
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        }, confirmButton={ TextButton({ minutes?.let { action(FocusAction.Duration(it)) }; editDuration=false }, enabled=minutes in 1..180) { Text("Save") } },
            dismissButton={ TextButton({ editDuration=false }) { Text("Cancel") } })
    }
    if(restLength) {
        var value by rememberSaveable {mutableStateOf(focus.breakMinutes.toString())}
        AlertDialog({restLength=false},title={Title("Break length",25.sp)},text={NumberField(value,"Minutes · 1–60"){value=it}},
            confirmButton={TextButton({action(FocusAction.BreakLength(value.toInt()));restLength=false},enabled=value.toIntOrNull() in 1..60){Text("Save")}},
            dismissButton={TextButton({restLength=false}) {Text("Cancel")}})
    }
}
@Composable private fun Habits(tasks:List<Task>,save:(Task)->Unit,edit:(Task)->Unit) {
    val today=java.time.LocalDate.now()
    Column(Modifier.fillMaxWidth().padding(top=20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Choose a daily habit. Reminders start off and are always silent.",color=Muted)
        listOf("Water","Walk","Read","Exercise","Meditate").forEach { name->
            val active=tasks.firstOrNull {it.active() && it.habit && it.title==name}
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(name,Modifier.weight(1f),fontFamily=Display,fontSize=21.sp)
                if(active!=null) {
                    Text(if(active.dueAt?.local()?.toLocalDate()?.isAfter(today)==true)"Tomorrow" else "Today",color=Muted)
                    TextButton({edit(active)}) { Text("Manage") }
                } else TextButton({save(Task(title=name,habit=true,category=Category.Health,energy=Energy.Quick,
                    estimate=5,recurrence=Repeat.Daily,dueAt=today.at(java.time.LocalTime.of(9,0)),allDay=true))}) {Text("Add")}
            }
            Rule()
        }
    }
}
@Composable
fun SessionAudio(session: FocusSession) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val running = foreground && session.deadline != null && !session.resting && session.ambience != Ambience.Silent
    val playing = running && session.remaining(if (running) timeNow(1000L) else System.currentTimeMillis()) > 0L
    DisposableEffect(playing, session.ambience) {
        if (!playing) return@DisposableEffect onDispose {}
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val resource = if (session.ambience==Ambience.Rain) R.raw.rain else R.raw.library
        val player = MediaPlayer.create(context, resource, attrs, AudioManager.AUDIO_SESSION_ID_GENERATE)
        var active = true
        var resumeOnGain = true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                if (active && player != null) when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnGain) { player.setVolume(.65f,.65f); player.start() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player.setVolume(.12f,.12f)
                    AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        resumeOnGain = change != AudioManager.AUDIOFOCUS_LOSS
                        if (player.isPlaying) player.pause()
                    }
                }
            }.build()
        if (player != null && audio.requestAudioFocus(request)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            player.isLooping=true; player.setVolume(.65f,.65f); player.start()
        }
        onDispose { active=false; audio.abandonAudioFocusRequest(request); player?.release() }
    }
}

@Preview(widthDp=393, heightDp=760)
@Composable private fun FocusPreview() = AureliaTheme { FocusScreen(FocusSession(), demoTasks(), false, {}, {}) }
