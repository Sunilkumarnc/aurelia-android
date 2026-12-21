package studio.aurelia.ui

import androidx.compose.foundation.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.aurelia.domain.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(settings: Settings, assistant:(@Composable ()->Unit)?=null,favorite:(String)->Unit={},open: (Plate) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    var filters by rememberSaveable {mutableStateOf(false)}
    val tick=feedback()
    val plates = collection.filter { filter == "All" || it.matches(filter) || (filter == "Favorites" && it.id in settings.favorites) ||
        (filter=="Downloads" && it.id in settings.downloads) }
    val daily=dailyPlate(timeNow().local().toLocalDate())
    LazyVerticalGrid(GridCells.Adaptive(148.dp), Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding=PaddingValues(horizontal=22.dp, vertical=10.dp), horizontalArrangement=Arrangement.spacedBy(14.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item(span={ GridItemSpan(maxLineSpan) }) {
            Column { Header("03", "ORIGINAL COLLECTIONS", "Wallpapers") {
                IconButton({filters=true},Modifier.semantics {contentDescription="Filter wallpapers"}) {Glyph(Mark.Settings)}
            }
                Row(Modifier.fillMaxWidth().clickable(role=Role.Button){open(daily)},verticalAlignment=Alignment.CenterVertically) {
                    Artwork(daily,Modifier.size(68.dp))
                    Column(Modifier.weight(1f).padding(horizontal=14.dp)) {
                        Label("Wallpaper of the day")
                        Text(daily.title,fontFamily=Display,fontSize=20.sp)
                    }
                    Glyph(Mark.Arrow,20.dp,Accent)
                }
                assistant?.invoke()
                if(filter!="All") TextButton({filters=true}) {Text(if(filter=="Favorites")"Favourites" else filter)}
                Spacer(Modifier.height(18.dp))
            }
        }
        items(plates, key={it.id}) { plate ->
            Column(Modifier.clickable(role=Role.Button) { open(plate) }.padding(bottom=10.dp)) {
                Box {
                    Artwork(plate, Modifier.fillMaxWidth().aspectRatio(.83f))
                    IconButton({tick();favorite(plate.id)},Modifier.align(Alignment.TopEnd)
                        .padding(5.dp).background(Ink.copy(.78f),CircleShape)
                        .semantics {contentDescription=if(plate.id in settings.favorites)"Unfavourite ${plate.title}" else "Favourite ${plate.title}"}) {
                        Glyph(Mark.Heart,18.dp,Paper,plate.id in settings.favorites)
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(plate.title, fontFamily=Display, fontSize=19.sp, lineHeight=24.sp)
            }
        }
        if (plates.isEmpty()) item(span={ GridItemSpan(maxLineSpan) }) {
            Text(if(filter=="Downloads")"Download an image from its preview to list it here." else "Favorite a plate to keep it here.", color=Muted)
        }
    }
    if(filters) ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={filters=false}) {
        Column(Modifier.padding(22.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Title("Find your atmosphere",27.sp)
            listOf("All","Art","Minimal","Nature","Cinematic","Dark","Warm","Favorites","Downloads").forEach {choice->
                TextButton({tick();filter=choice;filters=false},Modifier.fillMaxWidth()) {
                    Text(if(choice=="Favorites")"Favourites" else choice,Modifier.weight(1f))
                    if(filter==choice)Glyph(Mark.Check,18.dp)
                }
            }
        }
    }
}

@Composable
fun PlateScreen(plate: Plate, settings: Settings, back: () -> Unit, favorite: () -> Unit, use: () -> Unit,
                 download:(android.net.Uri)->Unit={},daily:()->Unit={},apply: (Boolean,WallpaperTarget) -> Unit) {
    var mode by rememberSaveable(plate.id) { mutableStateOf("Still") }
    var target by rememberSaveable(plate.id) {mutableStateOf(WallpaperTarget.Home)}
    var fullPreview by rememberSaveable(plate.id) {mutableStateOf(false)}
    var confirm by rememberSaveable { mutableStateOf(false) }
    val saved = plate.id in settings.favorites
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) {uri->uri?.let(download)}
    var showClock by rememberSaveable {mutableStateOf(true)}
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=22.dp, vertical=10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconAction(Mark.Back, "Back", back); Spacer(Modifier.width(8.dp)); Label("THE PRINT ROOM", modifier=Modifier.weight(1f))
            IconAction(Mark.Heart, if (saved) "Remove favorite" else "Favorite artwork", favorite, saved)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(284.dp).clickable(role=Role.Button,onClickLabel="Preview full screen"){fullPreview=true}) {
            WallpaperPreview(plate,settings,mode=="Depth",showClock,false)
            Label("Full preview  ↗",Modifier.align(Alignment.BottomEnd).background(Ink.copy(.88f)).padding(8.dp), Paper)
        }
        Spacer(Modifier.height(12.dp))
        GlassPanel(Modifier.fillMaxWidth(),backdrop=plate) {
        Column(Modifier.padding(horizontal=14.dp,vertical=4.dp)) {
        Spacer(Modifier.height(17.dp)); Label("PLATE ${plate.number}   /   ${plate.family}"); Title(plate.title, 32.sp)
        Text(plate.mood, Modifier.padding(vertical=10.dp), color=Muted, fontSize=15.sp)
        Row(Modifier.semantics(mergeDescendants=true) { contentDescription = "Palette: ${plate.pigments.joinToString()}" },
            verticalAlignment=Alignment.CenterVertically) {
            Label("PALETTE"); Spacer(Modifier.width(12.dp))
            plate.pigments.forEach { Box(Modifier.padding(end=5.dp).size(18.dp).background(Color(android.graphics.Color.parseColor(it)), CircleShape)) }
        }
        Spacer(Modifier.height(18.dp)); Rule(); Spacer(Modifier.height(12.dp))
        Label("DEVICE WALLPAPER"); Choices(listOf("Still","Depth"), mode) { mode=it }
        if(mode=="Still") {
            Label("Apply to")
            Choices(WallpaperTarget.entries.map {it.label},target.label) {label->target=WallpaperTarget.entries.first {it.label==label}}
        } else {
            Text(if (!settings.depth || settings.look.reduceMotion || settings.look.quality==Quality.Saver)
                "Movement is off in Settings. Android controls where live wallpaper can appear."
            else "Tilt gently for depth. Android controls where live wallpaper can appear.",fontSize=13.sp,color=Muted)
        }
        Spacer(Modifier.height(14.dp)); Primary("Use wallpaper", { confirm=true })
        TextButton(use, Modifier.fillMaxWidth()) { Text("Use on Today screen") }
        TextButton(daily,Modifier.fillMaxWidth()) {Text(if(settings.look.rotation==Rotation.Daily)"Wallpaper of the Day · On" else "Wallpaper of the Day")}
        TextButton({picker.launch("Aurelia - ${plate.title}.png")},Modifier.fillMaxWidth()) {Text("Download PNG")}
        }
        }
    }
    if (confirm) Confirmation(if (mode=="Still") "Apply to ${target.description}?" else "Preview depth wallpaper?",
        if (mode=="Still") "Set ${plate.title} as the wallpaper on your ${target.description}?" else "Open Android’s preview for ${plate.title}. Choose Set wallpaper there to finish.",
        if (mode=="Still") "Apply" else "Open preview", { confirm=false }) { confirm=false; apply(mode=="Depth",target) }
    if(fullPreview) Dialog({fullPreview=false},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Box(Modifier.fillMaxSize().background(Ink)) {
            WallpaperPreview(plate,settings,mode=="Depth",showClock,true)
            Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(18.dp).background(Ink.copy(.9f),CircleShape),
                verticalAlignment=Alignment.CenterVertically) {
                TextButton({showClock=!showClock}) {Text(if(showClock)"Hide safe-zone overlay" else "Show safe-zone overlay")}
                IconAction(Mark.Close,"Close preview",{fullPreview=false})
            }
        }
    }
}

