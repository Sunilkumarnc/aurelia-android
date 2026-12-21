package studio.aurelia.domain

import java.time.LocalDateTime

enum class GateAction(val label:String) {
    Task("Complete a task"), Focus("Focus first"), Wait("30 seconds & intention"), Limit("Limited session")
}
enum class GateSchedule(val label:String) {
    Always("Always"), Work("Work hours"), Evening("Evening"), Custom("Custom")
}
data class GateRule(
    val app:String, val name:String, val action:GateAction=GateAction.Wait,
    val task:String="", val focus:Int=5, val limit:Int=10, val schedule:GateSchedule=GateSchedule.Always,
    val start:Int=540, val end:Int=1020, val until:Long=0
) {
    fun applies(at:LocalDateTime):Boolean {
        val minute=at.hour*60+at.minute
        return when(schedule) {
            GateSchedule.Always -> true
            GateSchedule.Work -> at.dayOfWeek.value<=5 && minute in 540 until 1020
            GateSchedule.Evening -> minute>=1080
            GateSchedule.Custom -> if(start<end) minute in start until end else minute>=start || minute<end
        }
    }
}

/** Deliberately closed list. Unknown packages never become pause targets. */
object GateSafety {
    val entertainment=setOf(
        "com.google.android.youtube","com.netflix.mediaclient","com.disney.disneyplus",
        "com.reddit.frontpage","com.pinterest","com.instagram.android","com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill","tv.twitch.android.app","com.hulu.plus","com.spotify.music",
        "com.amazon.avod.thirdpartyclient","com.crunchyroll.crunchyroid","com.imdb.mobile",
        "com.google.android.apps.youtube.music","com.tumblr","com.nianticlabs.pokemongo",
        "com.king.candycrushsaga","com.supercell.clashroyale","com.supercell.clashofclans"
    )
    fun eligible(packageName:String,protected:Set<String>,hasSensitiveService:Boolean=false)=
        packageName in entertainment && packageName !in protected && !hasSensitiveService
}
