package studio.aurelia.art

import android.animation.ValueAnimator
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.*
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.provider.Settings
import android.view.Surface
import android.view.WindowManager
import kotlin.math.abs

/** Relative to the resting pose, with a small low-pass tilt; no sensor data is stored. */
class Movement(private val context: Context, private val move: (Float, Float) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var origin: Pair<Float, Float>? = null
    private var x = 0f
    private var y = 0f
    private var active = false
    private val power = context.getSystemService(PowerManager::class.java)
    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) {
            if(intent.action==PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) sync()
        }
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = sync()
    }
    fun start() {
        if(active) return
        active=true
        ContextCompat.registerReceiver(context,battery,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),ContextCompat.RECEIVER_NOT_EXPORTED)
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        sync()
    }
    private fun sync() {
        sensors.unregisterListener(this)
        origin = null; x = 0f; y = 0f
        move(x, y)
        if (active && sensor != null && ValueAnimator.areAnimatorsEnabled() && !power.isPowerSaveMode)
            sensors.registerListener(this, sensor, 50_000)
    }
    override fun onSensorChanged(event: SensorEvent) {
        val a = event.values[0]; val b = event.values[1]
        @Suppress("DEPRECATION")
        val pose = when (context.getSystemService(WindowManager::class.java).defaultDisplay.rotation) {
            Surface.ROTATION_90 -> b to -a
            Surface.ROTATION_180 -> -a to -b
            Surface.ROTATION_270 -> -b to a
            else -> a to b
        }
        val base = origin ?: pose.also { origin = it }
        val dx = ((pose.first - base.first) / 4).coerceIn(-1f, 1f)
        val dy = ((pose.second - base.second) / 4).coerceIn(-1f, 1f)
        if (abs(dx - x) + abs(dy - y) < .025f) return
        x += (dx - x) * .20f; y += (dy - y) * .20f
        move(x, y)
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    fun stop() {
        if(!active)return
        active=false
        context.unregisterReceiver(battery)
        context.contentResolver.unregisterContentObserver(observer)
        sensors.unregisterListener(this)
    }
}
