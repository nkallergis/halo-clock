package io.github.nkallergis.haloclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock

/**
 * The time and date tick by themselves in the launcher. Only the battery and the wallpaper colors
 * need refreshing, which happens on an inexact alarm that never wakes a sleeping phone: if one is
 * missed during sleep, Android delivers it when the phone next wakes up. The system also refreshes
 * every 30 minutes (updatePeriodMillis), after a reboot and after an app update. While charging,
 * [ChargingJob] keeps it current.
 */
class HaloWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) refresh(context) else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle,
    ) = refresh(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
        ChargingJob.cancel(context)
    }

    companion object {
        private const val ACTION_REFRESH = "io.github.nkallergis.haloclock.REFRESH"
        private const val INTERVAL = 10 * 60 * 1000L
        private const val FALLBACK_SIZE = 180

        fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, HaloWidget::class.java))

        /** Redraws every widget and (re)starts the periodic refresh. */
        fun refresh(context: Context) {
            val ids = ids(context)
            if (ids.isEmpty()) return
            val manager = AppWidgetManager.getInstance(context)
            val style = Style.load(context)
            val palette = Palette.resolve(style, Wallpaper.read(context))
            val battery = Battery.read(context)
            for (id in ids) {
                val diameter = diameter(manager.getAppWidgetOptions(id))
                manager.updateAppWidget(id, WidgetRenderer.build(context, style, palette, battery, diameter))
            }
            context.getSystemService(AlarmManager::class.java).setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + INTERVAL, INTERVAL,
                refreshIntent(context),
            )
            if (battery.charging) ChargingJob.ensureScheduled(context)
        }

        /** The widget's size in portrait is its min width by its max height. */
        private fun diameter(options: Bundle): Float {
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            return listOf(width, height).filter { it > 0 }.minOrNull()?.toFloat() ?: FALLBACK_SIZE.toFloat()
        }

        private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(
            context, 0, Intent(context, HaloWidget::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
