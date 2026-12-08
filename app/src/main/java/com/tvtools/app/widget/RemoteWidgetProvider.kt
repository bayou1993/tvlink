package com.tvtools.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tvtools.app.AppServices
import com.tvtools.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Home-screen remote widget (D-pad + back/home/power). */
open class RemoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = buildViews(context)
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_KEY) {
            val code = intent.getIntExtra(EXTRA_KEY, -1)
            val token = intent.getStringExtra(EXTRA_TOKEN)
            if (code < 0 || token != WidgetToken.get(context)) return
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val adb = AppServices.adb
                    if (!adb.isConnected) {
                        val last = AppServices.prefs.loadLastDevice() ?: return@launch
                        adb.connect(last.host, last.port)
                    }
                    if (adb.isConnected) adb.keyEvent(code)
                } catch (_: Exception) {
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun buildViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_remote)
        views.setTextViewText(R.id.w_open, context.getString(R.string.remote_widget_title))
        views.setContentDescription(R.id.w_up, context.getString(R.string.up))
        views.setContentDescription(R.id.w_down, context.getString(R.string.down))
        views.setContentDescription(R.id.w_left, context.getString(R.string.left))
        views.setContentDescription(R.id.w_right, context.getString(R.string.right))
        views.setContentDescription(R.id.w_ok, context.getString(R.string.ok))
        views.setContentDescription(R.id.w_back, context.getString(R.string.back))
        views.setContentDescription(R.id.w_home, context.getString(R.string.home))
        views.setContentDescription(R.id.w_power, context.getString(R.string.power))
        views.setOnClickPendingIntent(R.id.w_up, keyPending(context, 19))
        views.setOnClickPendingIntent(R.id.w_down, keyPending(context, 20))
        views.setOnClickPendingIntent(R.id.w_left, keyPending(context, 21))
        views.setOnClickPendingIntent(R.id.w_right, keyPending(context, 22))
        views.setOnClickPendingIntent(R.id.w_ok, keyPending(context, 23))
        views.setOnClickPendingIntent(R.id.w_back, keyPending(context, 4))
        views.setOnClickPendingIntent(R.id.w_home, keyPending(context, 3))
        views.setOnClickPendingIntent(R.id.w_power, keyPending(context, 26))
        views.setOnClickPendingIntent(R.id.w_open, openAppPending(context))
        return views
    }

    protected fun keyPending(context: Context, code: Int): PendingIntent {
        val intent = Intent(context, RemoteWidgetProvider::class.java).apply {
            action = ACTION_KEY
            putExtra(EXTRA_KEY, code)
            putExtra(EXTRA_TOKEN, WidgetToken.get(context))
        }
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    protected fun openAppPending(context: Context): PendingIntent {
        val intent = Intent(context, com.tvtools.app.MainActivity::class.java)
        return PendingIntent.getActivity(
            context, 999, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val ACTION_KEY = "com.tvtools.app.widget.KEY"
        const val EXTRA_KEY = "keycode"
        const val EXTRA_TOKEN = "token"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val providers = listOf(RemoteWidgetProvider::class.java, CompactRemoteWidgetProvider::class.java)
            providers.forEach { provider ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                if (ids.isNotEmpty()) {
                    context.sendBroadcast(Intent(context, provider).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    })
                }
            }
        }
    }
}

/** Compact 2×1 widget: back / home / OK / power. */
class CompactRemoteWidgetProvider : RemoteWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val localized = context
        val views = RemoteViews(context.packageName, R.layout.widget_compact)
        views.setContentDescription(R.id.wc_back, localized.getString(R.string.back))
        views.setContentDescription(R.id.wc_home, localized.getString(R.string.home))
        views.setContentDescription(R.id.wc_ok, localized.getString(R.string.ok))
        views.setContentDescription(R.id.wc_power, localized.getString(R.string.power))
        views.setOnClickPendingIntent(R.id.wc_back, keyPending(context, 4))
        views.setOnClickPendingIntent(R.id.wc_home, keyPending(context, 3))
        views.setOnClickPendingIntent(R.id.wc_ok, keyPending(context, 23))
        views.setOnClickPendingIntent(R.id.wc_power, keyPending(context, 26))
        views.setOnClickPendingIntent(R.id.wc_open, openAppPending(context))
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, views)
        }
    }
}
