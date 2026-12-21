package studio.aurelia.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import studio.aurelia.domain.*
import studio.aurelia.gates.*
import java.time.LocalDateTime
import java.util.Locale

@Composable private fun AppLogo(app:GateApp) {
    val bitmap=remember(app){app.icon.toBitmap(120,120).asImageBitmap()}
    Image(bitmap,contentDescription=null,modifier=Modifier.size(40.dp))
}

@Composable fun GateSettings(data:JournalState,model:JournalViewModel,back:()->Unit,open:(String)->Unit) {
    val context=LocalContext.current
    val access=remember {GateAccess(context)}
    var allowed by remember {mutableStateOf(false)}
    var selected by rememberSaveable {mutableStateOf<String?>(null)}
    var error by remember {mutableStateOf("")}
    var installed by remember {mutableStateOf<List<GateApp>?>(null)}
    var usage by remember {mutableStateOf<Map<String,Long>?>(null)}
    val scope=rememberCoroutineScope()
    val active=data.settings.gatesEnabled
    LifecycleResumeEffect(active) {
        allowed=access.hasUsageAccess()
        usage=null
        val lookup=scope.launch {installed=if(active) withContext(Dispatchers.IO) { access.installed() } else emptyList()}
        onPauseOrDispose {lookup.cancel()}
    }
    val selectedApp=installed?.find { it.id==selected }
    fun close() { if(selected!=null)selected=null else back() }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconAction(Mark.Back,"Back",{close()});Spacer(Modifier.width(8.dp));Title("Intent Gates",30.sp)
        }
        Text("A pause before you open an app from an Aurelia shortcut. You can always skip. Original app icons, notifications and Recent apps still work normally.",color=Muted)
        SettingLine("Enable Intent Gates","Check for supported entertainment apps and save pause choices and outcomes on this device.",active) {
            model.setting(Preference.Gates,it);selected=null
        }
        if(active && selectedApp!=null) {
            key(selectedApp.id) {
                RuleEditor(selectedApp,data.rules.find { it.app==selectedApp.id },data.tasks) {rule->
                    model.gate(rule);selected=null
                }
            }
            return@Column
        }
        if(active) {
            Label("Your shortcuts")
            Text("Use Pin to place a pause shortcut on your home screen. Session limits send a quiet check-in if notifications are allowed. They never close another app.",color=Muted,fontSize=14.sp)
            data.rules.forEach {rule->
                val app=installed?.find {it.id==rule.app}
                Row(verticalAlignment=Alignment.CenterVertically) {
                    if(app!=null) AppLogo(app)
                    Column(Modifier.weight(1f).padding(horizontal=8.dp)) {
                        Text(rule.name,fontFamily=Display,fontSize=20.sp)
                        Text("${rule.action.label} · ${rule.schedule.label}" +
                            if(rule.action==GateAction.Limit) " · ${quantity(rule.limit,"minute")}" else "",fontSize=12.sp,color=Muted)
                    }
                    TextButton({model.gate(rule,true)}) {Text("Remove")}
                }
                if(app!=null) Row {
                    TextButton({open(rule.app)}) {Text("Open")}
                    TextButton({selected=rule.app}) {Text("Edit")}
                    TextButton({error=if(access.pin(rule))"" else "This launcher does not support pinning. Open the app here instead."}) {Text("Pin")}
                }
                Rule()
            }
            if(error.isNotEmpty()) Text(error,color=Muted)
            Label("Choose an app")
            Text("Only supported entertainment apps are listed. Essential, financial, security and accessibility apps are excluded.",color=Muted,fontSize=13.sp)
            val available=installed.orEmpty().filter {app->data.rules.none { it.app==app.id }}
            if(installed==null) Text("Checking installed apps…",color=Muted)
            else if(available.isEmpty()) Text("No additional supported apps on this device.",color=Muted)
            available.forEach {app->
                TextButton({selected=app.id},Modifier.fillMaxWidth()) {
                    AppLogo(app);Spacer(Modifier.width(12.dp));Text(app.name,Modifier.weight(1f));Glyph(Mark.Plus)
                }
            }
        }
        Rule()
        Label("Usage Access · ${if(allowed)"Allowed" else "Off"}")
        Text("Optional. Android grants access to app-use statistics. When you tap Show usage, Aurelia reads foreground minutes for your selected apps today. It does not store those totals, read screen content, or use accessibility services.",color=Muted,fontSize=14.sp)
        TextButton({runCatching {context.startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS))}
            .onFailure {error="Usage Access settings unavailable."}}) {Text(if(allowed)"Manage Usage Access" else "Review Usage Access")}
        if(error.isNotEmpty() && !active)Text(error,color=Muted)
        if(allowed && active && data.rules.isNotEmpty()) {
            TextButton({scope.launch {usage=withContext(Dispatchers.IO){access.usage(data.rules.map { it.app }.toSet())}}}) {Text("Show usage")}
            usage?.let {times-> data.rules.forEach {Text("${it.name} · ${times[it.app] ?: 0} min today")} }
        }
        Rule()
        Label("Private insights")
        val entries=data.history.filter {it.kind.startsWith("Gate/")}
        val pauses=entries.filter {it.kind!="Gate/skip"}
        Text("${quantity(pauses.size,"intentional pause")} · ${data.history.filter {it.kind=="Focus"}.sumOf {it.minutes}} focus min")
        Text("Estimated time redirected: ${pauses.sumOf {it.minutes}} min",fontFamily=Display,fontSize=19.sp)
        Text("Estimate counts whole minutes spent on a pause before continuing.",fontSize=13.sp,color=Muted)
        val most=entries.groupingBy {it.subject}.eachCount().entries.sortedByDescending {it.value}.take(3)
        if(most.isNotEmpty()) Label("Most gated")
        most.forEach { Text("${it.key} · ${it.value}") }
        val reasons=entries.filter {it.kind=="Gate/skip" && it.detail.isNotBlank()}
        if(reasons.isNotEmpty()) Label("Skip reasons")
        reasons.take(10).forEach {Text("${it.subject} · ${it.detail}",color=Muted)}
    }
}

