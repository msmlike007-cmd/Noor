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
 * নূরনামা হোম-স্ক্রিন উইজেট (ছোট, ট্রান্সপারেন্ট)।
 * - ঘড়ি ও সেকেন্ড: TextClock নিজে থেকে চলে, রিফ্রেশ লাগে না
 * - ওয়াক্ত, বাকি সময়, দিন/রাত: উইজেট নিজেই হিসাব করে
 * - আবহাওয়া: প্রতি ১০ মিনিটে নিজে থেকে নতুন করে আনা হয় (ইন্টারনেট থাকলে), ↻ চাপলে তৎক্ষণাৎ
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

        // তারিখ: "Wed, 2 Dec" (বছর বাদ), বাংলা ও হিজরি/আরবি একই
        views.setTextViewText(R.id.widget_date, "${WEEKDAYS_EN[dow].take(3)}, $d ${MONTHS_EN[m].take(3)}")
        val bnDate = toBangla(y, m + 1, d)
        views.setTextViewText(
            R.id.widget_bn_date,
            "${bn(bnDate.day)} ${MONTHS_BN[bnDate.month]} ${bn(bnDate.year)} বঙ্গাব্দ"
        )
        views.setTextViewText(R.id.widget_hijri, prefs.getString("hijri_date", "") ?: "")
        views.setTextViewText(R.id.widget_hijri_ar, prefs.getString("hijri_ar", "") ?: "")

        // ঘড়ির পাশে দিন/রাত (ঘড়ি নিজে TextClock, সেকেন্ডসহ চলে)
        views.setTextViewText(R.id.widget_period, periodName(cal.get(Calendar.HOUR_OF_DAY)))

        // এখনকার ওয়াক্ত ও বাকি সময় (নিচে, ছোট)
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
                "${bn(left / 60)} ঘণ্টা ${bn(left % 60)} মিনিট"
            } else {
                "${bn(left)} মিনিট"
            }
            views.setTextViewText(R.id.widget_prayer, "এখন ${PRAYERS_BN[s.prayer]} ওয়াক্ত · বাকি $remain")
            // স্কেল দাগ: ওয়াক্ত শুরু থেকে এখন পর্যন্ত কতটুকু গেছে (০–১০০০)
            val total = (next.ms - s.ms).coerceAtLeast(1L)
            val done = ((now - s.ms) * 1000L / total).coerceIn(0L, 1000L).toInt()
            views.setProgressBar(R.id.widget_progress, 1000, done, false)
        } else {
            views.setTextViewText(R.id.widget_prayer, "অ্যাপ একবার খুলুন")
            views.setProgressBar(R.id.widget_progress, 1000, 0, false)
        }

        // আবহাওয়া: তাপমাত্রা, আজকের সর্বনিম্ন-সর্বোচ্চ, বৃষ্টি ও আর্দ্রতা
        val tNow = prefs.getString("temp_now", null)?.toDoubleOrNull()
        views.setTextViewText(R.id.widget_temp, if (tNow != null) "${bn(Math.round(tNow))}°C" else "— °C")
        val mn = prefs.getString("tmin_today", null)?.toDoubleOrNull()
        val mx = prefs.getString("tmax_today", null)?.toDoubleOrNull()
        views.setTextViewText(
            R.id.widget_minmax,
            if (mn != null && mx != null) "${bn(Math.round(mn))}–${bn(Math.round(mx))}°" else ""
        )
        val rain = prefs.getString("rain_today", null)?.toDoubleOrNull()
        val hum = prefs.getString("humid_now", null)?.toDoubleOrNull()
        val rainLine = listOfNotNull(
            rain?.let { "বৃষ্টি ${bn(Math.round(it))}%" },
            hum?.let { "আর্দ্রতা ${bn(Math.round(it))}%" }
        ).joinToString("  ·  ")
        views.setTextViewText(R.id.widget_rain_humid, rainLine)

        // আজকের হাদিস: প্রতিদিন বদলায় (এক লাইন)
        val h = HADITHS[cal.get(Calendar.DAY_OF_YEAR) % HADITHS.size]
        views.setTextViewText(R.id.widget_hadith_text, h.first)

        // ক্লিক: ↻ = আবহাওয়া রিফ্রেশ; বাকি জায়গায় ট্যাপ = অ্যাপ খোলে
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

    // ───────── Tick: প্রতি মিনিটে ওয়াক্ত/দিন-রাত হালনাগাদ, প্রতি ১০ মিনিটে আবহাওয়া ─────────

    private fun scheduleTick(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextMinute = (System.currentTimeMillis() / 60_000L + 1) * 60_000L
        am.set(AlarmManager.RTC, nextMinute, broadcast(context, ACTION_TICK, TICK_REQUEST))
    }

    // ───────── Weather (ইন্টারনেট থেকে সরাসরি) ─────────

    private fun weatherIsOld(context: Context): Boolean {
        val last = prefs(context).getString("weather_try", null)?.toLongOrNull() ?: 0L
        return System.currentTimeMillis() - last > WEATHER_MAX_AGE_MS
    }

    private fun fetchWeather(context: Context) {
        val prefs = prefs(context)
        val lat = prefs.getString("lat", null) ?: return
        val lon = prefs.getString("lon", null) ?: return
        // চেষ্টার সময় সেভ হয়, যাতে ইন্টারনেট না থাকলে প্রতি মিনিটে বারবার চেষ্টা না হয়
        prefs.edit().putString("weather_try", System.currentTimeMillis().toString()).apply()
        try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                    "&timezone=auto&forecast_days=1"
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            try {
                if (conn.responseCode != 200) return
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val j = JSONObject(body)
                val cur = j.getJSONObject("current")
                val daily = j.getJSONObject("daily")
                prefs.edit()
                    .putString("temp_now", cur.getDouble("temperature_2m").toString())
                    .putString("humid_now", cur.getDouble("relative_humidity_2m").toString())
                    .putString("tmin_today", daily.getJSONArray("temperature_2m_min").getDouble(0).toString())
                    .putString("tmax_today", daily.getJSONArray("temperature_2m_max").getDouble(0).toString())
                    .putString("rain_today", daily.getJSONArray("precipitation_probability_max").optDouble(0, 0.0).toString())
                    .putString("weather_at", System.currentTimeMillis().toString())
                    .apply()
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            // নেটওয়ার্ক না থাকলে আগের তথ্যই দেখাবে
        }
    }

    // ───────── Helpers ─────────

    companion object {
        private const val ACTION_REFRESH = "com.masum.nurnama.ACTION_REFRESH"
        private const val ACTION_TICK = "com.masum.nurnama.ACTION_TICK"
        private const val REFRESH_REQUEST = 1002
        private const val TICK_REQUEST = 1001
        private const val WEATHER_MAX_AGE_MS = 10L * 60L * 1000L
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

    /**
     * Flutter থেকে পাঠানো ৭ দিনের ওয়াক্ত (d1..d7)।
     * প্রতিদিন: yyyymmdd, ফজর, যোহর, আসর, মাগরিব, এশা, সূর্যোদয়
     * সূর্যোদয় = ইশরাকের শুরু ও ফজরের শেষ (prayer index 5)।
     */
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
