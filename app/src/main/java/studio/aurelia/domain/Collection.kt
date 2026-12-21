package studio.aurelia.domain

data class Plate(
    val id: String, val number: String, val title: String, val family: String,
    val mood: String, val pigments: List<String>
)

val collection = listOf(
    Plate("renaissance", "01", "Renaissance Light", "Art", "Late light falling through a terracotta arcade.", listOf("#D5AD7D", "#AF704F", "#663F35", "#342E2B")),
    Plate("dutch", "02", "Dutch Still Life", "Art", "A quiet arrangement of fruit, stems and shadow.", listOf("#BA9058", "#8E503A", "#56614B", "#282F2B")),
    Plate("woodblock", "03", "Japanese Woodblock", "Art", "Tidal lines beneath a pale paper moon.", listOf("#DDD0AE", "#B66F59", "#648789", "#294A59")),
    Plate("deco", "04", "Art Deco Nocturne", "Cinematic", "Gilded fanwork in the blue of an empty theatre.", listOf("#C8A970", "#86724F", "#345256", "#1F3038")),
    Plate("surreal", "05", "Surreal Garden", "Art", "A suspended moon above a garden of folded hills.", listOf("#DBCBA8", "#B77D74", "#83899A", "#414C67")),
    Plate("mono", "06", "Monochrome Architecture", "Minimal", "Graphite colonnades, cut by a single shaft of light.", listOf("#D2CEC2", "#A29E94", "#666863", "#333732")),
    Plate("minimal", "07", "Quiet Geometry", "Minimal", "Balanced sandstone forms on a linen ground.", listOf("#D8C8A8", "#B8A181", "#827366", "#4B4B43")),
    Plate("cinema", "08", "Twilight Boulevard", "Cinematic", "A solitary avenue in the last amber light.", listOf("#E3B885", "#AB7970", "#646D88", "#2C394B")),
    Plate("monsoon","09","Monsoon Window","Nature","Rain beads on glass above layers of blue hills.",listOf("#B5C6BB","#71908B","#415F67","#1D343D")),
    Plate("library","10","Midnight Library","Dark","Lamplight settles on linen spines and dark oak.",listOf("#E7CA86","#B37848","#654438","#21202B")),
    Plate("desert","11","Desert Cinema","Cinematic","A low sun draws long shadows across saffron dunes.",listOf("#EFD8AA","#D69360","#A24E39","#4B3034")),
    Plate("dawn","12","Himalayan Dawn","Nature","Pale morning light above ridges of indigo and snow.",listOf("#F0D7AE","#C19083","#687D92","#28394C")),
    Plate("botanical","13","Botanical Study","Nature","An olive branch printed on a field of dark sage.",listOf("#D6C698","#96A078","#536754","#263D37")),
    Plate("ink","14","Indian Ink","Minimal","Ink-washed crags, a vermilion seal and drifting mist.",listOf("#DBD5C6","#AD583E","#797870","#212C2B")),
    Plate("atlas","15","Celestial Atlas","Dark","Fine brass meridians and a quiet field of stars.",listOf("#F0D3A4","#B39868","#38496A","#131C32")),
    Plate("rain","16","Neon Rain","Cinematic","Wet pavement reflects violet windows at dusk.",listOf("#E2BEA7","#AE6583","#515170","#20283B")),
    Plate("sunday","17","Sunday Sunlight","Warm","Cream plaster, honey light and long shadows from an open window.",listOf("#F1DEB5","#D2A778","#A6724C","#5E483B")),
    Plate("train","18","Train Window","Cinematic","A lake and a distant shore, framed in the last light of the journey.",listOf("#DDB88E","#AA7F6D","#4D7379","#243A42"))
)

fun plateById(id: String) = collection.firstOrNull { it.id == id } ?: collection.first()

fun Plate.matches(tag:String):Boolean = family==tag || when(tag) {
    "Warm" -> id in setOf("renaissance","dutch","minimal","library","desert","sunday","train")
    "Dark" -> id in setOf("deco","monsoon","rain","cinema","botanical")
    "Nature" -> id in setOf("woodblock","surreal","desert","train")
    "Art" -> id in setOf("ink","botanical","atlas")
    else -> false
}
fun dailyPlate(date:java.time.LocalDate)=collection[Math.floorMod(date.toEpochDay(),collection.size.toLong()).toInt()]
fun rotatedPlate(hour:Int)=plateById(when(hour) {
    in 5..11 -> "dawn"
    in 12..16 -> "sunday"
    in 17..20 -> "train"
    else -> "atlas"
})

enum class Theme(val title:String, val artwork:String, val ground:Long,val accent:Long) {
    Luxury("Quiet Luxury","renaissance",0xff191816,0xffddc294),
    Monsoon("Monsoon Room","monsoon",0xff121d21,0xffb2cfc5),
    Sunday("Sunday Morning","sunday",0xff241e19,0xffecc899),
    Library("Midnight Library","library",0xff1e171b,0xffdab583),
    Atlas("Celestial Atlas","atlas",0xff111625,0xffc4cbe7)
}
enum class Glass { Off, Soft, Rich }
enum class Quality(val label:String) { Saver("Battery Saver"), Balanced("Balanced"), Premium("Premium") }
enum class Rotation(val label:String) { Fixed("Fixed"), Daily("Daily"), Time("Time of day") }
enum class WallpaperTarget(val label:String, val description:String) {
    Home("Home","home screen"), Lock("Lock","lock screen"), Both("Both","home and lock screens")
}
data class Appearance(
    val theme:Theme=Theme.Luxury,
    val glass:Glass=Glass.Soft,
    val quality:Quality=Quality.Balanced,
    val reduceTransparency:Boolean=false,
    val reduceMotion:Boolean=false,
    val rotation:Rotation=Rotation.Fixed
)
fun Rotation.artwork(now:Long, fixedId:String)=when(this) {
    Rotation.Fixed -> plateById(fixedId)
    Rotation.Daily -> dailyPlate(now.local().toLocalDate())
    Rotation.Time -> rotatedPlate(now.local().hour)
}
fun Settings.currentPlate(now:Long)=look.rotation.artwork(now,plate)