@Composable private fun RuleEditor(app:GateApp,old:GateRule?,tasks:List<Task>,save:(GateRule)->Unit) {
    var action by rememberSaveable {mutableStateOf(old?.action ?: GateAction.Wait)}
    var schedule by rememberSaveable {mutableStateOf(old?.schedule ?: GateSchedule.Always)}
    var start by rememberSaveable {mutableIntStateOf(old?.start ?: 540)}
    var end by rememberSaveable {mutableIntStateOf(old?.end ?: 1020)}
    var focus by rememberSaveable {mutableIntStateOf(old?.focus ?: 5)}
    var limit by rememberSaveable {mutableStateOf((old?.limit ?: 10).toString())}
    var task by rememberSaveable {mutableStateOf(old?.task.orEmpty())}
    val context=LocalContext.current
    Row(verticalAlignment=Alignment.CenterVertically) {AppLogo(app);Spacer(Modifier.width(12.dp));Title(app.name,24.sp)}
    Label("Before entering")
    DropChoice(action.label,GateAction.entries.map {it.label}) {s->action=GateAction.entries.first {it.label==s}}
    when(action) {
        GateAction.Task -> {
            if(tasks.none(Task::active))Text("Add a task first or choose a different pause.")
            tasks.filter(Task::active).forEach {item->CheckLine(item.title,task==item.id) {task=item.id}}
        }
        GateAction.Wait -> Text("Wait 30 seconds and put your intention into words. You can skip at any time.",color=Muted)
        GateAction.Focus -> Choices(listOf("5","10","25").map {"$it min"},"$focus min") {focus=it.substringBefore(" ").toInt()}
        GateAction.Limit -> {
            Choices(listOf("5 min","10 min","20 min","Custom"),if(limit in listOf("5","10","20"))"$limit min" else "Custom") {
                limit=it.substringBefore(" ").toIntOrNull()?.toString().orEmpty()
            }
            NumberField(limit,"Session minutes · 1–180") {limit=it}
        }
    }
    Label("Schedule")
    DropChoice(schedule.label,GateSchedule.entries.map {it.label}) {s->schedule=GateSchedule.entries.first {it.label==s}}
    when(schedule) {
        GateSchedule.Custom->Row {
            fun clock(value:Int,change:(Int)->Unit)=TimePickerDialog(context,{_,h,m->change(h*60+m)},value/60,value%60,true).show()
            TextButton({clock(start){start=it}}) {Text("From ${hourText(start)}")}
            TextButton({clock(end){end=it}}) {Text("Until ${hourText(end)}")}
        }
        GateSchedule.Work-> Text("Monday–Friday, 9 AM to 5 PM.",color=Muted)
        GateSchedule.Evening->Text("Every day, 6 PM to midnight.",color=Muted)
        else -> Unit
    }
    Primary("Save pause",{
        save(GateRule(app.id,app.name,action,task,focus,limit.toIntOrNull() ?: 10,schedule,start,end))
    },(action!=GateAction.Task || tasks.any {it.id==task && it.active()}) &&
        (action!=GateAction.Limit || limit.toIntOrNull() in 1..180) && (schedule!=GateSchedule.Custom || start!=end))
}
private fun hourText(value:Int)=String.format(Locale.getDefault(),"%02d:%02d",value/60,value%60)

