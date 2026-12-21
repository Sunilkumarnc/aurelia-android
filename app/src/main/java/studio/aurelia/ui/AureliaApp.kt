package studio.aurelia.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import studio.aurelia.art.previewIntent
import studio.aurelia.domain.*
import studio.aurelia.intelligence.Request
import studio.aurelia.reminders.*
import kotlinx.coroutines.launch

private enum class Page(val mark: Mark) { Today(Mark.Today), Tasks(Mark.Tasks), Wallpapers(Mark.Art), Focus(Mark.Focus), Settings(Mark.Settings) }

@Composable
fun AureliaApp(model: JournalViewModel, destination: String?, consumed: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val data = state
    AureliaTheme(data?.settings?.warm ?: true,data?.settings?.look ?: Appearance()) {
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment=Alignment.Center) { Glyph(Mark.Sun, 46.dp, Accent) }
            return@AureliaTheme
        }
        if(data.settings.use.isEmpty()) {
            Welcome(model::onboarding)
            return@AureliaTheme
        }
        var page by rememberSaveable { mutableStateOf(Page.Today) }
        var plateId by rememberSaveable { mutableStateOf<String?>(null) }
        var editing by rememberSaveable { mutableStateOf(false) }
        var editId by rememberSaveable { mutableStateOf<String?>(null) }
        var detailId by rememberSaveable {mutableStateOf<String?>(null)}
        var plannerFilter by rememberSaveable {mutableStateOf(TaskFilter.Inbox)}
        var quick by rememberSaveable { mutableStateOf(false) }
        var initialDay by rememberSaveable {mutableStateOf<Long?>(null)}
        var zen by rememberSaveable { mutableStateOf(false) }
        var gateId by rememberSaveable {mutableStateOf<String?>(null)}
        var suggest by rememberSaveable {mutableStateOf<Request?>(null)}
        var seed by rememberSaveable {mutableStateOf("")}
        val available by model.available.collectAsStateWithLifecycle()
        val enabled=available && data.settings.nano
        val saved = rememberSaveableStateHolder()
        val snack = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        LifecycleResumeEffect(model) {
            model.checkIntelligence()
            onPauseOrDispose {}
        }
        fun navigate(to: Page) { page=to; plateId=null; zen=false; editing=false; gateId=null;suggest=null;seed="";detailId=null }
        fun openPlanner(filter:TaskFilter) {
            plannerFilter=filter
            saved.removeState(Page.Tasks.name)
            navigate(Page.Tasks)
        }
        val editor: (Task?) -> Unit = { detailId=null;editId=it?.id; quick=false;initialDay=null; editing=true }
        val details: (Task) -> Unit = {detailId=it.id}
        val archive: (Task) -> Unit = {model.save(it.copy(archived=!it.archived),false)}
        val start: (Task) -> Unit = {task->
            if (!data.focus.started) model.startFocus(task)
            else if (data.focus.taskId!=task.id) scope.launch {snack.showSnackbar("A timer is already in progress.")}
            navigate(Page.Focus)
        }
        val capture:()->Unit={editor(null);quick=true}
        LaunchedEffect(destination) {
            if(destination!=null) {
                navigate(Page.Today)
                when(destination) {
                    "capture" -> capture()
                    "focus" -> navigate(Page.Focus)
                    "today" -> Unit
                    else -> if(destination.startsWith("gate:")) gateId=destination.substringAfter(':')
                        else data.tasks.find { it.id==destination }?.let(details)
                }
                consumed()
            }
        }
        LaunchedEffect(model) { model.completed.collect { item ->
            snack.currentSnackbarData?.dismiss()
            if(snack.showSnackbar("Task completed","Undo",duration=SnackbarDuration.Short)==SnackbarResult.ActionPerformed) model.undo(item)
        } }
        LaunchedEffect(model) { model.messages.collect { snack.showSnackbar(it) } }
        LaunchedEffect(data.focus.deadline) {
            data.focus.deadline?.let {
                kotlinx.coroutines.delay((it-System.currentTimeMillis()).coerceAtLeast(0))
                model.focus(FocusAction.Credit)
            }
        }
        SessionAudio(data.focus)
        if(gateId!=null) {
            BackHandler {gateId=null}
            GateScreen(requireNotNull(gateId),data,model) {gateId=null}
            return@AureliaTheme
        }
        BackHandler(editing || plateId != null || zen || page != Page.Today) {
            when { editing -> editing=false; plateId!=null -> plateId=null; zen -> zen=false; else -> navigate(Page.Today) }
        }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    val detail = plateId
                    if (editing) {
                        val original = data.tasks.find { it.id == editId }
                        if (editId == null || original != null) key(editId,quick) {TaskEditor(original, data.settings.clock24,
                            { editing=false }, { model.save(it, editId==null); editing=false },
                            { model.delete(it); editing=false },data.settings,quick,
                             structure=if(enabled){{text -> seed=text;suggest=Request.Capture}} else null,initialDay=initialDay)}
                        else LaunchedEffect(editId) { editing=false }
                    } else if (detail != null) {
                        val plate = plateById(detail)
                        PlateScreen(plate, data.settings, { plateId=null }, { model.favorite(detail) }, {
                            model.select(detail); navigate(Page.Today)
                         },{model.download(plate,it)},daily={model.appearance(data.settings.look.copy(rotation=Rotation.Daily))}) { depth,target ->
                            if (depth) {
                                try { context.startActivity(previewIntent(context, plate)) }
                                catch (_: ActivityNotFoundException) { scope.launch { snack.showSnackbar("Live wallpaper preview is unavailable on this device. Choose Still instead.") } }
                                catch (_: SecurityException) { scope.launch { snack.showSnackbar("Wallpaper changes are restricted on this device.") } }
                            } else model.still(plate,target)
                        }
                    } else saved.SaveableStateProvider(page.name) {
                        when (page) {
                             Page.Today -> TodayScreen(data.tasks, data.settings, model::toggle, capture,
                                 { plateId=data.settings.currentPlate(System.currentTimeMillis()).id },
                                 details,model::snooze,model::intention,model::top,
                                 model::captureThought,{navigate(Page.Focus)},
                                 {editor(null);initialDay=java.time.LocalDate.now().plusDays(1).toEpochDay()},
                                 if(data.focus.started) 25 else data.focus.minutes)
                             Page.Tasks -> TasksScreen(data.tasks, data.settings.clock24, model::toggle, editor,
                                archive,{model.save(it,false)},data.history,model::closeout,
                                if(enabled){{TextButton({suggest=Request.Capture}) {Text("Aurelia Intelligence")}}} else null,
                                 details,plannerFilter,model::snooze)
                            Page.Wallpapers -> GalleryScreen(data.settings,
                                 if(enabled){{TextButton({suggest=Request.Wallpaper}) {Text("Match a mood")}}} else null,model::favorite) { plateId=it.id }
                            Page.Focus -> FocusScreen(data.focus, data.tasks, zen, { zen=it }, model::focus,data.history,
                                data.settings.focusEnabled,{model.setting(Preference.Focus,true)},{model.save(it,true)}, editor,
                                if(enabled){{TextButton({suggest=Request.Focus}) {Text("Suggest a focus intention")}}} else null)
                             Page.Settings -> SettingsRoute(data,model,{navigate(Page.Wallpapers)}) {gateId=it}
                        }
                    }
                }
                if (!zen && !editing) BottomBar(page) { navigate(it) } else if (zen) Spacer(Modifier.navigationBarsPadding())
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom=66.dp))
        }
        if(enabled) suggest?.let {request->
            Intelligence(model,data,request,seed,{suggest=null;seed=""},{plateId=it},{editing=false})
        }
        data.tasks.find {it.id==detailId}?.let {task->
            TaskDetails(task,data.settings,{detailId=null},{editor(task)},{detailId=null;model.toggle(task)},
                {start(task)},{choice->detailId=null;model.snooze(task,choice)},
                {i,line->model.step(task.id,i,line)},{detailId=null;archive(task)})
        }
    }
}

