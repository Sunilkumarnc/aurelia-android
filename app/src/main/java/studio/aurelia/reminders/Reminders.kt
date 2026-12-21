package studio.aurelia.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.AlarmManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import kotlinx.coroutines.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import studio.aurelia.MainActivity
import studio.aurelia.R
import studio.aurelia.domain.Task
import studio.aurelia.domain.Importance
import studio.aurelia.domain.active
import studio.aurelia.journal
import java.util.concurrent.TimeUnit

const val REMINDER_CHANNEL = "task-reminders"
const val CAPTURE_CHANNEL = "capture"
const val FOCUS_CHANNEL = "focus"
const val IMPORTANT_CHANNEL = "important"
const val ALARM_CHANNEL = "alarm"
const val HABIT_CHANNEL = "habits"
const val REPLY_KEY = "thought"
val notificationChannels = linkedMapOf(
    REMINDER_CHANNEL to "Gentle reminders", IMPORTANT_CHANNEL to "Important reminders",
    ALARM_CHANNEL to "Alarm-level reminders", HABIT_CHANNEL to "Habits",
    FOCUS_CHANNEL to "Focus timer", CAPTURE_CHANNEL to "Quick capture"
)
fun exactAllowed(context:Context)=Build.VERSION.SDK_INT<31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
fun channelFor(task:Task)=when {
    task.habit -> HABIT_CHANNEL
    task.importance==Importance.Alarm -> ALARM_CHANNEL
    task.importance==Importance.Important -> IMPORTANT_CHANNEL
    else -> REMINDER_CHANNEL
}
fun notificationPermission(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

fun notificationAccess(context: Context, channel: String = REMINDER_CHANNEL): Boolean =
    notificationPermission(context) && (context.getSystemService(NotificationManager::class.java)
        .getNotificationChannel(channel)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE

fun enabledChannels(context:Context):Set<String> {
    if (!notificationPermission(context)) return emptySet()
    return context.getSystemService(NotificationManager::class.java).notificationChannels
        .filter { it.importance!=NotificationManager.IMPORTANCE_NONE && it.id in notificationChannels }
        .mapTo(mutableSetOf()) {it.id}
}

class Reminders(private val context: Context) {
    private val work get() = WorkManager.getInstance(context)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val alarms get()=context.getSystemService(AlarmManager::class.java)
    init {
        manager.createNotificationChannels(notificationChannels.map { (id, label) ->
            val level=when(id) {
                ALARM_CHANNEL,IMPORTANT_CHANNEL -> NotificationManager.IMPORTANCE_HIGH
                REMINDER_CHANNEL -> NotificationManager.IMPORTANCE_DEFAULT
                else -> NotificationManager.IMPORTANCE_LOW
            }
            NotificationChannel(id,label,level).apply {
                if (id!=ALARM_CHANNEL) return@apply
                val attrs=android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
                setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI,attrs)
            }
        })
    }

    private fun alarmIntent(id:String,stamp:Long,create:Boolean):PendingIntent? {
        val intent=Intent(context,ExactReminder::class.java).setData(Uri.parse("aurelia://alarm/$id"))
            .putExtra("task",id).putExtra("at",stamp)
        return PendingIntent.getBroadcast(context,0,intent,PendingIntent.FLAG_IMMUTABLE or
            if(create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
    }
    fun cancelAlarm(id:String) {
        alarmIntent(id,0,false)?.let { alarms.cancel(it);it.cancel() }
    }

    private fun scheduleAlarm(task:Task,at:Long) {
        if(!notificationAccess(context,ALARM_CHANNEL)) {
            cancelAlarm(task.id)
            return
        }
        val operation=alarmIntent(task.id,at,true) ?:return
        // Only user-selected alarm-level tasks may wake the phone. Android can batch inexact alarms.
        val exact=exactAllowed(context) && runCatching {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,operation)
        }.isSuccess
        if(!exact) runCatching {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,operation)
        }
        // A revoked grant, OEM restriction or system alarm limit still leaves the WorkManager job.
    }

    suspend fun schedule(task: Task) {
        val at = task.reminderAt ?: return
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
        if (!task.active() || at==task.deliveredAt) return
        if (delay>0 && channelFor(task)==ALARM_CHANNEL) scheduleAlarm(task,at)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(workDataOf("id" to task.id, "at" to at))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS).addTag(REMINDER_CHANNEL).addTag("task-${task.id}").build()
        work.enqueueUniqueWork("task-${task.id}-$at", ExistingWorkPolicy.KEEP, request).await()
    }
    suspend fun cancel(id: String) {
        cancelAlarm(id)
        work.cancelAllWorkByTag("task-$id").await()
        manager.cancel(id, 1)
    }
    suspend fun clear() {
        work.cancelAllWorkByTag(REMINDER_CHANNEL).await()
        removeTaskNotices()
    }
    fun removeTaskNotices() {
        manager.activeNotifications.filter { it.id==1 }.forEach { manager.cancel(it.tag,it.id) }
    }
    private val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    fun undoNotice(id:String,stamp:Long,channel:String=REMINDER_CHANNEL) {
        if(!notificationAccess(context,channel)) return
        val undo=Intent(context,ReminderAction::class.java).setAction("Undo")
            .setData(Uri.parse("aurelia://undo/$id/$stamp")).putExtra("task",id).putExtra("stamp",stamp)
        val button=PendingIntent.getBroadcast(context,0,undo,flags)
        manager.notify(id,1,NotificationCompat.Builder(context,channel).setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Task completed").addAction(0,"Undo completion",button)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setSilent(true).setTimeoutAfter(30_000).build())
    }
    fun capture(enabled: Boolean) {
        if (!enabled) { manager.cancel(2);cancelCaptureConfirmation(); return }
        if (!notificationAccess(context,CAPTURE_CHANNEL)) return
        val open=PendingIntent.getActivity(context,2,MainActivity.todayIntent(context).putExtra("capture",true),flags)
        val reply=RemoteInput.Builder(REPLY_KEY).setLabel("Add a short task").build()
        val input=Intent(context,ThoughtReceiver::class.java).setAction("studio.aurelia.ADD_THOUGHT")
        val mutable=if(Build.VERSION.SDK_INT>=31) PendingIntent.FLAG_MUTABLE else 0
        val pending=PendingIntent.getBroadcast(context,3,input,PendingIntent.FLAG_UPDATE_CURRENT or mutable)
        val add=NotificationCompat.Action.Builder(R.drawable.ic_sun,"Add thought",pending)
            .addRemoteInput(reply).setAllowGeneratedReplies(false).setAuthenticationRequired(true).build()
        manager.notify(2,NotificationCompat.Builder(context,CAPTURE_CHANNEL).setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Quick capture").setContentText("Add a task to your Inbox").setOngoing(true)
            .addAction(add).addAction(0,"Open capture",open).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(true).setShowWhen(false).setSortKey("0").setContentIntent(open).build())
    }
    fun cancelCaptureConfirmation() {manager.cancel(6)}
    fun captured(task:Task) {
        if(!notificationAccess(context,CAPTURE_CHANNEL))return
        val undo=Intent(context,ThoughtReceiver::class.java).setAction("studio.aurelia.UNDO_THOUGHT")
            .setData(Uri.parse("aurelia://capture-undo/${task.id}/${task.createdAt}"))
            .putExtra("task",task.id).putExtra("stamp",task.createdAt)
        manager.notify(6,NotificationCompat.Builder(context,CAPTURE_CHANNEL).setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Saved to Inbox").setSilent(true).setSortKey("0").setTimeoutAfter(30_000)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0,"Undo",PendingIntent.getBroadcast(context,6,undo,flags)).build())
    }
    fun notify(task: Task, details: Boolean, stamp: Long):Boolean {
        val channel = channelFor(task)
        if (!notificationAccess(context,channel)) return false
        val uri = Uri.parse("aurelia://task/${task.id}/$stamp")
        val open = PendingIntent.getActivity(context,0,MainActivity.todayIntent(context).setData(uri).putExtra("task",task.id),flags)
        val title = if (details) task.title else "Aurelia reminder"
        val public=NotificationCompat.Builder(context,channel).setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Aurelia reminder").setContentText("Unlock to view task").setContentIntent(open).build()
        val notice = NotificationCompat.Builder(context,channel)
            .setSmallIcon(R.drawable.ic_sun).setContentTitle(title)
            .setContentText(if (details) task.category.name else "Open Aurelia to see your task")
            .setVisibility(if (details) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(task.habit).setContentIntent(open).setAutoCancel(true)
            .setCategory(if(channel==ALARM_CHANNEL) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
        if (!details) notice.setPublicVersion(public)
        // Android exposes at most three standard buttons. Include every action in the expanded template.
        val expanded=RemoteViews(context.packageName,R.layout.reminder_actions)
        expanded.setTextViewText(R.id.notice_title,title)
        expanded.setOnClickPendingIntent(R.id.open_task,open)
        val actions = mapOf(R.id.complete_task to "Complete",R.id.ten to "Snooze 10 min",R.id.hour to "Snooze 1 hour",R.id.tomorrow to "Tomorrow")
        actions.entries.forEach { (view,action) ->
            val intent=Intent(context, ReminderAction::class.java).setData(uri.buildUpon().appendPath(action).build())
                .putExtra("task",task.id).putExtra("stamp",stamp).setAction(action)
            val pending=PendingIntent.getBroadcast(context,0,intent,flags)
            expanded.setOnClickPendingIntent(view,pending)
        }
        notice.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomBigContentView(expanded)
        return try {
            manager.notify(task.id,1,notice.build())
            true
        } catch (_:SecurityException) { false }
    }
}

private fun BroadcastReceiver.runAsync(block:suspend ()->Unit) {
    val result=goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try { block() } finally { result?.finish() }
    }
}

class ExactReminder:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val id=intent.getStringExtra("task") ?:return
        runAsync {context.journal.deliver(id,intent.getLongExtra("at",-1))}
    }
}

class RestoreReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> runAsync {
                WorkManager.getInstance(context).enqueueUniqueWork("restore",ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<RestoreWorker>().build()).await()
            }
        }
    }
}

class RestoreWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        applicationContext.journal.reconcile()
        return Result.success()
    }
}

class ThoughtReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action=="studio.aurelia.UNDO_THOUGHT") {
            val id=intent.getStringExtra("task") ?:return
            runAsync {context.journal.undoCapture(id,intent.getLongExtra("stamp",-1))}
            return
        }
        val text=RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_KEY)?.toString()?.trim()?.take(80)
        if(text.isNullOrEmpty())return
        runAsync { context.journal.captureReply(text) }
    }
}

class ReminderAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id=intent.getStringExtra("task") ?: return
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val stamp=intent.getLongExtra("stamp",-1)
                if(intent.action=="Undo") context.journal.undo(id,stamp)
                else context.journal.notificationAction(id,stamp,intent.action.orEmpty())
            }
            finally { pending?.finish() }
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        return if(applicationContext.journal.deliver(id, inputData.getLong("at", -1))) Result.success() else Result.retry()
    }
}
