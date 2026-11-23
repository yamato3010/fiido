package com.yamato3010.fiido

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.util.concurrent.Executors

class FeedWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        queue.execute {
            try {
                if (ids.isNotEmpty()) update(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val queue = Executors.newSingleThreadExecutor()

        internal fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, FeedWidgetProvider::class.java))
            if (ids.isNotEmpty()) queue.execute { update(app, manager, ids) }
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val library = FeedStorage(context).load()
            val sources = library.sources.associateBy { it.url }
            val current = library.stories.filter { it.source in sources }
            val latest = current.maxByOrNull { it.date }
            val unread = current.count { !it.read }
            val openApp = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.feed_widget).apply {
                setTextViewText(R.id.widget_title, latest?.title ?: context.getString(R.string.widget_empty))
                setTextViewText(R.id.widget_unread, context.getString(R.string.widget_unread, unread))
                setTextViewText(R.id.widget_source,
                    latest?.let { sources[it.source]?.title } ?: context.getString(R.string.widget_name))
                setOnClickPendingIntent(R.id.widget_container, openApp)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
