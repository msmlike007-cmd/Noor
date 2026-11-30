import 'package:home_widget/home_widget.dart';

/// উইজেটে দেখানোর ডেটা পাঠায়। নামাজের সময় হিসাবের পরে ডাকুন।
Future<void> pushWidgetData({
  required String timeText,
  required String dateText,
  required String nextPrayerText,
}) async {
  await HomeWidget.saveWidgetData<String>('time', timeText);
  await HomeWidget.saveWidgetData<String>('date', dateText);
  await HomeWidget.saveWidgetData<String>('next', nextPrayerText);
  await HomeWidget.updateWidget(
    androidName: 'NurNamaWidgetProvider',
    qualifiedAndroidName: 'com.masum.nurnama.NurNamaWidgetProvider',
  );
}