@Composable private fun WallpaperPreview(plate:Plate,settings:Settings,depth:Boolean,clock:Boolean,full:Boolean) {
    val now=timeNow()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Artwork(plate,Modifier.fillMaxSize().semantics {contentDescription=plate.mood}, depth && settings.depth)
        val end=with(androidx.compose.ui.platform.LocalDensity.current){maxHeight.toPx()*.48f}
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Color(0x96100e0b),Color(0x00100e0b)),endY=end)))
        if(clock) {
            Column(Modifier.align(if(full)Alignment.TopCenter else Alignment.TopStart)
                .then(if(full)Modifier.statusBarsPadding().padding(top=54.dp) else Modifier.padding(16.dp))) {
                Text(localTime(now,if(settings.clock24)"HH:mm" else "h:mm a"),fontSize=if(full)54.sp else 34.sp,
                    fontFamily=Display,color=Paper)
                if(full)Text(localTime(now,"EEEE, MMMM d"),Modifier.align(Alignment.CenterHorizontally),color=Paper)
                if(full)Text("Clock & text-safe zone",Modifier.align(Alignment.CenterHorizontally).padding(top=16.dp),color=Paper,fontSize=12.sp)
            }
        }
    }
}

@Preview(widthDp=393, heightDp=760)
@Composable private fun GalleryPreview() = AureliaTheme { GalleryScreen(Settings()) {} }
