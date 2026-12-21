package studio.aurelia.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import studio.aurelia.domain.*
import org.json.JSONObject

class Preferences(context: Context) {
    private val store = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile("aurelia")
    }
    private val clock = booleanPreferencesKey("clock24")
    private val movement = booleanPreferencesKey("depth")
    private val warm = booleanPreferencesKey("warm")
    private val reminders = booleanPreferencesKey("reminders")
    private val enabledSince = longPreferencesKey("reminders_since")
    private val plate = stringPreferencesKey("plate")
    private val favorites = stringSetPreferencesKey("favorites")
    private val intention = stringPreferencesKey("intention")
    private val intentionDay = longPreferencesKey("intention_day")
    private val focusEnabled = booleanPreferencesKey("focus_enabled")
    private val gates = booleanPreferencesKey("gates")
    private val rulesKey=stringSetPreferencesKey("gate_rules")
    private fun GateRule.encode()=JSONObject().put("app",app).put("name",name).put("action",action.name)
        .put("task",task).put("focus",focus).put("limit",limit)
        .put("schedule",schedule.name).put("start",start).put("end",end).put("until",until).toString()
    private fun decodeRule(value:String):GateRule?=runCatching {
        val o=JSONObject(value)
        GateRule(o.getString("app"),o.getString("name"),GateAction.valueOf(o.getString("action")),o.getString("task"),
            o.getInt("focus"),o.getInt("limit"),GateSchedule.valueOf(o.getString("schedule")),o.getInt("start"),
            o.getInt("end"),o.getLong("until")).takeIf { it.app in GateSafety.entertainment }
    }.getOrNull()
    val rules=store.data.map {it[rulesKey].orEmpty().mapNotNull(::decodeRule).sortedBy {r->r.name}}.distinctUntilChanged()
    suspend fun gate(rule:GateRule,remove:Boolean=false) {
        require(rule.app in GateSafety.entertainment)
        store.edit {
            val rest=it[rulesKey].orEmpty().filterNot { old->decodeRule(old)?.app==rule.app }.toSet()
            it[rulesKey]=if(remove) rest else rest+rule.encode()
        }
    }
    private val theme=stringPreferencesKey("theme")
    private val glass=stringPreferencesKey("glass")
    private val quality=stringPreferencesKey("quality")
    private val lessMotion=booleanPreferencesKey("reduce_motion")
    private val lessGlass=booleanPreferencesKey("reduce_transparency")
    private val rotation=stringPreferencesKey("rotation")
    private val downloads=stringSetPreferencesKey("downloads")
    private val usage = stringPreferencesKey("usage")
    private val details = booleanPreferencesKey("lock_details")
    private val capture = booleanPreferencesKey("quick_capture")
    private val captureUndo = stringPreferencesKey("capture_undo")
    val captured=store.data.map {values->runCatching {
        val receipt=JSONObject(values[captureUndo] ?: return@map null)
        Task(id=receipt.getString("id"),title=receipt.getString("title"),createdAt=receipt.getLong("created"),inbox=true)
    }.getOrNull()}
    suspend fun captured(task:Task?) {store.edit {
        if(task==null) it.remove(captureUndo)
        else it[captureUndo]=JSONObject().put("id",task.id).put("title",task.title).put("created",task.createdAt).toString()
    }}
    private val nano = booleanPreferencesKey("nano_enabled")
    private val rest = booleanPreferencesKey("rest")
    private val breakLength = intPreferencesKey("break_length")
    private val focusLine=stringPreferencesKey("focus_intention")
    private val resetPending = booleanPreferencesKey("reset_pending")
    private val minutes = intPreferencesKey("focus_minutes")
    private val taskId = stringPreferencesKey("focus_task_id")
    private val selectedDue = longPreferencesKey("focus_due")
    private val gateApp = stringPreferencesKey("gate_app")
    private val gateDuration = intPreferencesKey("gate_minutes")
    private val subject = stringPreferencesKey("focus_task_title")
    private val ambience = stringPreferencesKey("ambience")
    private val deadline = longPreferencesKey("focus_deadline")
    private val paused = longPreferencesKey("focus_paused")

    val settings = store.data.map {
        Settings(it[clock] ?: false, it[movement] ?: true, it[warm] ?: true, it[reminders] ?: false,
            it[plate] ?: "renaissance", it[favorites].orEmpty(),
            it[usage].orEmpty(), it[details] ?: false, it[capture] ?: false, it[nano] ?: false,
            it[intention].orEmpty(),it[focusEnabled] ?: true,it[gates] ?: false,
            Appearance(Theme.valueOf(it[theme] ?: "Luxury"),Glass.valueOf(it[glass] ?: "Soft"),
                Quality.valueOf(it[quality] ?: "Balanced"),it[lessGlass] ?: false,it[lessMotion] ?: false,
                Rotation.valueOf(it[rotation] ?: "Fixed")),it[downloads].orEmpty(),it[enabledSince] ?: 0L,it[intentionDay])
    }.distinctUntilChanged()
    val focus = store.data.map { values ->
        val gate = values[gateApp]
        FocusSession(
            minutes = values[gateDuration] ?: values[minutes] ?: 25,
            taskId = values[taskId].takeIf { gate == null },
            subject = if (gate == null) values[subject].orEmpty() else "Intent Gate",
            ambience = if (gate == null) Ambience.valueOf(values[ambience] ?: "Silent") else Ambience.Silent,
            deadline = values[deadline],
            pausedMillis = values[paused],
            breakMinutes = values[breakLength] ?: 5,
            resting = values[rest] ?: false,
            intention = if (gate == null) values[focusLine].orEmpty() else "",
            taskDue = values[selectedDue],
            gateApp = gate
        )
    }.distinctUntilChanged()

    suspend fun clock24(value: Boolean) { store.edit { it[clock] = value } }
    suspend fun intention(value: String) {
        store.edit { it[intention]=value.trim().take(100); it[intentionDay]=java.time.LocalDate.now().toEpochDay() }
    }
    suspend fun gates(value: Boolean) {
        store.edit { values->
            values[gates]=value
            if(!value) values[rulesKey]=values[rulesKey].orEmpty().mapNotNull(::decodeRule)
                .map { it.copy(until=0L).encode() }.toSet()
        }
    }
    suspend fun focusEnabled(value: Boolean) { store.edit { it[focusEnabled]=value } }
    suspend fun markReset() { store.edit { it[resetPending] = true } }
    val needsReset = store.data.map { it[resetPending] == true }
    suspend fun depth(value: Boolean) { store.edit { it[movement] = value } }
    suspend fun palette(value: Boolean) { store.edit { it[warm] = value } }
    private fun MutablePreferences.setReminders(value: Boolean) {
        if (value && this[reminders] != true) this[enabledSince] = System.currentTimeMillis()
        this[reminders] = value
    }
    suspend fun allowReminders(value: Boolean) { store.edit { it.setReminders(value) } }
    suspend fun onboarding(use: String, show: Boolean, allow: Boolean, focus:Boolean, enableGates:Boolean) {
        store.edit { it[usage]=use; it[details]=show; it.setReminders(allow); it[focusEnabled]=focus; it[gates]=enableGates }
    }
    suspend fun intendedUse(value:String) {
        if(value in intendedUses) store.edit {it[usage]=value}
    }
    suspend fun privacy(value: Boolean) { store.edit { it[details]=value } }
    suspend fun quickCapture(value: Boolean) { store.edit { it[capture]=value } }
    suspend fun intelligence(value: Boolean) { store.edit { it[nano]=value } }
    suspend fun selectPlate(id: String) { store.edit { it[plate] = id;it[rotation]="Fixed" } }
    suspend fun downloaded(id:String) {store.edit { it[downloads]=it[downloads].orEmpty()+id }}
    suspend fun appearance(look:Appearance) {
        store.edit {
            if((it[theme] ?: "Luxury")!=look.theme.name) {
                it[plate]=look.theme.artwork;it[rotation]="Fixed"
            } else it[rotation]=look.rotation.name
            it[theme]=look.theme.name;it[glass]=look.glass.name;it[quality]=look.quality.name
            it[lessGlass]=look.reduceTransparency;it[lessMotion]=look.reduceMotion
        }
    }
    suspend fun favorite(id: String) {
        store.edit {
            val saved = it[favorites].orEmpty()
            it[favorites] = if (id in saved) saved - id else saved + id
        }
    }
    suspend fun duration(value: Int) {
        store.edit { if (it[deadline] == null && it[paused] == null) it[minutes] = value.coerceIn(1, 180) }
    }
    suspend fun sound(value: Ambience) { store.edit { it[ambience] = value.name } }
    suspend fun focusIntention(value:String) {store.edit {it[focusLine]=value.trim().take(160)}}
    suspend fun selectTask(task: Task?) {
        store.edit {
            if (it[deadline] == null && it[paused] == null) {
                if(it[taskId]!=task?.id)it.remove(focusLine)
                if (task != null) it[taskId] = task.id else it.remove(taskId)
                it[subject] = task?.title.orEmpty()
            }
        }
    }
    suspend fun start(tasks: List<Task>, now:Long=System.currentTimeMillis()) {
        store.edit {
            if (it[deadline] == null) {
                if (it[paused] == null && it[rest] != true) {
                    val selected = tasks.find { task -> task.active() && task.id == it[taskId] }
                    if (selected == null) {
                        if (it[taskId] != null) it.remove(focusLine)
                        it.remove(taskId)
                    }
                    if (selected?.dueAt != null) it[selectedDue] = selected.dueAt else it.remove(selectedDue)
                    it[subject] = selected?.title.orEmpty()
                }
                it[deadline] = now + (it[paused] ?: (it[minutes] ?: 25) * 60_000L)
                it.remove(paused)
            }
        }
    }
    suspend fun startGate(rule:GateRule) {
        store.edit {
            if (it[deadline]!=null || it[paused]!=null || it[gates]!=true ||
                it[rulesKey].orEmpty().none {entry -> decodeRule(entry)==rule}) return@edit
            val duration = rule.focus.coerceIn(1,180)
            it[gateApp]=rule.app
            it[gateDuration]=duration
            it[deadline]=System.currentTimeMillis()+duration*60_000L
        }
    }
    suspend fun pause() {
        store.edit {
            val end = it[deadline] ?: return@edit
            if(end<=System.currentTimeMillis()) return@edit
            it[paused] = (end - System.currentTimeMillis()).coerceAtLeast(0)
            it.remove(deadline)
        }
    }
    suspend fun breakDuration(value:Int) { store.edit { it[breakLength]=value.coerceIn(1,60) } }
    suspend fun startBreak() {
        store.edit {
            it[deadline]=System.currentTimeMillis()+(it[breakLength] ?: 5)*60_000L
            it.remove(paused); it[rest]=true
        }
    }
    suspend fun end() {
        store.edit {
            it.remove(deadline); it.remove(paused); it.remove(rest)
            it.remove(selectedDue); it.remove(gateApp); it.remove(gateDuration)
        }
    }
    suspend fun clear() { store.edit { it.clear() } }
    suspend fun export():JSONObject {
        val json=JSONObject()
        store.data.first().asMap().forEach { (key,value)->
            json.put(key.name,if(value is Set<*>) org.json.JSONArray(value.toList()) else value)
        }
        return json
    }
}
