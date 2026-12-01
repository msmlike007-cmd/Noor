package com.masum.nurnama

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.SharedPreferences
import android.view.View
import android.widget.RemoteViews
import es.antonborri.home_widget.HomeWidgetPlugin

class NurNamaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs: SharedPreferences = HomeWidgetPlugin.getData(context)
        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.nurnama_widget)
            views.setTextViewText(R.id.widget_time, prefs.getString("time", "--:--") ?: "--:--")
            views.setTextViewText(R.id.widget_date, prefs.getString("date", "") ?: "")
            val next = prefs.getString("next", "") ?: ""
            views.setTextViewText(R.id.widget_next, next)
            views.setViewVisibility(R.id.widget_next, if (next.isEmpty()) View.GONE else View.VISIBLE)
            manager.updateAppWidget(id, views)
        }
    }
}
