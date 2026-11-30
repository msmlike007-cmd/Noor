part of 'main.dart';

class Weather {
  final double temp;
  final int rainChance;
  final List<int> hourly;
  Weather(this.temp, this.rainChance, this.hourly);
}

Future<Weather?> fetchWeather(double lat, double lon) async {
  try {
    final uri = Uri.parse(
        'https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon'
        '&current=temperature_2m&hourly=precipitation_probability&timezone=auto&forecast_days=1');
    final r = await http.get(uri).timeout(const Duration(seconds: 12));
    if (r.statusCode != 200) return null;
    final j = jsonDecode(utf8.decode(r.bodyBytes)) as Map<String, dynamic>;
    final temp = (j['current']['temperature_2m'] as num).toDouble();
    final hourly = (j['hourly']['precipitation_probability'] as List).map((e) => (e as num).toInt()).toList();
    final h = DateTime.now().hour;
    final chance = h < hourly.length ? hourly[h] : 0;
    return Weather(temp, chance, hourly);
  } catch (_) {
    return null;
  }
}

class WeatherCard extends StatelessWidget {
  final AppState s;
  const WeatherCard(this.s, {super.key});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<Weather?>(
      future: fetchWeather(s.lat, s.lon),
      builder: (context, snap) {
        final w = snap.data;
        return Card(
          child: ListTile(
            onTap: w == null ? null : () => showWeatherDetail(context, w),
            leading: const Icon(Icons.thermostat),
            title: Text(w == null ? 'আবহাওয়া পাওয়া যায়নি' : '${bn(w.temp.round())}°C'),
            subtitle: Text(w == null ? '' : 'বৃষ্টির সম্ভাবনা: ${bn(w.rainChance)}% (পূর্বাভাস)'),
            trailing: const Icon(Icons.chevron_right),
          ),
        );
      },
    );
  }
}

void showWeatherDetail(BuildContext context, Weather w) {
  final now = DateTime.now().hour;
  final maxRain = w.hourly.sublist(now).fold<int>(0, (a, b) => b > a ? b : a);
  showModalBottomSheet(
    context: context,
    builder: (_) => Padding(
      padding: const EdgeInsets.all(16),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            maxRain >= 50 ? 'আজ বৃষ্টির সম্ভাবনা আছে' : 'আজ বৃষ্টির সম্ভাবনা কম',
            style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 4),
          Text('বাকি সময়ের হিসাব (সর্বোচ্চ ${bn(maxRain)}%)'),
          const SizedBox(height: 12),
          SizedBox(
            height: 260,
            child: ListView(
              children: [
                for (var h = now; h < w.hourly.length; h++)
                  ListTile(
                    dense: true,
                    title: Text('${bn(h.toString().padLeft(2, '0'))}:০০'),
                    trailing: Text('${bn(w.hourly[h])}%'),
                  ),
              ],
            ),
          ),
          const Text('পূর্বাভাস, Open-Meteo', style: TextStyle(fontSize: 12)),
        ],
      ),
    ),
  );
}

class NextPrayerCard extends StatelessWidget {
  final AppState s;
  const NextPrayerCard(this.s, {super.key});

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now();
    final d = timesFor(now, s);
    var name = 'ফজর';
    var time = d.nextFajr;
    for (var i = 0; i < 5; i++) {
      if (d.five[i].isAfter(now)) {
        name = prayers[i];
        time = d.five[i];
        break;
      }
    }
    return Card(
      child: ListTile(
        leading: const Icon(Icons.access_time),
        title: Text('পরের নামাজ: $name'),
        subtitle: Text('${fmt(time)}  ·  ইফতার: ${fmt(d.five[3])}'),
      ),
    );
  }
}
