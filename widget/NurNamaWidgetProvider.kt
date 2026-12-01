package com.masum.nurnama

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import es.antonboring.android.home_widget.HomeWidgetPlugin

class NurNamaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray
    ) {
        val prefs = HomeWidgetPlugin.getData(context)

        for (id in ids) {
            val views = RemoteViews(
                context.packageName,
                R.layout.nurnama_widget
            )

            views.setTextViewText(
                R.id.widget_date,
                prefs.getString("date", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_hijri,
                prefs.getString("hijri_date", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_hijri_ar,
                prefs.getString("hijri_ar", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_weather_now,
                prefs.getString("weather_now", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_weather_tomorrow,
                prefs.getString("weather_tomorrow", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_prayer,
                prefs.getString("prayer", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_window,
                prefs.getString("window", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_remain,
                prefs.getString("remain", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_iftar,
                prefs.getString("iftar", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_hadith_text,
                prefs.getString("hadith_text", "") ?: ""
            )

            views.setTextViewText(
                R.id.widget_hadith_ref,
                prefs.getString("hadith_ref", "") ?: ""
            )

            // রিফ্রেশ বাটন অ্যাপ খুলবে
            val launchIntent = Intent(
                context,
                MainActivity::class.java
            )

            launchIntent.flags =
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP

            val pendingIntent = PendingIntent.getActivity(
                context,
                id,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(
                R.id.widget_refresh,
                pendingIntent
            )

            manager.updateAppWidget(id, views)
        }
    }
}
