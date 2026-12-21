package studio.aurelia.ui

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.*
import android.provider.Settings.Global
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import studio.aurelia.domain.*
import kotlin.math.*
import kotlin.random.Random

val LocalLook = compositionLocalOf { Appearance() }
val LocalPowerSaving = compositionLocalOf { false }

@Composable fun powerSaving():Boolean {
    if(LocalInspectionMode.current) return true
    val context=LocalContext.current
    val power=context.getSystemService(PowerManager::class.java)
    var saving by remember(context) {mutableStateOf(power.isPowerSaveMode)}
    DisposableEffect(context) {
        val receiver=object:BroadcastReceiver() {
            override fun onReceive(context:Context,intent:Intent) {
                if (intent.action==PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) saving=power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(context,receiver,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {context.unregisterReceiver(receiver)}
    }
    return saving
}

/** Keep the artwork in its own layer. Text, icons and touch targets are never blurred. */
@Composable
fun GlassPanel(
    modifier:Modifier=Modifier,
    shape:Shape=RoundedCornerShape(16.dp),
    backdrop:Plate=plateById(LocalLook.current.theme.artwork),
    tint:Color=Ground,
    content:@Composable BoxScope.()->Unit
) {
    val look=LocalLook.current
    val context=LocalContext.current
    val preview=LocalInspectionMode.current
    val light=LocalPowerSaving.current || remember(look,context,preview) {
        preview || Build.VERSION.SDK_INT<31 || look.quality==Quality.Saver ||
            context.getSystemService(ActivityManager::class.java).isLowRamDevice
    }
    val solid=look.reduceTransparency || look.glass==Glass.Off
    val rich=look.glass==Glass.Rich
    val edge=if(solid) Color.Transparent else Accent.copy(if(rich).25f else .14f)
    val base=if(solid) MaterialTheme.colorScheme.surface else tint.copy(if(light).97f else if(rich).76f else .87f)
    Box(modifier.shadow(if(solid || light)0.dp else 5.dp,shape).clip(shape).border(1.dp,edge,shape)) {
        if(!solid && !light) Artwork(backdrop,Modifier.matchParentSize().blur(if(look.quality==Quality.Premium)24.dp else 13.dp))
        Box(Modifier.matchParentSize().background(base))
        if(!solid) Box(Modifier.matchParentSize().background(Brush.linearGradient(
            listOf(Paper.copy(if(rich).09f else .045f),Color.Transparent,Ink.copy(.08f)))))
        content()
    }
}

@Composable private fun systemMotionAllowed():Boolean {
    if(LocalInspectionMode.current || LocalLook.current.reduceMotion || LocalPowerSaving.current)return false
    val context=LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if(!lifecycle.isAtLeast(Lifecycle.State.RESUMED))return false
    var allowed by remember {mutableStateOf(ValueAnimator.areAnimatorsEnabled())}
    DisposableEffect(context) {
        val observer=object:ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange:Boolean) {allowed=ValueAnimator.areAnimatorsEnabled()}
        }
        context.contentResolver.registerContentObserver(Global.getUriFor(Global.ANIMATOR_DURATION_SCALE),false,observer)
        onDispose {context.contentResolver.unregisterContentObserver(observer)}
    }
    return allowed
}

@Composable fun Atmosphere(modifier:Modifier,plate:Plate,enabled:Boolean) {
    val quality=LocalLook.current.quality
    if(!enabled || quality==Quality.Saver || plate.id !in setOf("monsoon","rain","library","atlas","sunday","renaissance") ||
        !systemMotionAllowed())return
    val isLight=plate.id in setOf("sunday","renaissance")
    val points=remember(plate.id) {
        val random=Random(82)
        List(42) {Offset(random.nextFloat(),random.nextFloat())}
    }
    val phase=remember {mutableFloatStateOf(0f)}
    LaunchedEffect(plate.id,quality) {
        while(true) {
            phase.floatValue=(SystemClock.uptimeMillis()%120_000L)/1000f
            delay(if(isLight)240L else if(quality==Quality.Premium)64L else 100L)
        }
    }
    Canvas(modifier) {
        val t=phase.floatValue
        if(isLight) {
            val a=size.width*(.75f+.13f*sin(t*(PI/15).toFloat()))
            val b=size.height*.35f
            drawRect(Brush.radialGradient(listOf(Gold.copy(if(plate.id=="sunday").13f else .065f),Color.Transparent),
                center=Offset(a,b),radius=size.maxDimension*.56f))
            return@Canvas
        }
        for((i,p) in points.withIndex()) {
            val a=p.x*size.width
            when(plate.id) {
                "rain","monsoon" -> {
                    val b=((p.y+t*(i%3+2)/12)%1f)*size.height
                    drawLine(Paper.copy(.19f),Offset(a,b),Offset(a-2.dp.toPx(),b+16.dp.toPx()),.7.dp.toPx())
                }
                "library" -> {
                    val b=(1f-(p.y+t/60f)%1f)*size.height
                    drawCircle(Gold.copy(.18f+.12f*sin(i+t*.52f)),(i%2+.6f).dp.toPx(),Offset(a+sin(t*.3f+i)*12.dp.toPx(),b))
                }
                else -> {
                    val offset=Offset(a+cos(t*.105f+i)*5.dp.toPx(),p.y*size.height+sin(t*.105f+i)*4.dp.toPx())
                    drawCircle(Paper.copy(.5f+.2f*sin(i+t*.52f)),.9.dp.toPx(),offset)
                }
            }
        }
    }
}
