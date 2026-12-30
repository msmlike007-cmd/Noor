part of 'main.dart';

/// উইজেটে কত দিনের সময়সূচি আগে থেকে রাখা হয় (অ্যাপ না খুললেও, ইন্টারনেট ছাড়াও চলবে)
const kWidgetDays = 45;

/// হোম-স্ক্রিন উইজেটে তথ্য পাঠায়।
/// ওয়াক্ত, বাকি সময় ও ঘড়ি উইজেট নিজেই হিসাব করে, তাই এখানে শুধু সময়গুলো পাঠানো হয়।
Future<void> syncWidget(AppState s) async {
  try {
    final now = DateTime.now();

    // গতকাল থেকে শুরু। d = "yyyymmdd,ফজর,যোহর,আসর,মাগরিব,এশা,সূর্যোদয়", h = "yyyymmdd|হিজরি|আরবি"
    for (var i = 0; i < kWidgetDays; i++) {
      final d = DateTime(now.year, now.month, now.day + i - 1);
      final tt = timesFor(d, s);
      final ms = [...tt.five, tt.sunrise].map((t) => t.millisecondsSinceEpoch).join(',');
      await HomeWidget.saveWidgetData<String>('d${i + 1}', '${dateKey(d)},$ms');
      await HomeWidget.saveWidgetData<String>('h${i + 1}', '${dateKey(d)}|${hiBn(d, s.adj)}|${hiAr(d, s.adj)}');
    }

    await HomeWidget.saveWidgetData<String>('lat', '${s.lat}');
    await HomeWidget.saveWidgetData<String>('lon', '${s.lon}');
    await _redrawWidgets(); // ইন্টারনেটের জন্য অপেক্ষা না করে সময়সূচি আগে দেখানো হয়

    final w = await fetchWeather(s.lat, s.lon);
    if (w != null) {
      await HomeWidget.saveWidgetData<String>('temp_now', '${w.temp}');
      if (w.daily.isNotEmpty) {
        await HomeWidget.saveWidgetData<String>('tmin_today', '${w.daily[0].minTemp}');
        await HomeWidget.saveWidgetData<String>('tmax_today', '${w.daily[0].maxTemp}');
        await HomeWidget.saveWidgetData<String>('rain_today', '${w.daily[0].maxRain}');
      }
      await _redrawWidgets();
    }
  } catch (_) {}
}

Future<void> _redrawWidgets() async {
  for (final name in ['NurNamaWidgetProvider', 'NurNamaPlainWidgetProvider']) {
    await HomeWidget.updateWidget(androidName: name, qualifiedAndroidName: 'com.masum.nurnama.$name');
  }
}
