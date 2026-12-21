package studio.aurelia.art

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.net.Uri
import android.service.wallpaper.WallpaperService
import android.view.Display
import android.view.SurfaceHolder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import studio.aurelia.domain.*
import studio.aurelia.journal
import kotlin.math.roundToInt

private fun render(canvas:Canvas,plate:Plate,x:Float=0f,y:Float=0f) {
    val width=canvas.width.toFloat()
    val height=canvas.height.toFloat()
    Printmaker.draw(canvas,width,height,plate,x,y)
    val scrim=Paint().apply {shader=LinearGradient(0f,0f,0f,height*.48f,0x96100e0b.toInt(),0x00100e0b,Shader.TileMode.CLAMP)}
    canvas.drawRect(0f,0f,width,height*.48f,scrim)
}

private inline fun bitmap(context:Context,plate:Plate,use:(Bitmap)->Unit) {
    val metrics = context.resources.displayMetrics
    // App display metrics can exclude the status bar, cutout and navigation bar. A wallpaper covers all three.
    val mode=context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.mode
    val width=mode?.physicalWidth?.takeIf {it>0} ?: metrics.widthPixels.coerceAtLeast(1)
    val height=mode?.physicalHeight?.takeIf {it>0} ?: metrics.heightPixels.coerceAtLeast(1)
    val landscape=context.resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
    val w = if(landscape) maxOf(width,height) else minOf(width,height)
    val h = if(landscape) minOf(width,height) else maxOf(width,height)
    val scale = minOf(1f, 2560f / maxOf(w, h))
    val image = Bitmap.createBitmap((w*scale).roundToInt().coerceAtLeast(1), (h*scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        render(Canvas(image),plate)
        use(image)
    } finally { image.recycle() }
}

suspend fun applyStill(context:Context,plate:Plate,target:WallpaperTarget)=withContext(Dispatchers.IO) {
    val manager=WallpaperManager.getInstance(context)
    check(manager.isWallpaperSupported && manager.isSetWallpaperAllowed) { "Wallpaper changes are disabled on this device." }
    val flags=when(target) {
        WallpaperTarget.Home -> WallpaperManager.FLAG_SYSTEM
        WallpaperTarget.Lock -> WallpaperManager.FLAG_LOCK
        WallpaperTarget.Both -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
    }
    bitmap(context,plate) {
        check(manager.setBitmap(it,null,false,flags)>0) {"Android could not set the wallpaper."}
    }
}
suspend fun download(context:Context,plate:Plate,dest:Uri)=withContext(Dispatchers.IO) {
    bitmap(context,plate) {image->
        checkNotNull(context.contentResolver.openOutputStream(dest)).use {
            check(image.compress(Bitmap.CompressFormat.PNG,100,it)) {"Image export failed."}
        }
    }
}
// Distinct service identities keep a cancelled preview independent of the installed plate.
private val services = mapOf(
    "renaissance" to ArcadeWall::class.java, "dutch" to StillLifeWall::class.java,
    "woodblock" to TideWall::class.java, "deco" to TheatreWall::class.java,
    "surreal" to GardenWall::class.java, "mono" to PorticoWall::class.java,
    "minimal" to BalanceWall::class.java, "cinema" to BoulevardWall::class.java,
    "monsoon" to MonsoonWall::class.java,"library" to LibraryWall::class.java,
    "desert" to DesertWall::class.java,"dawn" to DawnWall::class.java,
    "botanical" to BotanicalWall::class.java,"ink" to InkWall::class.java,
    "atlas" to AtlasWall::class.java,"rain" to RainWall::class.java,
    "sunday" to SundayWall::class.java,"train" to TrainWall::class.java
)
fun previewIntent(context: Context, plate: Plate, rotation:Rotation=Rotation.Fixed): Intent {
    val service=when(rotation) {
        Rotation.Fixed -> services.getValue(plate.id)
        Rotation.Daily -> DailyWall::class.java
        Rotation.Time -> DaylightWall::class.java
    }
    return Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context,service))
}

abstract class PlateWallpaper(private val id: String,private val rotation:Rotation=Rotation.Fixed) : WallpaperService() {
    override fun onCreateEngine() = object : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var visible = false
        private var ready = false
        private var enabled = false
        private var tilt: Movement? = null
        private var x = 0f
        private var y = 0f
        private var plate = rotation.artwork(System.currentTimeMillis(),id)
        private var rotationJob:Job?=null
        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            scope.launch {
                journal.prefs.settings.map { it.depth && !it.look.reduceMotion && it.look.quality!=Quality.Saver }
                    .distinctUntilChanged().collect { enabled = it; sync() }
            }
        }
        private fun sync() {
            if (visible && ready && rotation!=Rotation.Fixed) {
                plate=rotation.artwork(System.currentTimeMillis(),id)
                if (rotationJob==null) rotationJob=scope.launch {
                    // Observe calendar changes only while the wallpaper is visible; never wake the device.
                    while (isActive) {
                        delay(60_000L-System.currentTimeMillis()%60_000L)
                        val newPlate=rotation.artwork(System.currentTimeMillis(),id)
                        if (plate!=newPlate) {plate=newPlate;paint()}
                    }
                }
            } else {
                rotationJob?.cancel()
                rotationJob=null
            }
            if (visible && ready && enabled) {
                if (tilt == null) tilt = Movement(this@PlateWallpaper) { a, b -> x = a; y = b; paint() }.also { it.start() }
            } else {
                tilt?.stop(); tilt = null; x = 0f; y = 0f
            }
            if (visible) paint()
        }
        private fun paint() {
            if (!visible || !ready || !surfaceHolder.surface.isValid) return
            val canvas = try {surfaceHolder.lockCanvas()} catch (_:IllegalStateException) {null} ?: return
            try { render(canvas,plate,x,y) }
            finally { surfaceHolder.unlockCanvasAndPost(canvas) }
        }
        override fun onVisibilityChanged(visible: Boolean) { this.visible = visible; sync() }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height); ready = true; sync()
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) { ready = false; sync(); super.onSurfaceDestroyed(holder) }
        override fun onDestroy() { ready = false; sync(); scope.cancel(); super.onDestroy() }
    }
}
class ArcadeWall : PlateWallpaper("renaissance")
class StillLifeWall : PlateWallpaper("dutch")
class TideWall : PlateWallpaper("woodblock")
class TheatreWall : PlateWallpaper("deco")
class GardenWall : PlateWallpaper("surreal")
class PorticoWall : PlateWallpaper("mono")
class BalanceWall : PlateWallpaper("minimal")
class BoulevardWall : PlateWallpaper("cinema")
class MonsoonWall : PlateWallpaper("monsoon")
class LibraryWall : PlateWallpaper("library")
class DesertWall : PlateWallpaper("desert")
class DawnWall : PlateWallpaper("dawn")
class BotanicalWall : PlateWallpaper("botanical")
class InkWall : PlateWallpaper("ink")
class AtlasWall : PlateWallpaper("atlas")
class RainWall : PlateWallpaper("rain")
class SundayWall : PlateWallpaper("sunday")
class TrainWall : PlateWallpaper("train")
class DailyWall : PlateWallpaper("renaissance",Rotation.Daily)
class DaylightWall : PlateWallpaper("dawn",Rotation.Time)
