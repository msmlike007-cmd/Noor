package com.masum.nurnama

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.TimeZone

/**
 * নূরনামা হোম-স্ক্রিন উইজেট।
 * - ওয়াক্ত ও বাকি সময় উইজেট নিজেই হিসাব করে (অ্যাপ খোলা না থাকলেও)
 * - প্রতি মিনিটে ঘড়ি হালনাগাদ হয়
 * - ↻ বাটনে চাপলে আবহাওয়া তৎক্ষণাৎ নতুন করে আনা হয়
 */
class NurNamaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context))
        }
        scheduleTick(context)
    }

    override fun onEnabled(context: Context) {
        scheduleTick(context)
    }

    override fun onDisabled(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(broadcast(context, ACTION_TICK, TICK_REQUEST))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                val pending = goAsync()
                Thread {
                    try {
                        fetchWeather(context)
                        pushAll(context)
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
            ACTION_TICK -> {
                val pending = goAsync()
                Thread {
                    try {
                        if (weatherIsOld(context)) fetchWeather(context)
                        pushAll(context)
                        scheduleTick(context)
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
        }
    }

    // ───────── Rendering ─────────

    private fun buildViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.nurnama_widget)
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH)
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0 = রবিবার

        // তারিখ: ইংরেজি, বাংলা (বঙ্গাব্দ) ও হিজরি/আরবি
        views.setTextViewText(R.id.widget_date, "${WEEKDAYS_EN[dow]}, $d ${MONTHS_EN[m]} $y")
        val bnDate = toBangla(y, m + 1, d)
        views.setTextViewText(
            R.id.widget_bn_date,
            "${bn(bnDate.day)} ${MONTHS_BN[bnDate.month]} ${bn(bnDate.year)} বঙ্গাব্দ"
        )
        views.setTextViewText(R.id.widget_hijri, prefs.getString("hijri_date", "") ?: "")
        views.setTextViewText(R.id.widget_hijri_ar, prefs.getString("hijri_ar", "") ?: "")

        // ঘড়ি
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        views.setTextViewText(R.id.widget_clock, "${bn(h12(hour))}:${bn2(minute)}")
        views.setTextViewText(R.id.widget_period, periodName(hour))

        // এখনকার ওয়াক্ত ও বাকি সময়
        val slots = loadSlots(prefs)
        var cur = -1
        for (i in slots.indices) {
            if (slots[i].ms <= now) cur = i
        }
        if (cur >= 0 && cur + 1 < slots.size) {
            val s = slots[cur]
            val next = slots[cur + 1]
            val left = (next.ms - now) / 60_000L
            val remain = if (left >= 60) {
                "বাকি ${bn(left / 60)} ঘণ্টা ${bn(left % 60)} মিনিট"
            } else {
                "বাকি ${bn(left)} মিনিট"
            }
            views.setTextViewText(R.id.widget_prayer, "এখন ${PRAYERS_BN[s.prayer]} ওয়াক্ত")
            views.setTextViewText(R.id.widget_window, "${fmt(s.ms)} – ${fmt(next.ms)}")
            views.setTextViewText(R.id.widget_remain, remain)
        } else {
            views.setTextViewText(R.id.widget_prayer, "সময় হালনাগাদ হয়নি")
            views.setTextViewText(R.id.widget_window, "অ্যাপ একবার খুলুন")
            views.setTextViewText(R.id.widget_remain, "")
        }

        // আজকের ইফতার ও সাহরি শেষ
        val todayKey = String.format("%04d%02d%02d", y, m + 1, d)
        val iftar = slots.firstOrNull { it.dayKey == todayKey && it.prayer == 3 }
        val sahri = slots.firstOrNull { it.dayKey == todayKey && it.prayer == 0 }
        views.setTextViewText(R.id.widget_iftar, if (iftar != null) "ইফতার ${fmt(iftar.ms)}" else "")
        views.setTextViewText(R.id.widget_sahri, if (sahri != null) "সাহরি শেষ ${fmt(sahri.ms)}" else "")

        // আবহাওয়া
        views.setTextViewText(R.id.widget_weather, weatherLine(prefs))

        // আজকের হাদিস: প্রতিদিন বদলায়
        val h = HADITHS[cal.get(Calendar.DAY_OF_YEAR) % HADITHS.size]
        views.setTextViewText(R.id.widget_hadith_text, h.first)
        views.setTextViewText(R.id.widget_hadith_ref, h.second)

        // ক্লিক: ↻ বাটন = আবহাওয়া রিফ্রেশ; বাকি জায়গায় ট্যাপ = অ্যাপ খোলে
        views.setOnClickPendingIntent(R.id.widget_refresh, broadcast(context, ACTION_REFRESH, REFRESH_REQUEST))
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            val pi = PendingIntent.getActivity(
                context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
        }
        return views
    }

    private fun pushAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, NurNamaWidgetProvider::class.java))
        for (id in ids) {
            mgr.updateAppWidget(id, buildViews(context))
        }
    }

    // ───────── Live tick (প্রতি মিনিটে ঘড়ি ও বাকি সময় হালনাগাদ) ─────────

    private fun scheduleTick(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextMinute = (System.currentTimeMillis() / 60_000L + 1) * 60_000L
        am.set(AlarmManager.RTC, nextMinute, broadcast(context, ACTION_TICK, TICK_REQUEST))
    }

    // ───────── Weather (ইন্টারনেট থেকে সরাসরি) ─────────

    private fun weatherIsOld(context: Context): Boolean {
        val at = prefs(context).getString("weather_at", null)?.toLongOrNull() ?: 0L
        return System.currentTimeMillis() - at > WEATHER_MAX_AGE_MS
    }

    private fun fetchWeather(context: Context) {
        val prefs = prefs(context)
        val lat = prefs.getString("lat", null) ?: return
        val lon = prefs.getString("lon", null) ?: return
        try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m&daily=temperature_2m_max,temperature_2m_min" +
                    "&timezone=auto&forecast_days=2"
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            try {
                if (conn.responseCode != 200) return
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val j = JSONObject(body)
                val temp = j.getJSONObject("current").getDouble("temperature_2m")
                val daily = j.getJSONObject("daily")
                val mins = daily.getJSONArray("temperature_2m_min")
                val maxs = daily.getJSONArray("temperature_2m_max")
                prefs.edit()
                    .putString("temp_now", temp.toString())
                    .putString("tmin_tom", mins.getDouble(1).toString())
                    .putString("tmax_tom", maxs.getDouble(1).toString())
                    .putString("weather_at", System.currentTimeMillis().toString())
                    .apply()
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            // নেটওয়ার্ক না থাকলে আগের তথ্যই দেখাবে
        }
    }

    private fun weatherLine(prefs: SharedPreferences): String {
        val t = prefs.getString("temp_now", null)?.toDoubleOrNull()
        val mn = prefs.getString("tmin_tom", null)?.toDoubleOrNull()
        val mx = prefs.getString("tmax_tom", null)?.toDoubleOrNull()
        val a = if (t != null) "এখন ${bn(Math.round(t))}°C" else ""
        val b = if (mn != null && mx != null) {
            "আগামীকাল ${bn(Math.round(mn))}–${bn(Math.round(mx))}°C"
        } else {
            ""
        }
        return listOf(a, b).filter { it.isNotEmpty() }.joinToString("  •  ")
    }

    // ───────── Helpers ─────────

    companion object {
        private const val ACTION_REFRESH = "com.masum.nurnama.ACTION_REFRESH"
        private const val ACTION_TICK = "com.masum.nurnama.ACTION_TICK"
        private const val REFRESH_REQUEST = 1002
        private const val TICK_REQUEST = 1001
        private const val WEATHER_MAX_AGE_MS = 60L * 60L * 1000L
        private const val PREFS = "HomeWidgetPreferences"
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun broadcast(context: Context, action: String, requestCode: Int): PendingIntent {
        val i = Intent(context, NurNamaWidgetProvider::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private data class Slot(val dayKey: String, val prayer: Int, val ms: Long)

    /** Flutter থেকে পাঠানো ৭ দিনের ওয়াক্ত (d1..d7), সময়ানুযায়ী সাজানো। */
    private fun loadSlots(prefs: SharedPreferences): List<Slot> {
        val out = ArrayList<Slot>()
        for (k in 1..7) {
            val raw = prefs.getString("d$k", null) ?: continue
            val parts = raw.split(",")
            if (parts.size < 6) continue
            for (p in 0..4) {
                val ms = parts[p + 1].toLongOrNull() ?: continue
                out.add(Slot(parts[0], p, ms))
            }
            // সূর্যোদয় = ফজরের শেষ ও ইশরাকের শুরু (ফজর কখনো যোহর পর্যন্ত চলে না)
            parts.getOrNull(6)?.toLongOrNull()?.let { out.add(Slot(parts[0], 5, it)) }
        }
        out.sortBy { it.ms }
        return out
    }
}

// ───────── Shared text/date helpers ─────────

private val PRAYERS_BN = arrayOf("ফজর", "যোহর", "আসর", "মাগরিব", "এশা", "ইশরাক")
private const val BN_DIGITS = "০১২৩৪৫৬৭৮৯"
private val WEEKDAYS_EN = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
private val MONTHS_EN = arrayOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)
private val MONTHS_BN = arrayOf(
    "বৈশাখ", "জ্যৈষ্ঠ", "আষাঢ়", "শ্রাবণ", "ভাদ্র", "আশ্বিন",
    "কার্তিক", "অগ্রহায়ণ", "পৌষ", "মাঘ", "ফাল্গুন", "চৈত্র"
)
private val HADITHS = arrayOf(
    Pair("পরিচ্ছন্নতা ঈমানের অর্ধেক।", "সহীহ মুসলিম • ২২৩"),
    Pair(
        "যে ব্যক্তি আল্লাহ ও শেষ দিবসে বিশ্বাস করে, সে ভালো কথা বলুক অথবা চুপ থাকুক।",
        "সহীহ বুখারি • ৬০১৮; সহীহ মুসলিম • ৪৭"
    ),
    Pair("কাজের ফলাফল নিয়তের ওপর নির্ভরশীল।", "সহীহ বুখারি • ১"),
    Pair("সহজ করো, কঠিন করো না; সুসংবাদ দাও, বিরক্ত করো না।", "সহীহ বুখারি • ৬৯")
)

private fun bn(n: Any): String =
    n.toString().map { c -> if (c in '0'..'9') BN_DIGITS[c - '0'] else c }.joinToString("")

private fun bn2(n: Int): String = bn(String.format("%02d", n))

private fun h12(h: Int): Int = if (h % 12 == 0) 12 else h % 12

private fun periodName(h: Int): String = when {
    h < 4 -> "রাত"
    h < 6 -> "ভোর"
    h < 12 -> "সকাল"
    h < 15 -> "দুপুর"
    h < 17 -> "বিকাল"
    h < 19 -> "সন্ধ্যা"
    else -> "রাত"
}

/** অ্যাপের fmt() এর মতোই: "৫:১৫ ভোর" */
private fun fmt(ms: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val h = c.get(Calendar.HOUR_OF_DAY)
    return "${bn(h12(h))}:${bn2(c.get(Calendar.MINUTE))} ${periodName(h)}"
}

private class BnDate(val year: Int, val month: Int, val day: Int)

private fun utcMillis(y: Int, m: Int, d: Int): Long {
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(y, m - 1, d)
    return c.timeInMillis
}

private fun isLeap(y: Int): Boolean = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

/** অ্যাপের toBangla() এর মতোই: বাংলাদেশের সংশোধিত বঙ্গাব্দ (১৪ এপ্রিল = ১ বৈশাখ)। */
private fun toBangla(y: Int, m: Int, d: Int): BnDate {
    val day = utcMillis(y, m, d)
    var gy = y
    var start = utcMillis(gy, 4, 14)
    if (day < start) {
        gy--
        start = utcMillis(gy, 4, 14)
    }
    var diff = ((day - start) / 86_400_000L).toInt()
    val lens = intArrayOf(31, 31, 31, 31, 31, 31, 30, 30, 30, 30, if (isLeap(gy + 1)) 30 else 29, 30)
    var mo = 0
    while (mo < 11 && diff >= lens[mo]) {
        diff -= lens[mo]
        mo++
    }
    return BnDate(gy - 593, mo, diff + 1)
}
