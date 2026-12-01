part of 'main.dart';

const _bnMonthsGreg = [
  'জানুয়ারি', 'ফেব্রুয়ারি', 'মার্চ', 'এপ্রিল',
  'মে', 'জুন', 'জুলাই', 'আগস্ট',
  'সেপ্টেম্বর', 'অক্টোবর', 'নভেম্বর', 'ডিসেম্বর'
];

Future<void> syncWidget(AppState s) async {
  try {
    final now = DateTime.now();
    final today = dOnly(now);
    final tt = timesFor(today, s);

    var idx = -1;
    for (var i = 0; i < 5; i++) {
      if (!now.isBefore(tt.five[i])) idx = i;
    }

    String cur;
    DateTime start, end;

    if (idx == -1) {
      final y = timesFor(today.subtract(const Duration(days: 1)), s);
      cur = 'এশা';
      start = y.five[4];
      end = tt.five[0];
    } else {
      cur = prayers[idx];
      start = tt.five[idx];
      end = idx < 4 ? tt.five[idx + 1] : tt.nextFajr;
    }

    final left = end.difference(now).inMinutes;
    final lh = left ~/ 60;
    final lm = left % 60;

    final remain = lh > 0
        ? 'বাকি ${bn(lh)} ঘণ্টা ${bn(lm)} মিনিট'
        : 'বাকি ${bn(lm)} মিনিট';

    final w = await fetchWeather(s.lat, s.lon);
    final wNow = w == null ? '' : 'এখন ${bn(w.temp.round())}°C';

    var wTom = '';
    if (w != null && w.daily.length > 1) {
      final d = w.daily[1];
      wTom = 'সামনে ${bn(d.minTemp.round())}–${bn(d.maxTemp.round())}°C';
    }

    final date =
        '${wdBn[now.weekday % 7]}, ${bn(now.day)} ${_bnMonthsGreg[now.month - 1]} ${bn(now.year)}';

    final hijriDate = hiBn(now, s.adj);
    final hijriArabic = hiAr(now, s.adj);

    await HomeWidget.saveWidgetData<String>('date', date);
    await HomeWidget.saveWidgetData<String>('hijri_date', hijriDate);
    await HomeWidget.saveWidgetData<String>('hijri_ar', hijriArabic);
    await HomeWidget.saveWidgetData<String>('weather_now', wNow);
    await HomeWidget.saveWidgetData<String>('weather_tomorrow', wTom);
    await HomeWidget.saveWidgetData<String>('prayer', 'এখন $cur ওয়াক্ত চলছে');
    await HomeWidget.saveWidgetData<String>('window', '${fmt(start)} – ${fmt(end)}');
    await HomeWidget.saveWidgetData<String>('remain', remain);
    await HomeWidget.saveWidgetData<String>('iftar', 'ইফতার: ${fmt(tt.five[3])}');

    const widgetHadith = [
      ['পরিচ্ছন্নতা ঈমানের অর্ধেক।', 'সহীহ মুসলিম • ২২৩'],
      [
        'যে ব্যক্তি আল্লাহ ও শেষ দিবসে বিশ্বাস করে, সে ভালো কথা বলুক অথবা চুপ থাকুক।',
        'সহীহ বুখারি • ৬০১৮; সহীহ মুসলিম • ৪৭'
      ],
      ['কাজের ফলাফল নিয়তের ওপর নির্ভরশীল।', 'সহীহ বুখারি • ১'],
      [
        'সহজ করো, কঠিন করো না; সুসংবাদ দাও, বিরক্ত করো না।',
        'সহীহ বুখারি • ৬৯'
      ],
    ];

    final h = widgetHadith[(now.day + now.month) % widgetHadith.length];

    await HomeWidget.saveWidgetData<String>('hadith_text', h[0]);
    await HomeWidget.saveWidgetData<String>('hadith_ref', h[1]);

    await HomeWidget.updateWidget(
      androidName: 'NurNamaWidgetProvider',
      qualifiedAndroidName: 'com.masum.nurnama.NurNamaWidgetProvider',
    );
  } catch (_) {}
}
