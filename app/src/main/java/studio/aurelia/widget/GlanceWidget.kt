package studio.aurelia.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.*
import studio.aurelia.MainActivity
import studio.aurelia.R
import studio.aurelia.domain.Task
import studio.aurelia.journal

class GlanceWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == COMPLETE) {
            val id = intent.data?.pathSegments?.firstOrNull() ?: return
            val due = intent.getLongExtra("due", -1).takeUnless { it == -1L }
            updateAsync { context.journal.complete(id,true,due,fromWidget=true) }
        } else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAsync { context.journal.refreshWidgets() }
    }
    override fun onAppWidgetOptionsChanged(context:Context,manager:AppWidgetManager,id:Int,options:android.os.Bundle) {
        updateAsync {context.journal.refreshWidgets()}
    }

    private fun updateAsync(block: suspend () -> Unit) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { block() } finally { result?.finish() } }
    }

    companion object {
        private const val COMPLETE = "studio.aurelia.COMPLETE"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun render(context: Context, tasks: List<Task>, clock24: Boolean) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, GlanceWidget::class.java))
            if (ids.isEmpty()) return
            ids.forEach { widgetId ->
                val options = manager.getAppWidgetOptions(widgetId)
                val short = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                val tall = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).coerceAtLeast(short)
                // Launchers report the landscape minimum and portrait maximum in the same bundle.
                val portrait = layout(context, tasks, clock24, tall)
                val views = if (short == tall) portrait else
                    RemoteViews(layout(context, tasks, clock24, short), portrait)
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun layout(context: Context, tasks: List<Task>, clock24: Boolean, height: Int): RemoteViews {
            val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
            val capacity = ((height - 24 - 54 * scale) / 48).toInt().coerceIn(1, 3)
            val views = RemoteViews(context.packageName, R.layout.glance_widget)
            views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0, MainActivity.todayIntent(context), FLAGS))
            views.setOnClickPendingIntent(R.id.capture, PendingIntent.getActivity(context, 2,
                MainActivity.todayIntent(context).putExtra("capture", true), FLAGS))
            val format = if (clock24) "HH:mm" else "h:mm a"
            views.setCharSequence(R.id.clock, "setFormat12Hour", format)
            views.setCharSequence(R.id.clock, "setFormat24Hour", format)
            views.setViewVisibility(R.id.empty, if (tasks.isEmpty()) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.count,"AURELIA    /    ${tasks.size} OPEN")
            val rows=listOf(R.id.row1,R.id.row2,R.id.row3)
            val checks=listOf(R.id.check1,R.id.check2,R.id.check3)
            val labels=listOf(R.id.title1,R.id.title2,R.id.title3)
            rows.forEachIndexed { i,row ->
                val task=tasks.getOrNull(i)?.takeIf {i<capacity}
                views.setViewVisibility(row, if (task!=null) View.VISIBLE else View.GONE)
                views.setTextViewText(labels[i], task?.title.orEmpty())
                views.setContentDescription(checks[i], task?.let { "Complete ${it.title}" }.orEmpty())
                if (task != null) {
                    // Each occurrence gets its own immutable intent, even if a launcher caches old views.
                    val intent = Intent(context, GlanceWidget::class.java)
                        .setAction(COMPLETE).setData(Uri.parse("aurelia://complete/${task.id}/${task.dueAt}"))
                        .putExtra("due",task.dueAt ?: -1L)
                    views.setOnClickPendingIntent(checks[i], PendingIntent.getBroadcast(context, 0, intent, FLAGS))
                    val open = MainActivity.todayIntent(context).setData(Uri.parse("aurelia://widget/${task.id}"))
                        .putExtra("task", task.id)
                    views.setOnClickPendingIntent(labels[i], PendingIntent.getActivity(context, 0, open, FLAGS))
                }
            }
            return views
        }
    }
}
