part of 'main.dart';

Future<void> syncWidget(AppState s) async {
  try {
    final now = DateTime.now();
    final tt = timesFor(dOnly(now), s);
    DateTime? nx;
    var ni = 0;
    for (var i = 0; i < 5; i++) {
      if (tt.five[i].isAfter(now)) {
        nx = tt.five[i];
        ni = i;
        break;
      }
    }
    nx ??= tt.nextFajr;
    await HomeWidget.saveWidgetData<String>('date', '${wdBn[now.weekday % 7]}, ${enStr(now)}');
    await HomeWidget.saveWidgetData<String>('time', 'পরের ওয়াক্ত ${prayers[ni]}: ${fmt(nx)}');
    await HomeWidget.saveWidgetData<String>('next', 'ইফতার: ${fmt(tt.five[3])}');
    await HomeWidget.updateWidget(
      androidName: 'NurNamaWidgetProvider',
      qualifiedAndroidName: 'com.masum.nurnama.NurNamaWidgetProvider',
    );
  } catch (_) {}
}
