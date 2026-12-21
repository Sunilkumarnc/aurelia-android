package studio.aurelia.gates

import android.app.*
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.flow.first
import studio.aurelia.MainActivity
import studio.aurelia.R
import studio.aurelia.domain.*
import studio.aurelia.journal
import studio.aurelia.reminders.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

const val GATE_ACTION="studio.aurelia.PAUSE"
data class GateApp(val id:String,val name:String,val icon:android.graphics.drawable.Drawable)

class GateAccess(private val context:Context) {
    private val packages=context.packageManager
    private fun protectedApps():Set<String> {
        val defaults=listOfNotNull(context.packageName,Telephony.Sms.getDefaultSmsPackage(context),
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage)
        val roles=listOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0")),Intent(android.provider.Settings.ACTION_SETTINGS),
            Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),Intent(Intent.ACTION_DIAL))
        return (defaults+roles.flatMap { intent->
            packages.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }
        }).toSet()
    }
    private fun app(id:String,protected:Set<String>):GateApp? {
        if(!GateSafety.eligible(id,protected))return null
        return runCatching {
            val info=packages.getPackageInfo(id,PackageManager.GET_SERVICES)
            val sensitive=info.services.orEmpty().any {
                it.permission in setOf("android.permission.BIND_ACCESSIBILITY_SERVICE",
                    "android.permission.BIND_NFC_SERVICE","android.permission.BIND_INCALL_SERVICE",
                    "android.permission.BIND_AUTOFILL_SERVICE","android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE")
            }
            if(!GateSafety.eligible(id,protected,sensitive) || packages.getLaunchIntentForPackage(id)==null)return null
            GateApp(id,packages.getApplicationLabel(info.applicationInfo).toString(),packages.getApplicationIcon(id))
        }.getOrNull()
    }
    fun installed():List<GateApp> {
        val protected=protectedApps()
        return GateSafety.entertainment.mapNotNull {app(it,protected)}.sortedBy {it.name}
    }
    fun resolve(id:String)=app(id,protectedApps())
    fun launch(id:String):Boolean {
        if(resolve(id)==null)return false
        val intent=packages.getLaunchIntentForPackage(id) ?:return false
        if(intent.component?.packageName!=id)return false
        return runCatching {context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess
    }
    fun pin(rule:GateRule):Boolean {
        if(resolve(rule.app)==null)return false
        val shortcuts=context.getSystemService(ShortcutManager::class.java)
        if(!shortcuts.isRequestPinShortcutSupported)return false
        val shortcut=ShortcutInfo.Builder(context,"pause.${rule.app}")
            .setShortLabel("Pause · ${rule.name}").setLongLabel("Aurelia · ${rule.name}")
            .setIcon(Icon.createWithResource(context,R.drawable.app_icon))
            .setIntent(Intent(context,MainActivity::class.java).setAction(GATE_ACTION)
                .setData(Uri.parse("aurelia://pause/${rule.app}"))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)).build()
        return runCatching {shortcuts.requestPinShortcut(shortcut,null)}.getOrDefault(false)
    }
    fun updateShortcut(id:String,removed:Boolean) {
        // Only the launcher can remove a pinned icon. Invalidate its action when the rule is gone.
        runCatching {
            val shortcuts=context.getSystemService(ShortcutManager::class.java)
            val keys=listOf("pause.$id")
            if (removed) shortcuts.disableShortcuts(keys,"This pause was removed from Aurelia.")
            else shortcuts.enableShortcuts(keys)
        }
    }
    fun hasUsageAccess():Boolean {
        val ops=context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val result=if(Build.VERSION.SDK_INT>=29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),context.packageName)
        return result==AppOpsManager.MODE_ALLOWED
    }
    fun usage(ids:Set<String>):Map<String,Long> {
        if(!hasUsageAccess() || ids.isEmpty())return emptyMap()
        val start=LocalDate.now().at(LocalTime.MIDNIGHT)
        val stats=context.getSystemService(UsageStatsManager::class.java)
        return runCatching {
            stats.queryAndAggregateUsageStats(start,System.currentTimeMillis())
                .filterKeys {it in ids && it in GateSafety.entertainment}
                .mapValues {it.value.totalTimeInForeground/60_000L}
        }.getOrDefault(emptyMap())
    }
}

class SessionLimit(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val app=inputData.getString("app") ?:return Result.failure()
        val prefs=applicationContext.journal.prefs
        if(!prefs.settings.first().gatesEnabled || !notificationAccess(applicationContext,FOCUS_CHANNEL) ||
            GateAccess(applicationContext).resolve(app)==null)return Result.success()
        val rule=prefs.rules.first().find {it.app==app && it.until==inputData.getLong("end",-1)} ?:return Result.success()
        if(rule.until>System.currentTimeMillis())return Result.retry()
        val intent=PendingIntent.getActivity(applicationContext,5,MainActivity.todayIntent(applicationContext),PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(applicationContext,FOCUS_CHANNEL).setSmallIcon(R.drawable.ic_sun)
            .setSilent(true).setContentTitle("A moment to check in").setContentText("Your chosen session time is up.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).build()
        applicationContext.getSystemService(NotificationManager::class.java).notify("gate/$app",5,notification)
        return Result.success()
    }
    companion object {
        suspend fun cancel(context: Context, app: String) {
            WorkManager.getInstance(context).cancelUniqueWork("gate/$app").await()
            context.getSystemService(NotificationManager::class.java).cancel("gate/$app",5)
        }
        suspend fun schedule(context:Context,app:String,until:Long) {
            context.getSystemService(NotificationManager::class.java).cancel("gate/$app",5)
            val request=OneTimeWorkRequestBuilder<SessionLimit>().addTag("gate")
                .setInputData(workDataOf("app" to app,"end" to until))
                .setInitialDelay((until-System.currentTimeMillis()).coerceAtLeast(0),TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("gate/$app",ExistingWorkPolicy.REPLACE,request).await()
        }
        suspend fun clear(context:Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag("gate").await()
            val manager=context.getSystemService(NotificationManager::class.java)
            manager.activeNotifications.filter {it.id==5}.forEach {manager.cancel(it.tag,5)}
        }
    }
}
