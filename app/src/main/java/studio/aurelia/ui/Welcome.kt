package studio.aurelia.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import studio.aurelia.domain.*
import studio.aurelia.reminders.notificationPermission

@Composable fun CheckLine(text:String,value:Boolean,enabled:Boolean=true,set:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value,enabled=enabled,role=Role.Checkbox,onValueChange=set),
        verticalAlignment=Alignment.CenterVertically) {
        Checkbox(value,null,enabled=enabled)
        Spacer(Modifier.width(12.dp))
        Text(text,Modifier.weight(1f),color=if(enabled)Paper else Muted)
    }
}

@Composable fun Welcome(finish:(String,Boolean,Boolean,Boolean,Boolean)->Unit) {
    var usage by rememberSaveable { mutableStateOf("Everything") }
    var alerts by rememberSaveable { mutableStateOf(false) }
    var show by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable { mutableStateOf(true) }
    var gates by rememberSaveable { mutableStateOf(false) }
    val context=LocalContext.current
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        finish(usage,show,granted,focus,gates)
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Glyph(Mark.Sun,37.dp,Accent); Spacer(Modifier.width(10.dp)); Title("Aurelia",35.sp)
        }
        Text("See what matters next, act in one tap, and keep your phone beautiful.",fontFamily=Display,fontSize=22.sp,lineHeight=30.sp)
        Spacer(Modifier.height(6.dp));Rule()
        Text("What will you use Aurelia for?")
        Choices(intendedUses,usage) {usage=it}
        Rule()
        CheckLine("Do you want reminders?",alerts) {alerts=it}
        CheckLine("Show task details on the lock screen?",show) {show=it}
        Rule()
        Text("Enable optional tools?")
        CheckLine("Focus timer",focus) {focus=it}
        CheckLine("Intent Gates · pause before selected apps",gates) {gates=it}
        Text("Choose apps later in Settings. Pauses work through optional Aurelia shortcuts. Your tasks stay on this device, and Android keeps control of the lock screen.",fontSize=13.sp,color=Muted)
        Primary("Continue",{
            if(alerts && Build.VERSION.SDK_INT>=33 && !notificationPermission(context)) request.launch(Manifest.permission.POST_NOTIFICATIONS)
            else finish(usage,show,alerts && notificationPermission(context),focus,gates)
        })
    }
}

fun hasLocalSpeech(context:android.content.Context):Boolean = Build.VERSION.SDK_INT>=31 &&
    runCatching {SpeechRecognizer.isOnDeviceRecognitionAvailable(context)}.getOrDefault(false)

@Composable fun VoiceInput(onText:(String)->Unit) {
    val context=LocalContext.current
    if(LocalInspectionMode.current || Build.VERSION.SDK_INT<31 || !remember(context) {hasLocalSpeech(context)}) return
    var message by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    val callback by rememberUpdatedState(onText)
    val recognizer=remember(context) { runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() } ?: return
    fun unavailable() {listening=false;message="Voice input unavailable. Try typing instead."}
    LifecycleResumeEffect(recognizer) {
        onPauseOrDispose {
            if(listening) {
                listening=false
                runCatching {recognizer.cancel()}
                message=""
            }
        }
    }
    DisposableEffect(recognizer) {
        recognizer.setRecognitionListener(object: RecognitionListener {
            override fun onReadyForSpeech(params:Bundle?) {if(listening)message="Listening…"}
            override fun onBeginningOfSpeech()=Unit
            override fun onRmsChanged(rmsdB:Float)=Unit
            override fun onBufferReceived(buffer:ByteArray?)=Unit
            override fun onEndOfSpeech() { if(listening)message="Transcribing on device…" }
            override fun onError(error:Int) {if(listening)unavailable()}
            override fun onResults(results:Bundle?) {
                if(!listening)return
                message="";listening=false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull(String::isNotBlank)?.let(callback) ?: unavailable()
            }
            override fun onPartialResults(partialResults:Bundle?)=Unit
            override fun onEvent(eventType:Int,params:Bundle?)=Unit
        })
        onDispose {listening=false;recognizer.destroy()}
    }
    fun start() {
        listening=true
        runCatching {
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
        }.onFailure {unavailable()}
    }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if(it)start() else message="Microphone access is off. Type to continue." }
    TextButton({
        if(listening) runCatching {recognizer.stopListening()}.onFailure {unavailable()}
        else if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) start()
        else request.launch(Manifest.permission.RECORD_AUDIO)
    }) {Text(if(listening)"Finish dictation" else "Dictate on device")}
    if(message.isNotBlank()) Text(message,color=Muted)
}

@Preview(widthDp=393,heightDp=820)
@Composable private fun WelcomePreview() = AureliaTheme { Welcome { _,_,_,_,_-> } }
