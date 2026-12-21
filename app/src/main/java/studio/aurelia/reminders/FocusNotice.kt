package studio.aurelia.reminders

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.flow.first
import studio.aurelia.MainActivity
import studio.aurelia.R
import studio.aurelia.domain.FocusSession
import studio.aurelia.journal
import java.util.concurrent.TimeUnit

class FocusNotice(private val context: Context) {
    private val manager get()=context.getSystemService(NotificationManager::class.java)
    private val work get()=WorkManager.getInstance(context)
    suspend fun sync(session:FocusSession) {
        val end=session.deadline
        if(end==null || end<=System.currentTimeMillis()) {
            cancel()
            return
        }
        val request=OneTimeWorkRequestBuilder<FocusWorker>()
            .setInputData(workDataOf("deadline" to end)).addTag("focus")
            .setInitialDelay((end-System.currentTimeMillis()).coerceAtLeast(0),TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork("focus/$end",ExistingWorkPolicy.KEEP,request).await()
        if(!notificationAccess(context,FOCUS_CHANNEL)) return
        val open=MainActivity.todayIntent(context).putExtra("focus",true)
        if(session.gateApp!=null) open.setAction(studio.aurelia.gates.GATE_ACTION)
            .setData(android.net.Uri.parse("aurelia://pause/${session.gateApp}"))
        val intent=PendingIntent.getActivity(context,4,open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(4,NotificationCompat.Builder(context,FOCUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_sun).setSilent(true).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle(if(session.resting) "Break timer" else "Focus in progress")
            .setContentText("Tap to return to your timer").setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setSortKey("1").setPriority(NotificationCompat.PRIORITY_LOW)
            .setWhen(end).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter((end-System.currentTimeMillis()).coerceAtLeast(1))
            .setContentIntent(intent).build())
    }
    suspend fun cancel() {
        manager.cancel(4)
        work.cancelAllWorkByTag("focus").await()
    }
}

class FocusWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val journal=applicationContext.journal
        if(journal.prefs.focus.first().deadline!=inputData.getLong("deadline",0)) return Result.success()
        if(System.currentTimeMillis()<inputData.getLong("deadline",0))return Result.retry()
        journal.creditFocus()
        return Result.success()
    }
}