@Composable
private fun BottomBar(page: Page, navigate: (Page) -> Unit) {
    val tick=feedback()
    Column(Modifier.fillMaxWidth().background(Ground).navigationBarsPadding()) {
        GlassPanel(Modifier.fillMaxWidth(),shape=androidx.compose.foundation.shape.RoundedCornerShape(topStart=16.dp,topEnd=16.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical=4.dp)) {
            val largeText=LocalDensity.current.fontScale>1.25f
            val compactLabels=largeText && LocalConfiguration.current.screenWidthDp<360
            Page.entries.forEach { tab ->
                val active = tab==page
                val space=when {
                    compactLabels -> if(active) 1.7f else .72f
                    !largeText -> 1f
                    tab==Page.Wallpapers -> 1.55f
                    tab==Page.Settings -> 1.18f
                    else -> 1f
                }
                Column(Modifier.weight(space).semantics(mergeDescendants=true) { contentDescription=tab.name }
                    .selectable(active, role=Role.Tab, onClick={ tick();navigate(tab) }).heightIn(min=54.dp),
                    horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
                    Glyph(tab.mark, 21.dp, if (active) Accent else Muted)
                    Spacer(Modifier.height(3.dp))
                    if(!compactLabels || active)
                        Text(tab.name, color=if (active) Accent else Paper.copy(.8f), fontSize=11.sp, lineHeight=15.sp,
                            textAlign=TextAlign.Center, maxLines=2)
                    else Spacer(Modifier.height(15.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun SettingsRoute(data:JournalState,model: JournalViewModel,wallpaper:()->Unit,openGate:(String)->Unit) {
    val settings=data.settings
    var gates by rememberSaveable {mutableStateOf(false)}
    if(gates) {
        GateSettings(data,model,{gates=false},openGate)
        return
    }
    val context = LocalContext.current
    val available by model.available.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(notificationPermission(context)) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var returning by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable {mutableStateOf(Preference.Reminders)}
    fun permitted(key:Preference)=if(key==Preference.Capture) notificationAccess(context,CAPTURE_CHANNEL)
        else notificationPermission(context)
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {it?.let(model::export)}
    var confirmExport by rememberSaveable {mutableStateOf(false)}
    LifecycleResumeEffect(Unit) {
        allowed=notificationPermission(context)
        if (returning) {
            if (permitted(pending)) model.setting(pending,true)
            returning=false
        }
        onPauseOrDispose {}
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed=notificationPermission(context)
        if (it && permitted(pending)) model.setting(pending,true) else explain=true
    }
    SettingsScreen(settings, allowed, { key, value ->
        pending=key
        if (key !in listOf(Preference.Reminders,Preference.Capture) || !value || permitted(key)) model.setting(key,value)
        else if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        else explain=true
    }, model::reset,model::appearance,model::intendedUse,wallpaper,data.focus,model::focus,privacyExtras={
        if(available) {
            Label("Gemini Nano · available")
            SettingLine("Aurelia Intelligence","Optional suggestions on this device. Review each draft before saving. No cloud processing.",settings.nano,model::nano)
        }
        TextButton({confirmExport=true}) {Text("Export local data")}
    }) {
        Spacer(Modifier.height(18.dp));Label("Intent Gates")
        TextButton({gates=true},Modifier.fillMaxWidth()) {
            Text("Apps, schedules & usage access",Modifier.weight(1f))
            Text(if(settings.gatesEnabled)"On" else "Off")
        }
        if(settings.gatesEnabled) TextButton({model.setting(Preference.Gates,false)}) {Text("Disable Intent Gates")}
    }
    if(confirmExport) Confirmation("Export local data?","This readable JSON file includes your tasks, links, reflections, focus history, settings and pause reasons. Choose a private location. Document contents are excluded.",
        "Choose location",{confirmExport=false}) {confirmExport=false;export.launch("Aurelia-${java.time.LocalDate.now()}.json")}
    if (explain) Confirmation("Allow notifications", "Allow Aurelia notifications and enable the ${if(pending==Preference.Capture)"Quick capture" else "Gentle reminders"} channel in Android settings. You can still use tasks without notifications.",
        "Open settings", { explain=false }) {
        explain=false; returning=true
        runCatching {context.startActivity(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName))}
            .onFailure {returning=false}
    }
}
