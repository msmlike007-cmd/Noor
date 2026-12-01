package com.masum.nurnama

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews

class NurNamaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Read the values saved by Flutter's home_widget package.
        val prefs = context.getSharedPreferences("HomeWidgetPreferences", Context.MODE_PRIVATE)

        for (id in ids) {
            val views = RemoteViews(context.packageName, R.layout.nurnama_widget)
            views.setTextViewText(R.id.widget_date, prefs.getString("date", "") ?: "")
            views.setTextViewText(R.id.widget_weather_now, prefs.getString("weather_now", "") ?: "")
            views.setTextViewText(R.id.widget_weather_tomorrow, prefs.getString("weather_tomorrow", "") ?: "")
            views.setTextViewText(R.id.widget_prayer, prefs.getString("prayer", "") ?: "")
            views.setTextViewText(R.id.widget_window, prefs.getString("window", "") ?: "")
            views.setTextViewText(R.id.widget_remain, prefs.getString("remain", "") ?: "")
            views.setTextViewText(R.id.widget_iftar, prefs.getString("iftar", "") ?: "")
            views.setTextViewText(R.id.widget_hadith_text, prefs.getString("hadith_text", "") ?: "")
            views.setTextViewText(R.id.widget_hadith_ref, prefs.getString("hadith_ref", "") ?: "")
            manager.updateAppWidget(id, views)
        }
    }
}
