package studio.aurelia.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import studio.aurelia.R
import studio.aurelia.domain.Appearance
import kotlin.math.*

val Paper = Color(0xfff3ecdf)
val Ink = Color(0xff191816)
val Gold = Color(0xffddc294)
val Muted = Color(0xffb8afa1)
val Hairline = Color(0xff484139)
val Wine = Color(0xff773f3b)
val Display = FontFamily(Font(R.font.playfair), Font(R.font.playfair_italic, style = FontStyle.Italic))
val Ground @Composable get() = MaterialTheme.colorScheme.background
val Accent @Composable get() = MaterialTheme.colorScheme.primary

@Composable
fun AureliaTheme(warm: Boolean = true, look:Appearance=Appearance(), content: @Composable () -> Unit) {
    val base=if(warm) Color(look.theme.ground) else Color(0xff191b1c)
    val colors = darkColorScheme(
        primary = if (warm) Color(look.theme.accent) else Color(0xffc2cad2), onPrimary = Ink,
        secondary = Muted, tertiary = Color(0xffc68b81),
        background = base,
        surface = androidx.compose.ui.graphics.lerp(base,Paper,.045f),
        surfaceContainerHigh = androidx.compose.ui.graphics.lerp(base,Paper,.08f),
        onSurface = Paper, onBackground = Paper, onSurfaceVariant = Muted, outline = Muted, outlineVariant = Hairline
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalLook provides look,LocalPowerSaving provides powerSaving()) {
            Surface(color = colors.background, contentColor = Paper, content = content)
        }
    }
}

enum class Mark(val vector: String) {
    Sun(""), Today("M3,17H21 M6,15a6,6 0,0 1,12 0 M12,3v3 M3.5,8l2,1.5 M20.5,8l-2,1.5 M6,21h12"),
    Tasks("M6,4h13v17H6z M9,8h7 M9,12h7 M9,16h4 M3,7h3 M3,11h3 M3,15h3"),
    Art("M3,5h15v13H3z M7,21h14V8 M4,16l5,-6 4,4 2,-2 3,3 M13,8h1"),
    Focus("M6,3h12 M6,21h12 M7,4c0,5 1,5 5,8 -4,3 -5,4 -5,8 M17,4c0,5 -1,5 -5,8 4,3 5,4 5,8"),
    Settings("M4,6h5 M13,6h7 M4,12h10 M18,12h2 M4,18h2 M10,18h10 M9,4v4h4V4z M14,10v4h4v-4z M6,16v4h4v-4z"),
    Depth("M2,9l10,-6 10,6 -10,6z M3,13l9,5 9,-5 M3,17l9,5 9,-5"),
    Plus("M12,5v14 M5,12h14"), Check("M5,12l4.5,4.5L19,7"), Back("M14,5l-7,7 7,7"),
    Arrow("M4,12h15 M14,7l5,5 -5,5"), Close("M6,6l12,12 M18,6L6,18"),
    Heart("M12,20C9,17 2,13 2,8a5,5 0,0 1,10 -1a5,5 0,0 1,10 1C22,13 15,18 12,20z"),
    Edit("M4,20l1,-5L16,4l4,4L9,19z M14,6l4,4"), Chevron("M8,10l4,4 4,-4"),
    Clock("M12,3a9,9 0,1 0,.01,0z M12,6v6l4,2")
    ,Search("M10,3a7,7 0,1 0,.01,0 M15,15l6,6")
    ,More("M5,12h1 M11,12h1 M17,12h1")
}

/** Uses the view's haptic setting, including the user's system opt-out. */
@Composable fun feedback():()->Unit {
    val view=androidx.compose.ui.platform.LocalView.current
    return {view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);Unit}
}

@Composable
fun Glyph(mark: Mark, size: Dp = 22.dp, tint: Color = LocalContentColor.current, solid: Boolean = false) {
    val path = remember(mark) { if (mark.vector.isEmpty()) Path() else PathParser().parsePathString(mark.vector).toPath() }
    Canvas(Modifier.size(size)) {
        scale(this.size.width/24f, this.size.height/24f, Offset.Zero) {
            if (mark == Mark.Sun) {
                drawCircle(tint, 4.6f, Offset(12f,12f), style = Stroke(1.15f))
                repeat(16) {
                    val a = it*PI/8; val r = if (it % 2 == 0) 11f else 9.2f
                    fun at(radius: Float) = Offset(12f+cos(a).toFloat()*radius, 12f+sin(a).toFloat()*radius)
                    drawLine(tint, at(6.5f), at(r), 1.1f)
                }
            } else if (solid) drawPath(path, tint) else drawPath(path, tint, style = Stroke(1.5f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Accent) {
    Text(text.uppercase(), modifier, color = color, fontSize = 11.sp, lineHeight = 16.sp,
        fontFamily = FontFamily.Monospace, letterSpacing = 1.2.sp)
}

@Composable
fun Title(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, fontFamily = Display, fontSize = size, lineHeight = size * 1.2,
        letterSpacing = (-.7).sp)
}

@Composable
fun Rule() = HorizontalDivider(thickness = Dp.Hairline, color = Hairline)

@Composable
fun IconAction(mark: Mark, description: String, action: () -> Unit, active: Boolean = false) {
    IconButton(action, Modifier.size(48.dp).semantics { contentDescription = description }) {
        Box(Modifier.size(36.dp).border(1.dp, Accent.copy(alpha=.58f), CircleShape), contentAlignment = Alignment.Center) {
            Glyph(mark, 17.dp, Accent, solid = active)
        }
    }
}

@Composable
fun Header(number: String, section: String, title: String, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp)) {
        Label("FOLIO $number   /   $section")
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(title, 38.sp, Modifier.weight(1f))
            trailing?.invoke()
        }
    }
}

@Composable
fun Choices(items: List<String>, selected: String, onSelect: (String) -> Unit) {
    val tick=feedback()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach {
            FilterChip(selected == it, { tick();onSelect(it) }, { Text(it) }, shape = RoundedCornerShape(24.dp),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Ink),
                border = BorderStroke(1.dp, if (selected == it) Accent else Hairline))
        }
    }
}

@Composable
fun Primary(text: String, action: () -> Unit, enabled: Boolean = true) {
    val tick=feedback()
    Button({tick();action()}, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = enabled, shape = RoundedCornerShape(12.dp)) {
        Text(text, fontWeight = FontWeight.Medium)
    }
}
