part of 'main.dart';

/// হোম-স্ক্রিন উইজেটে তথ্য পাঠায়।
/// ওয়াক্ত, বাকি সময় ও ঘড়ি উইজেট নিজেই হিসাব করে, তাই এখানে শুধু সময়গুলো পাঠানো হয়।
Future<void> syncWidget(AppState s) async {
  try {
    final now = DateTime.now();
    final today = dOnly(now);

    // আগের দিন থেকে পরের ৫ দিনের ওয়াক্তের সময় (মিলিসেকেন্ড)।
    // প্রতিটি দিন: "yyyymmdd,ফজর,যোহর,আসর,মাগরিব,এশা,সূর্যোদয়"
    for (var i = -1; i <= 5; i++) {
      final d = today.add(Duration(days: i));
      final tt = timesFor(d, s);
      final ms = [...tt.five, tt.sunrise].map((t) => t.millisecondsSinceEpoch).join(',');
      await HomeWidget.saveWidgetData<String>('d${i + 2}', '${dateKey(d)},$ms');
    }

    await HomeWidget.saveWidgetData<String>('lat', '${s.lat}');
    await HomeWidget.saveWidgetData<String>('lon', '${s.lon}');
    await HomeWidget.saveWidgetData<String>('hijri_date', hiBn(now, s.adj));
    await HomeWidget.saveWidgetData<String>('hijri_ar', hiAr(now, s.adj));

    final w = await fetchWeather(s.lat, s.lon);
    if (w != null) {
      await HomeWidget.saveWidgetData<String>('temp_now', '${w.temp}');
      if (w.daily.length > 1) {
        await HomeWidget.saveWidgetData<String>('tmin_tom', '${w.daily[1].minTemp}');
        await HomeWidget.saveWidgetData<String>('tmax_tom', '${w.daily[1].maxTemp}');
      }
      await HomeWidget.saveWidgetData<String>('weather_at', '${now.millisecondsSinceEpoch}');
    }

    await HomeWidget.updateWidget(
      androidName: 'NurNamaWidgetProvider',
      qualifiedAndroidName: 'com.masum.nurnama.NurNamaWidgetProvider',
    );
  } catch (_) {}
}
