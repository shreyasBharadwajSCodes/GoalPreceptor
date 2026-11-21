package com.example.goalpreceptor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeType
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.LocalCubeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

internal class FocusTasks(cubes: List<Cube>) {
    private val hierarchy = activeCubeBranches(cubes).associateBy(Cube::id)
    val available = hierarchy.values.filter { it.details.type == CubeType.Task && !it.details.done }
    fun unfinished(id: String?) = hierarchy[id]?.takeUnless { it.details.done }
    private val today = LocalDate.now()
    val first = tasksOnDate(cubes, today, today, ZoneId.systemDefault())
        .firstOrNull { it.parentId == null && !it.details.done }?.let { hierarchy[it.id] } ?: available.firstOrNull()

    fun sibling(task: Cube): Cube? {
        val siblings = hierarchy.values.filter { it.parentId == task.parentId }
        val index = siblings.indexOfFirst { it.id == task.id }
        return (siblings.drop(index + 1) + siblings.take(index.coerceAtLeast(0)))
            .firstOrNull { !it.details.done && it.details.type == CubeType.Task }
    }

    fun parent(task: Cube) = task.parentId?.let(hierarchy::get)?.takeUnless { it.details.done }

    fun otherTree(task: Cube): Cube? {
        fun root(cube: Cube) = generateSequence(cube) { it.parentId?.let(hierarchy::get) }.last().id
        val currentRoot = root(task)
        return available.firstOrNull { root(it) != currentRoot }
    }
}

class FocusClockWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DONE && intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        scope.launch {
            try {
                val engine = LocalCubeEngine.open(context)
                if (intent.action == DONE) {
                    val id = intent.getIntExtra(ID, -1)
                    val taskId = intent.getStringExtra(TASK)
                    if (id in widgetIds(context) && taskId != null) complete(context, id, taskId, engine)
                }
                renderAll(context, engine.cubes.value)
            } catch (failure: Exception) {
                Log.e("FocusClock", "Could not update widget", failure)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = prefs(context).edit()
        appWidgetIds.forEach { edit.remove("task$it").remove("parent$it") }
        edit.apply()
    }

    companion object {
        internal const val ID = AppWidgetManager.EXTRA_APPWIDGET_ID
        internal const val TASK = "task"
        internal const val PARENT = "parent"
        private const val DONE = "com.example.goalpreceptor.FOCUS_DONE"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private fun prefs(context: Context) = context.getSharedPreferences("focus_clocks", Context.MODE_PRIVATE)
        private fun widgetIds(context: Context) = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, FocusClockWidget::class.java))

        internal fun observe(context: Context, engine: CubeEngine) {
            scope.launch { engine.cubes.collect { renderAll(context, it) } }
        }

        private fun current(context: Context, id: Int, tasks: FocusTasks): Cube? {
            val stored = prefs(context).getString("task$id", null)
            return tasks.unfinished(stored) ?: tasks.first
        }

        internal fun choose(context: Context, id: Int, task: Cube?, parent: Boolean = false) {
            prefs(context).edit().putString("task$id", task?.id)
                .putBoolean("parent$id", parent).apply()
        }

        internal suspend fun complete(context: Context, id: Int, expected: String, engine: CubeEngine) {
            val before = FocusTasks(engine.cubes.value)
            val task = current(context, id, before)?.takeIf { it.id == expected } ?: return
            engine.completeCube(task.id)
            val after = FocusTasks(engine.cubes.value)
            val sibling = after.sibling(task)
            val parent = after.parent(task)
            choose(context, id, sibling ?: parent ?: after.otherTree(task) ?: after.first,
                parent = sibling == null && parent != null)
            renderAll(context, engine.cubes.value)
        }

        internal fun renderAll(context: Context, cubes: List<Cube>) {
            val ids = widgetIds(context)
            if (ids.isEmpty()) return
            val tasks = FocusTasks(cubes)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) {
                val task = current(context, id, tasks)
                val saved = prefs(context)
                if (task?.id != saved.getString("task$id", null)) choose(context, id, task)
                val parent = saved.getBoolean("parent$id", false)
                fun action(target: Class<*>, name: String, broadcast: Boolean = false): PendingIntent {
                    val intent = Intent(context, target).setAction(name)
                        .setData(Uri.Builder().scheme("focusclock").authority("widget")
                            .appendPath(id.toString()).appendPath(name).appendPath(task?.id.orEmpty()).build())
                        .putExtra(ID, id).putExtra(TASK, task?.id)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    return if (broadcast) PendingIntent.getBroadcast(context, id, intent, flags)
                    else PendingIntent.getActivity(context, id, intent, flags)
                }
                val views = RemoteViews(context.packageName, R.layout.focus_clock_widget)
                views.setTextViewText(R.id.focus_title, task?.details?.title ?: context.getString(R.string.focus_empty))
                views.setViewVisibility(R.id.focus_choose, if (task == null) View.GONE else View.VISIBLE)
                views.setOnClickPendingIntent(R.id.focus_choose, action(FocusClockPanel::class.java, "search"))
                val (label, click) = when {
                    task == null -> R.string.focus_open to PendingIntent.getActivity(context, id,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), PendingIntent.FLAG_IMMUTABLE)
                    parent -> R.string.focus_parent to action(FocusClockPanel::class.java, PARENT)
                    else -> R.string.focus_done to action(FocusClockWidget::class.java, DONE, true)
                }
                views.setTextViewText(R.id.focus_action, context.getString(label))
                views.setOnClickPendingIntent(R.id.focus_action, click)
                manager.updateAppWidget(id, views)
            }
        }
    }
}
