package studio.aurelia.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import studio.aurelia.domain.*
import studio.aurelia.art.previewIntent
import studio.aurelia.reminders.*
import androidx.lifecycle.compose.LifecycleResumeEffect

enum class Preference { Clock, Depth, Warm, Details, Capture, Focus, Gates, Reminders }

@Composable
fun SettingsScreen(settings: Settings, allowed: Boolean, change: (Preference, Boolean) -> Unit, reset: () -> Unit,
                   appearance:(Appearance)->Unit={},intendedUse:(String)->Unit={},
                   wallpaper:()->Unit={},focus:FocusSession=FocusSession(),focusAction:(FocusAction)->Unit={},
                   privacyExtras:@Composable ()->Unit={},extras:@Composable ()->Unit={}) {
    var page by rememberSaveable {mutableStateOf<String?>(null)}
    BackHandler(page!=null) {page=null}
    var confirm by rememberSaveable { mutableStateOf(false) }
    val context=LocalContext.current
    val preview=LocalInspectionMode.current
    var exact by remember {mutableStateOf(false)}
    var channels by remember {mutableStateOf(emptySet<String>())}
    var microphone by remember {mutableStateOf("Unavailable")}
    var error by remember {mutableStateOf("")}
    var rotate by rememberSaveable {mutableStateOf(false)}
    var permissions by rememberSaveable {mutableStateOf(false)}
    if(!preview) LifecycleResumeEffect(Unit) {
        exact=exactAllowed(context)
        channels=enabledChannels(context)
        microphone=when {
            !hasLocalSpeech(context) -> "Unavailable"
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED -> "Allowed"
            else -> "Off"
        }
        onPauseOrDispose {}
    }
    fun open(intent:Intent) {
        error=""
        runCatching {context.startActivity(intent)}.onFailure {error="This Android screen is unavailable on this device."}
    }
    key(page) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=22.dp, vertical=10.dp)) {
        if(page==null) {
            Header("05","MAKE IT YOURS","Settings")
            listOf("Appearance" to "Themes, wallpaper & glass",
                "Notifications & Lock Screen" to "Reminders, capture & privacy",
                "Focus" to "Session length, breaks & sound",
                "Privacy & Data" to "Local data, export & intelligence",
                "Advanced" to "Planner defaults & additional tools").forEach {(name,description)->
                Row(Modifier.fillMaxWidth().heightIn(min=88.dp).clickable {page=name}.padding(vertical=18.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end=12.dp)) {
                        Text(name,fontFamily=Display,fontSize=23.sp,lineHeight=29.sp)
                        Text(description,color=Muted,fontSize=13.sp,modifier=Modifier.padding(top=5.dp))
                    }
                    Glyph(Mark.Arrow,18.dp,Muted)
                }
            }
            Spacer(Modifier.height(32.dp))
            Text("A quiet companion. Your data stays here.",color=Muted,fontSize=13.sp)
            return@Column
        }
        Row(Modifier.padding(top=12.dp,bottom=24.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton({page=null},Modifier.semantics {contentDescription="Back"}) {Glyph(Mark.Back)}
            Title(page.orEmpty(),28.sp,Modifier.weight(1f))
        }
        if(page=="Appearance") {
        Label("APPEARANCE"); Spacer(Modifier.height(8.dp)); Rule()
        SettingLine("24-hour clock", "Used on Today, tasks and your widget.", settings.clock24) { change(Preference.Clock,it) }
        SettingLine("Depth movement", "Let artwork shift gently with your device. Follows Android’s reduced-motion setting.", settings.depth) { change(Preference.Depth,it) }
        SettingLine("Warm palette", "Ivory and muted gold. Turn off for neutral charcoal and silver.", settings.warm) { change(Preference.Warm,it) }
        var expanded by rememberSaveable {mutableStateOf(true)}
        val look=settings.look
        TextButton({expanded=!expanded},Modifier.fillMaxWidth()) {
            Text("Themes & Aurelia Glass",Modifier.weight(1f))
            Glyph(Mark.Chevron)
        }
        if(expanded) {
            Label("Theme")
            DropChoice(look.theme.title,Theme.entries.map {it.title}) { value->appearance(look.copy(theme=Theme.entries.first {it.title==value}))}
            Box(Modifier.fillMaxWidth().padding(vertical=8.dp).height(116.dp)) {
                val selected=plateById(look.theme.artwork)
                Artwork(selected,Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Ink.copy(.77f),Ink.copy(.13f)))))
                Column(Modifier.align(Alignment.CenterStart).padding(16.dp)) {
                    Label("Theme preview",color=Paper)
                    Title(look.theme.title,24.sp)
                }
            }
            Text("Choosing a theme sets its artwork on Today. Your device wallpaper stays unchanged.",fontSize=13.sp,color=Muted)
            Spacer(Modifier.height(15.dp))
            Label("Today wallpaper rotation")
            Choices(Rotation.entries.map {it.label},look.rotation.label) {value->appearance(look.copy(rotation=Rotation.entries.first {it.label==value}))}
            if(look.rotation==Rotation.Time) Text("Dawn at 5 AM, sunlight at noon, train window at 5 PM and stars at 9 PM.",color=Muted,fontSize=13.sp)
            if(look.rotation!=Rotation.Fixed) {
                TextButton({rotate=true}) {Text("Preview rotation as Android wallpaper")}
                Text("Changes to Today don’t change an installed wallpaper. To stop device rotation, choose a fixed wallpaper in Android.",color=Muted,fontSize=13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Label("Glass intensity")
            Choices(Glass.entries.map {it.name},look.glass.name) {appearance(look.copy(glass=Glass.valueOf(it)))}
            Label("Blur quality")
            Choices(Quality.entries.map {it.label},look.quality.label) {value->appearance(look.copy(quality=Quality.entries.first {it.label==value}))}
            Rule()
        }
        SettingLine("Reduce transparency","Use solid surfaces behind text.",look.reduceTransparency) {appearance(look.copy(reduceTransparency=it))}
        SettingLine("Reduce motion","Stop parallax and decorative motion.",look.reduceMotion) {appearance(look.copy(reduceMotion=it))}
        TextButton(wallpaper) {Text("Choose wallpaper")}
        }
        if(page=="Advanced") {
        Spacer(Modifier.height(20.dp));Label("Planner")
        Text("What you use Aurelia for",Modifier.padding(top=12.dp))
        DropChoice(settings.use.ifBlank {"Everything"},intendedUses,intendedUse)
        Text("New tasks start in ${settings.captureCategory.name}. Notification and Today captures stay simple, in Personal.",fontSize=13.sp,color=Muted)
        extras()
        }
        if(page=="Focus") {
        SettingLine("Focus sessions","Choose a task and work with a quiet timer.", settings.focusEnabled) { change(Preference.Focus,it) }
        if(focus.started) Text("End the current session before changing its default length.",color=Muted)
        else {
            var minutes by rememberSaveable {mutableStateOf(focus.minutes.toString())}
            var rest by rememberSaveable {mutableStateOf(focus.breakMinutes.toString())}
            Spacer(Modifier.height(20.dp));Label("Default focus length")
            Choices(listOf("10","25","50"),minutes) {minutes=it}
            NumberField(minutes,"Minutes · 1–180") {minutes=it}
            Spacer(Modifier.height(16.dp));Label("Break length")
            NumberField(rest,"Minutes · 1–60") {rest=it}
            Primary("Save durations",{
                focusAction(FocusAction.Duration(minutes.toInt()))
                focusAction(FocusAction.BreakLength(rest.toInt()))
            },minutes.toIntOrNull() in 1..180 && rest.toIntOrNull() in 1..60)
        }
        Spacer(Modifier.height(24.dp));Label("Ambience")
        Choices(Ambience.entries.map {it.name},focus.ambience.name) {focusAction(FocusAction.Sound(Ambience.valueOf(it)))}
        TextButton({open(Intent(SystemSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(SystemSettings.EXTRA_APP_PACKAGE,context.packageName).putExtra(SystemSettings.EXTRA_CHANNEL_ID,FOCUS_CHANNEL))}) {Text("Focus notification")}
        }
        if(page=="Notifications & Lock Screen") {
        Spacer(Modifier.height(24.dp)); Label("NOTIFICATIONS"); Spacer(Modifier.height(8.dp)); Rule()
        SettingLine("Task reminders", when {
            settings.reminders && !allowed -> "Blocked by Android. Review notification permissions below."
            settings.reminders && REMINDER_CHANNEL !in channels -> "Gentle reminders are off in Android. Review channels below."
            else -> "Notify me about tasks with a reminder time."
        },
            settings.reminders) { change(Preference.Reminders,it) }
        SettingLine("Quick capture",if(settings.capture && CAPTURE_CHANNEL !in channels)"Blocked by Android. Review notification permissions below."
            else "Keep an Add thought notification available.",settings.capture) {change(Preference.Capture,it)}
        TextButton({permissions=!permissions},Modifier.fillMaxWidth()) {
            Text("Permissions & timing",Modifier.weight(1f))
            Text(if(allowed && channels.size==notificationChannels.size)"Allowed" else "Review")
            Glyph(Mark.Chevron,18.dp)
        }
        if(permissions) {
            val appUri=Uri.parse("package:${context.packageName}")
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Label("Android notifications")
                notificationChannels.forEach { (id,name)->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text(name,Modifier.weight(1f),color=Muted)
                        Text(if(id in channels)"Allowed" else "Off",color=if(id in channels) Paper else Accent)
                    }
                }
                TextButton({open(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE,context.packageName))}) {
                    Text("Manage notification channels")
                }
                Label("Exact alarms · ${if(exact)"Allowed" else "Off"}")
                Text("Only alarm-level tasks use exact timing. Android may delay other reminders and session check-ins to save battery.",color=Muted,fontSize=13.sp)
                if(Build.VERSION.SDK_INT>=31) TextButton({open(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,appUri))}) {
                    Text(if(exact)"Manage exact alarm access" else "Allow exact timing for alarm-level reminders")
                }
                Label("On-device dictation · $microphone")
                Text("Microphone access is requested only when you choose to dictate. Local voice support depends on the installed speech service.",fontSize=13.sp,color=Muted)
                TextButton({open(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,appUri))}) {Text("Android app permissions")}
            }
            Rule()
        }
        SettingLine("Show lock-screen details","Off keeps notification text generic. Unlock and open the task to read it.",settings.details) {change(Preference.Details,it)}
        Label("Lock-screen preview")
        GlassPanel(Modifier.fillMaxWidth().padding(vertical=8.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(if(settings.details) "Pay electricity bill" else "Aurelia reminder",fontFamily=Display,fontSize=21.sp)
            Text(if(settings.details)"Finance" else "Open Aurelia to see your task",color=Muted,fontSize=13.sp)
        }
        }
        Text("Android decides whether notifications, actions and live wallpapers appear when locked. The home-screen widget shows task names independently.",color=Muted,fontSize=13.sp)
        }
        if(error.isNotBlank()) Text(error,color=Accent)
        if(page=="Privacy & Data") {
        Text("Tasks, reflections and preferences are stored locally. No account, ads or cloud sync. Export is a readable copy; choose a private destination.",color=Muted)
        Spacer(Modifier.height(24.dp))
        privacyExtras()
        Spacer(Modifier.height(24.dp)); Label("ABOUT AURELIA"); Spacer(Modifier.height(10.dp))
        Text("A companion, by design.", fontFamily=Display, fontSize=23.sp)
        Text("Aurelia is a glance-screen companion. It cannot replace or bypass Android’s secure lock screen.",
            Modifier.padding(vertical=10.dp), fontSize=14.sp, color=Muted)
        Rule(); TextButton({ confirm=true }) { Text("Reset all local data", color=MaterialTheme.colorScheme.tertiary) }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if(rotate) Confirmation("Preview rotating wallpaper?",
        "Preview ${settings.look.rotation.label.lowercase()} rotation. It changes your device wallpaper only after you choose Set wallpaper in Android.",
        "Open preview",{rotate=false}) {
        rotate=false
        open(previewIntent(context,settings.currentPlate(System.currentTimeMillis()),settings.look.rotation))
    }
    if (confirm) Confirmation("Reset Aurelia?", "Delete all tasks, reminders, reflections, Intent Gates, favorites and focus data, and restore default settings? Exported files, installed wallpaper and Android permissions stay unchanged.",
        "Reset all data", { confirm=false }) { confirm=false; reset() }
}

@Composable
fun SettingLine(title: String, description: String, value: Boolean, onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role=Role.Switch, onValueChange=onChange).padding(vertical=15.dp), verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=14.dp)) {
            Text(title, fontSize=16.sp)
            Text(description, fontSize=13.sp, lineHeight=18.sp, color=Muted)
        }
        Switch(value, onCheckedChange=null)
    }
    Rule()
}

@Preview(widthDp=393, heightDp=760)
@Composable private fun SettingsPreview() = AureliaTheme { SettingsScreen(Settings(), false, { _,_ -> }, {}) }
