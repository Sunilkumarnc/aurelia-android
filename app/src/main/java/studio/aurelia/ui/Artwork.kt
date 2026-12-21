package studio.aurelia.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import studio.aurelia.art.Movement
import studio.aurelia.art.Printmaker
import studio.aurelia.domain.Plate
import studio.aurelia.domain.Quality

@Composable
fun Artwork(plate: Plate, modifier: Modifier, depth: Boolean = false, printHeight: Dp? = null) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var offset by remember { mutableStateOf(Offset.Zero) }
    val moving=depth && !LocalLook.current.reduceMotion && LocalLook.current.quality!=Quality.Saver && !LocalPowerSaving.current
    DisposableEffect(moving, lifecycle, preview) {
        val sensor = if (moving && !preview && lifecycle.isAtLeast(Lifecycle.State.RESUMED))
            Movement(context) { x, y -> offset = Offset(x,y) }.also { it.start() } else null
        onDispose { sensor?.stop(); offset = Offset.Zero }
    }
    Canvas(modifier) {
        Printmaker.draw(drawContext.canvas.nativeCanvas, size.width, size.height, plate,
            offset.x, offset.y, printHeight?.toPx() ?: size.height)
    }
}
