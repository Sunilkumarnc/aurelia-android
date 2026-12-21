package studio.aurelia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import studio.aurelia.domain.*
import studio.aurelia.intelligence.*

@Composable fun Intelligence(
    model:JournalViewModel,data:JournalState,initial:Request,seed:String,close:()->Unit,
    viewPlate:(String)->Unit,saved:()->Unit
) {
    if(!data.settings.nano)return
    var mode by rememberSaveable {mutableStateOf(initial)}
    val choices=if(initial==Request.Capture) Request.entries.filter { it!=Request.Focus && it!=Request.Wallpaper } else listOf(initial)
    val active=data.tasks.ranked(System.currentTimeMillis())
    val targets=if(mode==Request.Reschedule) active.filter {it.overdue(System.currentTimeMillis())} else active
    var selected by rememberSaveable(mode) {mutableStateOf(if(mode==Request.Focus)data.focus.taskId else targets.firstOrNull()?.id)}
    val subject=targets.find {it.id==selected}
    var input by rememberSaveable(mode) {mutableStateOf(seed)}
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf(false)}
    var draft by remember {mutableStateOf<Draft?>(null)}
    var review by remember {mutableStateOf<Task?>(null)}
    val scope=rememberCoroutineScope()
    fun dismiss() { if(review!=null) review=null else if(draft!=null)draft=null else close() }
    Dialog(::dismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        BackHandler {dismiss()}
        Surface(Modifier.fillMaxSize(),color=Ground) {
            val proposal=review
            if(proposal!=null) {
                key(proposal.id) {
                    TaskEditor(proposal,data.settings.clock24,{review=null},{edited->
                        val isNew=mode==Request.Capture
                        model.save(edited,isNew)
                        val remaining=(draft as? Draft.Tasks)?.proposed.orEmpty().filter {it.id!=edited.id}
                        review=null
                        if(remaining.isEmpty()) {close();saved()} else draft=Draft.Tasks(remaining)
                    },{},data.settings,suggestion=true)
                }
                return@Surface
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    IconAction(Mark.Back,"Back",::dismiss)
                    Label("Gemini Nano · on device")
                }
                Title("Aurelia Intelligence",30.sp)
                Text("Review and edit every suggestion before saving.",color=Muted)
                if(draft==null && !busy) {
                    if(choices.size>1) DropChoice(mode.title,choices.map {it.title}) {s->mode=choices.first {it.title==s};error=false}
                    else Label(mode.title)
                    val needsSubject=mode in setOf(Request.Steps,Request.Rewrite,Request.Reschedule)
                    val needsText=mode==Request.Capture || mode==Request.Wallpaper || (mode==Request.Focus && subject==null)
                    if(needsSubject) {
                        if(targets.isEmpty()) Text("No matching tasks right now.")
                        else {
                            val display=targets.mapIndexed {i,t->"${i+1}. ${t.title}"}
                            DropChoice(display.getOrNull(targets.indexOf(subject)) ?: "Choose a task",display) {selected=targets[display.indexOf(it)].id}
                        }
                    }
                    if(mode==Request.Focus && subject!=null) Text(subject.title)
                    if(needsText) {
                        OutlinedTextField(input,{input=it.take(1500)},Modifier.fillMaxWidth(),minLines=3,
                            label={Text(if(mode==Request.Wallpaper)"Describe a mood" else "What’s on your mind?")})
                        VoiceInput {input=(input+" "+it).trim().take(1500)}
                    }
                    if(mode==Request.Top) Text("Uses the titles, estimates, priorities, due times and energy levels of up to 18 open tasks.",color=Muted)
                    if(error)Text("No suggestion was available. Try simpler wording or continue manually.",color=Accent)
                    Primary("Suggest",{
                        busy=true;error=false
                        scope.launch {
                            try {
                                val result=model.suggest(mode,if(needsText) input else subject?.title.orEmpty(),
                                    if(mode==Request.Top)active else listOfNotNull(subject),data.focus.minutes)
                                draft=result;error=result==null
                                if(result is Draft.Text && subject!=null && mode!=Request.Focus) {
                                    val item=if(mode==Request.Rewrite)subject.copy(title=result.value.take(80))
                                        else subject.copy(steps=listOf(subject.steps,result.value).filter(String::isNotBlank).joinToString("\n"))
                                    draft=Draft.Tasks(listOf(item))
                                }
                            } finally {busy=false}
                        }
                    },(!needsSubject || subject!=null) && (!needsText || input.isNotBlank()) && (mode!=Request.Top || active.isNotEmpty()))
                } else if(busy) {
                    Text("Preparing a suggestion on this device…",color=Muted)
                } else when(val result=draft) {
                    is Draft.Tasks -> {
                        Label("Select a draft to review")
                        result.proposed.forEach {task->
                            TextButton({review=task},Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f)) {
                                    Text(task.title,fontFamily=Display,fontSize=21.sp)
                                    Text(listOfNotNull(task.category.name,task.priority.name,task.dueAt?.let {localTime(it,"MMM d · HH:mm")}).joinToString(" · "),color=Muted)
                                }
                                Glyph(Mark.Edit)
                            }
                            Rule()
                        }
                    }
                    is Draft.Top -> {
                        var ids by remember(result) {mutableStateOf(result.ids)}
                        Text("Choose up to three. Saving pins them for today without changing due dates.",color=Muted)
                        active.sortedByDescending {it.id in result.ids}.forEach {task->
                            CheckLine(task.title,task.id in ids,enabled=task.id in ids || ids.size<3){checked->
                                if(!checked)ids=ids-task.id else if(ids.size<3)ids=ids+task.id
                            }
                        }
                        Primary("Save today’s priorities",{model.top(ids);close()},ids.isNotEmpty())
                    }
                    is Draft.Text -> {
                        var line by remember(result) {mutableStateOf(result.value)}
                        OutlinedTextField(line,{line=it.take(160)},Modifier.fillMaxWidth(),label={Text("Focus intention")})
                        Primary("Save intention",{model.focusLine(line);close()},line.isNotBlank())
                    }
                    is Draft.Artwork -> {
                        var id by remember(result) {mutableStateOf(result.id)}
                        Artwork(plateById(id),Modifier.fillMaxWidth().height(265.dp))
                        DropChoice(plateById(id).title,collection.map {it.title}) {title->id=collection.first {it.title==title}.id}
                        Primary("Preview artwork",{close();viewPlate(id)})
                    }
                    null -> Unit
                }
                TextButton(close) {Text("Cancel")}
            }
        }
    }
}