@Composable fun GateScreen(id:String,data:JournalState,model:JournalViewModel,close:()->Unit) {
    val context=LocalContext.current
    val access=remember {GateAccess(context)}
    val rule=data.rules.find {it.app==id}
    val app=remember(id){access.resolve(id)}
    if(rule==null || app==null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
            Title("Shortcut unavailable",30.sp)
            Text("This pause is no longer configured or the app is unavailable.")
            TextButton(close) {Text("Return to Aurelia")}
        }
        return
    }
    val opened=rememberSaveable(id) {android.os.SystemClock.elapsedRealtime()}
    val now=timeNow(1000)
    val elapsed=((android.os.SystemClock.elapsedRealtime()-opened).coerceAtLeast(0)/1000).toInt()
    var reason by rememberSaveable {mutableStateOf("")}
    var intention by rememberSaveable {mutableStateOf("")}
    var skipping by rememberSaveable {mutableStateOf(false)}
    var failed by rememberSaveable {mutableStateOf(false)}
    val began=data.focus.gateApp==id
    val task=data.tasks.find {it.id==rule.task && it.active()}
    fun cancelTimer() {if(began) model.leaveGate(id)}
    BackHandler {cancelTimer();close()}
    fun enter(kind:String,minutes:Int=0) {
        if(!access.launch(id)) { failed=true;return }
        cancelTimer()
        if(kind.isNotEmpty()) model.gatePass(rule,kind,if(kind=="skip") reason else "",minutes,
            if(kind=="focus") rule.focus else (elapsed/60).coerceAtMost(30))
        close()
    }
    val automatic=rememberSaveable(id) { !data.settings.gatesEnabled || rule.until>now || !rule.applies(LocalDateTime.now()) }
    LaunchedEffect(automatic) {if(automatic) enter("")}
    if(automatic && !failed)return
    Box(Modifier.fillMaxSize()) {
        Artwork(data.settings.currentPlate(now),Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().background(Ink.copy(.58f)).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.Center) {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        AppLogo(app);Spacer(Modifier.width(10.dp));Text(app.name,Modifier.weight(1f))
                        TextButton({enter("skip")}) {Text("Skip once")}
                    }
                    Title("Pause before you enter.",33.sp)
                    Label(rule.action.label)
                    when(rule.action) {
                        GateAction.Wait -> {
                            OutlinedTextField(intention,{intention=it.take(120)},Modifier.fillMaxWidth(),label={Text("I’m opening this to…")})
                            Primary(if(elapsed<30)"Continue in ${30-elapsed}s" else "Continue",{enter("wait")},elapsed>=30 && intention.isNotBlank())
                        }
                        GateAction.Task -> if(task==null) Primary("Continue",{enter("task")}) else {
                            Text(task.title)
                            Primary("Complete & continue",{model.toggle(task);enter("task")})
                        }
                        GateAction.Focus -> {
                            val finished=began && data.focus.started && data.focus.remaining(now)==0L
                            if(finished) Primary("Continue",{enter("focus")})
                            else if(data.focus.started) {
                                if (began) {
                                    val seconds = (data.focus.remaining(now)+999)/1000
                                    Title(String.format(Locale.getDefault(),"%02d:%02d",seconds/60,seconds%60),40.sp)
                                    Text("Skipping or going back ends this timer. Your usual focus settings are kept.",color=Muted)
                                    if (data.focus.pausedMillis != null) TextButton({model.focus(FocusAction.Begin)}) {Text("Resume")}
                                } else {
                                    Text("A timer is already in progress.")
                                    TextButton(close) {Text("Return to Aurelia")}
                                }
                            } else Primary("Start focus · ${rule.focus} min",{model.gateFocus(rule)})
                        }
                        GateAction.Limit -> Primary("Use for ${rule.limit} ${if(rule.limit==1) "minute" else "minutes"}",{enter("limit",rule.limit)})
                    }
                    if(rule.action!=GateAction.Limit || rule.limit!=5)
                        OutlinedButton({enter("limit",5)},Modifier.fillMaxWidth()) {Text("Use for 5 minutes")}
                    if(failed) Text("Unable to launch this app.")
                    if(skipping) {
                        OutlinedTextField(reason,{reason=it.take(120)},label={Text("Optional skip reason")})
                        TextButton({enter("skip")}) {Text("Skip once")}
                    } else TextButton({skipping=true}) {Text("Add a skip reason")}
                    TextButton({cancelTimer();model.setting(Preference.Gates,false);close()}) {Text("Disable Intent Gates")}
                }
            }
        }
    }
}
