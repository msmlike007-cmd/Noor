package com.masum.nurnama

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.view.View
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
 * - বাকি সময়: Chronometer প্রতি সেকেন্ডে চলে
 * - আবহাওয়া: প্রতি ১০ মিনিটে নিজে থেকে নতুন করে আনা হয় (ইন্টারনেট থাকলে), ↻ চাপলে তৎক্ষণাৎ
 */
open class NurNamaWidgetProvider : AppWidgetProvider() {

    protected open val showHadith: Boolean = true

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context, showHadith))
        }
        scheduleTick(context)
    }

    override fun onEnabled(context: Context) {
        scheduleTick(context)
    }

    override fun onDisabled(context: Context) {
        if (hasWidgets(context)) return // অন্য ধরনের উইজেটটি এখনো আছে
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(broadcast(context, ACTION_TICK, TICK_REQUEST))
        am.cancel(broadcast(context, ACTION_TICK, PRAYER_REQUEST))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val force = intent.action == ACTION_REFRESH
        when (intent.action) {
            ACTION_REFRESH, ACTION_TICK, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                if (!hasWidgets(context)) return
                val pending = goAsync()
                Thread {
                    try {
                        // আগে সময়সূচি দেখানো হয়, তারপর ইন্টারনেট থেকে আবহাওয়া
                        pushAll(context)
                        scheduleTick(context)
                        if (force || weatherIsOld(context)) {
                            fetchWeather(context)
                            pushAll(context)
                        }
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
        }
    }

    // ───────── Rendering ─────────

    private fun buildViews(context: Context, withHadith: Boolean): RemoteViews {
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
        val todayKey = String.format(java.util.Locale.US, "%04d%02d%02d", y, m + 1, d)
        var hijri: List<String>? = null
        for (k in 1..DAYS) {
            val parts = prefs.getString("h$k", null)?.split("|") ?: continue
            if (parts.size == 3 && parts[0] == todayKey) {
                hijri = parts
                break
            }
        }
        views.setTextViewText(R.id.widget_hijri, hijri?.get(1) ?: "")
        views.setTextViewText(R.id.widget_hijri_ar, hijri?.get(2) ?: "")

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
            views.setTextViewText(R.id.widget_prayer, "এখন ${PRAYERS_BN[s.prayer]} ওয়াক্ত")
            if (Build.VERSION.SDK_INT >= 24) {
                views.setChronometerCountDown(R.id.widget_countdown, true)
                views.setChronometer(
                    R.id.widget_countdown, SystemClock.elapsedRealtime() + (next.ms - now), "বাকি %s", true
                )
                views.setViewVisibility(R.id.widget_countdown, View.VISIBLE)
            } else {
                val left = (next.ms - now) / 60_000L
                views.setTextViewText(
                    R.id.widget_prayer,
                    "এখন ${PRAYERS_BN[s.prayer]} ওয়াক্ত · বাকি ${bn(left / 60)} ঘণ্টা ${bn(left % 60)} মিনিট"
                )
                views.setViewVisibility(R.id.widget_countdown, View.GONE)
            }
            // স্কেল দাগ: ওয়াক্ত শুরু থেকে এখন পর্যন্ত কতটুকু গেছে (০–১০০০)
            val total = (next.ms - s.ms).coerceAtLeast(1L)
            val done = ((now - s.ms) * 1000L / total).coerceIn(0L, 1000L).toInt()
            views.setProgressBar(R.id.widget_progress, 1000, done, false)
        } else {
            views.setTextViewText(R.id.widget_prayer, "অ্যাপ একবার খুলুন")
            views.setViewVisibility(R.id.widget_countdown, View.GONE)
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

        // হাদিস: প্রতি ৫ মিনিটে পরেরটি আসে
        if (withHadith) {
            val h = HADITHS[((now / HADITH_EVERY_MS) % HADITHS.size).toInt()]
            views.setTextViewText(R.id.widget_hadith_text, "${h.first} (${h.second})")
            views.setViewVisibility(R.id.widget_hadith_text, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_hadith_text, View.GONE)
        }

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

    private fun widgetIds(context: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, cls))

    private fun hasWidgets(context: Context): Boolean =
        widgetIds(context, NurNamaWidgetProvider::class.java).isNotEmpty() ||
            widgetIds(context, NurNamaPlainWidgetProvider::class.java).isNotEmpty()

    private fun pushAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        for (id in widgetIds(context, NurNamaWidgetProvider::class.java)) {
            mgr.updateAppWidget(id, buildViews(context, true))
        }
        for (id in widgetIds(context, NurNamaPlainWidgetProvider::class.java)) {
            mgr.updateAppWidget(id, buildViews(context, false))
        }
    }

    // ───────── Tick: প্রতি মিনিটে হালনাগাদ, আর প্রতিটি ওয়াক্ত শুরুর মুহূর্তে ─────────

    private fun scheduleTick(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

        // ফোন ঘুমিয়ে থাকলে এটি ফোনকে জাগায় না (ব্যাটারি বাঁচে), জাগলেই চলে
        val nextMinute = (now / 60_000L + 1) * 60_000L
        val tick = broadcast(context, ACTION_TICK, TICK_REQUEST)
        if (exact) am.setExact(AlarmManager.RTC, nextMinute, tick) else am.set(AlarmManager.RTC, nextMinute, tick)

        // নতুন ওয়াক্ত শুরু হলে ঠিক সেই সময়ে
        val next = loadSlots(prefs(context)).firstOrNull { it.ms > now } ?: return
        val pi = broadcast(context, ACTION_TICK, PRAYER_REQUEST)
        if (exact && Build.VERSION.SDK_INT >= 23) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.ms + 500L, pi)
        } else {
            am.set(AlarmManager.RTC_WAKEUP, next.ms + 500L, pi)
        }
    }

    // ───────── Weather (ইন্টারনেট থেকে সরাসরি) ─────────

    private fun weatherIsOld(context: Context): Boolean {
        val now = System.currentTimeMillis()
        val ok = prefs(context).getString("weather_at", null)?.toLongOrNull() ?: 0L
        val tried = prefs(context).getString("weather_try", null)?.toLongOrNull() ?: 0L
        // ১০ মিনিট পুরোনো হলে আনা হয়; ব্যর্থ হলে ২ মিনিট পর আবার চেষ্টা
        return now - ok > WEATHER_MAX_AGE_MS && now - tried > WEATHER_RETRY_MS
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
        private const val PRAYER_REQUEST = 1003
        private const val DAYS = 45
        private const val HADITH_EVERY_MS = 5L * 60L * 1000L
        private const val WEATHER_RETRY_MS = 2L * 60L * 1000L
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
     * Flutter থেকে পাঠানো ৪৫ দিনের ওয়াক্ত (d1..d45)।
     * প্রতিদিন: yyyymmdd, ফজর, যোহর, আসর, মাগরিব, এশা, সূর্যোদয়
     * সূর্যোদয় = ইশরাকের শুরু ও ফজরের শেষ (prayer index 5)।
     */
    private fun loadSlots(prefs: SharedPreferences): List<Slot> {
        val out = ArrayList<Slot>()
        for (k in 1..DAYS) {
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
// ছোট ছোট সহীহ হাদিস (ভাবানুবাদ)
private val HADITHS = arrayOf(
    Pair("সব কাজ নিয়তের ওপর নির্ভরশীল।", "বুখারি ১"),
    Pair("পবিত্রতা ঈমানের অর্ধেক।", "মুসলিম ২২৩"),
    Pair("ধৈর্য হলো আলো।", "মুসলিম ২২৩"),
    Pair("রাগ করো না।", "বুখারি ৬১১৬"),
    Pair("দ্বীন হলো কল্যাণ কামনা।", "মুসলিম ৫৫"),
    Pair("লজ্জা ঈমানের অংশ।", "বুখারি ২৪"),
    Pair("ভালো কথাও সদকা।", "বুখারি ২৯৮৯"),
    Pair("প্রতিটি ভালো কাজ সদকা।", "বুখারি ৬০২১"),
    Pair("সহজ করো, কঠিন করো না।", "বুখারি ৬৯"),
    Pair("ভালো কথা বলো, নয়তো চুপ থাকো।", "বুখারি ৬০১৮"),
    Pair("যে কুরআন শেখে ও শেখায়, সে-ই উত্তম।", "বুখারি ৫০২৭"),
    Pair("যার হাত ও জিহ্বা থেকে অন্যরা নিরাপদ, সে-ই মুসলিম।", "বুখারি ১০"),
    Pair("যে দয়া করে না, সে দয়া পায় না।", "বুখারি ৫৯৯৭"),
    Pair("আত্মীয়তা ছিন্নকারী জান্নাতে যাবে না।", "বুখারি ৫৯৮৪"),
    Pair("চোগলখোর জান্নাতে যাবে না।", "মুসলিম ১০৫"),
    Pair("রাগের সময় নিজেকে সামলায় যে, সে-ই বীর।", "বুখারি ৬১১৪"),
    Pair("নিয়মিত আমল আল্লাহর প্রিয়, অল্প হলেও।", "বুখারি ৬৪৬৪"),
    Pair("আল্লাহ সুন্দর, তিনি সৌন্দর্য ভালোবাসেন।", "মুসলিম ৯১"),
    Pair("যে ধোঁকা দেয়, সে আমাদের দলভুক্ত নয়।", "মুসলিম ১০১"),
    Pair("দুনিয়ায় থাকো মুসাফিরের মতো।", "বুখারি ৬৪১৬"),
    Pair("সুস্থতা ও অবসরকে অনেকে কাজে লাগায় না।", "বুখারি ৬৪১২"),
    Pair("সদকায় সম্পদ কমে না।", "মুসলিম ২৫৮৮"),
    Pair("দানের হাত গ্রহণের হাতের চেয়ে উত্তম।", "বুখারি ১৪২৯"),
    Pair("মনের ধনই আসল ধন।", "বুখারি ৬৪৪৬"),
    Pair("সত্য নেকির পথ দেখায়।", "বুখারি ৬০৯৪"),
    Pair("খেজুরের টুকরা দিয়ে হলেও আগুন থেকে বাঁচো।", "বুখারি ১৪১৭"),
    Pair("ইলমের পথ জান্নাতের পথ সহজ করে।", "মুসলিম ২৬৯৯"),
    Pair("নিজেদের মধ্যে সালাম ছড়িয়ে দাও।", "মুসলিম ৫৪"),
    Pair("সাহরি খাও, সাহরিতে বরকত আছে।", "বুখারি ১৯২৩"),
    Pair("সময়মতো নামাজ আল্লাহর প্রিয় আমল।", "বুখারি ৫২৭"),
    Pair("মুমিনরা একে অপরের জন্য ইমারতের মতো।", "বুখারি ৪৮১"),
    Pair("কোনো ভালো কাজকে তুচ্ছ ভেবো না।", "মুসলিম ২৬২৬"),
    Pair("আল্লাহ দেখেন তোমাদের অন্তর ও আমল।", "মুসলিম ২৫৬৪"),
    Pair("নিজের যা পছন্দ, ভাইয়ের জন্যও তা পছন্দ করো।", "বুখারি ১৩"),
    Pair("যে মানুষকে দয়া করে না, আল্লাহ তাকে দয়া করেন না।", "বুখারি ৭৩৭৬"),
    Pair("দুনিয়া মুমিনের কারাগার, কাফিরের জান্নাত।", "মুসলিম ২৯৫৬")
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

/** হাদিস ছাড়া উইজেট: বাকি সব একই */
class NurNamaPlainWidgetProvider : NurNamaWidgetProvider() {
    override val showHadith: Boolean = false
}
