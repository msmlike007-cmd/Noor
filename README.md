# নূরনামা হোম স্ক্রিন উইজেট

এই ফোল্ডারে উইজেটের সব ফাইল আছে। ধাপগুলো ক্রমানুসারে করুন।

## ফাইলের তালিকা
- `lib/widget_data.dart` — ফ্লাটার থেকে উইজেটে সময় ও তারিখ পাঠায়
- `android/kotlin/com/masum/nurnama/NurNamaWidgetProvider.kt` — অ্যান্ড্রয়েড উইজেট ক্লাস
- `android/res/layout/nurnama_widget.xml` — উইজেটের লেআউট
- `android/res/xml/nurnama_widget_info.xml` — উইজেটের সাইজ ও সেটিংস
- `android/manifest_snippet.xml` — AndroidManifest.xml-এ বসানোর অংশ

## ধাপ ১: প্যাকেজ যোগ করুন
`pubspec.yaml`-এর dependencies-তে যোগ করুন:

```yaml
  home_widget: ^0.6.0
```

তারপর টার্মিনালে চালান: `flutter pub get`

## ধাপ ২: ফ্লাটার ফাইল বসান
`lib/widget_data.dart` ফাইলটি `lib/` ফোল্ডারে রাখুন।

`main.dart`-এর `main()` ফাংশনে `await Notif.init();`-এর নিচে যোগ করুন:

```dart
await HomeWidget.setAppGroupId('com.masum.nurnama');
updateWidgetData();
```

আর যেখানে নামাজের সময় হিসাব হয় (যেমন `resched()`-এর পরে) সেখানেও `updateWidgetData();` ডাকবেন।

## ধাপ ৩: অ্যান্ড্রয়েড ফাইল বসান
- `NurNamaWidgetProvider.kt` → `android/app/src/main/kotlin/com/masum/nurnama/` ফোল্ডারে
- `nurnama_widget.xml` → `android/app/src/main/res/layout/` ফোল্ডারে
- `nurnama_widget_info.xml` → `android/app/src/main/res/xml/` ফোল্ডারে

## ধাপ ৪: Manifest আপডেট করুন
`android/app/src/main/AndroidManifest.xml`-এর `<application>` ট্যাগের ভেতরে `manifest_snippet.xml`-এর কোডটি বসান।

## ধাপ ৫: বিল্ড করুন
অ্যাপ নতুন করে বিল্ড করে ফোনে ইনস্টল করুন। তারপর হোম স্ক্রিনে ফাঁকা জায়গায় চেপে ধরে "উইজেট" বেছে নূরনামা যোগ করুন।

## দ্রষ্টব্য
- উইজেট আপডেট হতে সাধারণত কয়েক মিনিট লাগে, অ্যান্ড্রয়েড এটা নিয়ন্ত্রণ করে।
- সেকেন্ড গোনা উইজেট নেই। এখানে শুধু সময়, তারিখ আর পরের নামাজ দেখানো হবে।
- কোডটি আমার পক্ষে সম্পূর্ণ পরীক্ষা করা সম্ভব হয়নি, তাই বিল্ড এরর এলে জানাবেন।
