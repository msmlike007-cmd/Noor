part of 'main.dart';

class DayForecast {
  final DateTime date;
  final int maxRain;
  final double maxTemp;
  final double minTemp;
  DayForecast(this.date, this.maxRain, this.maxTemp, this.minTemp);
}

class Weather {
  final double temp;
  final int rainChance;
  final List<int> hourly;
  final List<DayForecast> daily;
  Weather(this.temp, this.rainChance, this.hourly, this.daily);
}

Future<Weather?> fetchWeather(double lat, double lon) async {
  try {
    final uri = Uri.parse(
        'https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon'
        '&current=temperature_2m'
        '&hourly=precipitation_probability'
        '&daily=precipitation_probability_max,temperature_2m_max,temperature_2m_min'
        '&timezone=auto&forecast_days=16');
    final r = await http.get(uri).timeout(const Duration(seconds: 12));
    if (r.statusCode != 200) return null;
    final j = jsonDecode(utf8.decode(r.bodyBytes)) as Map<String, dynamic>;

    final temp = (j['current']['temperature_2m'] as num).toDouble();
    final hourly = (j['hourly']['precipitation_probability'] as List).map((e) => (e as num).toInt()).toList();
    final h = DateTime.now().hour;
    final chance = h < hourly.length ? hourly[h] : 0;

    final d = j['daily'];
    final dates = (d['time'] as List).map((e) => DateTime.parse(e as String)).toList();
    final rains = (d['precipitation_probability_max'] as List).map((e) => (e as num).toInt()).toList();
    final maxs = (d['temperature_2m_max'] as List).map((e) => (e as num).toDouble()).toList();
    final mins = (d['temperature_2m_min'] as List).map((e) => (e as num).toDouble()).toList();
    final daily = <DayForecast>[
      for (var i = 0; i < dates.length; i++) DayForecast(dates[i], rains[i], maxs[i], mins[i]),
    ];

    return Weather(temp, chance, hourly, daily);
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
    isScrollControlled: true,
    builder: (_) => SizedBox(
      height: MediaQuery.of(context).size.height * 0.7,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              maxRain >= 50 ? 'আজ বৃষ্টির সম্ভাবনা আছে' : 'আজ বৃষ্টির সম্ভাবনা কম',
              style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600),
            ),
            const SizedBox(height: 4),
            Text('আজকের বাকি সময়ের সর্বোচ্চ: ${bn(maxRain)}%'),
            const SizedBox(height: 12),
            const Text('আজকের প্রতি ঘণ্টা', style: TextStyle(fontWeight: FontWeight.w600)),
            SizedBox(
              height: 140,
              child: ListView(
                scrollDirection: Axis.horizontal,
                children: [
                  for (var h = now; h < w.hourly.length; h++)
                    SizedBox(
                      width: 64,
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Text('${bn(h.toString().padLeft(2, '0'))}:০০', style: const TextStyle(fontSize: 12)),
                          const SizedBox(height: 4),
                          Text('${bn(w.hourly[h])}%'),
                        ],
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 12),
            const Text('আগামী ১৬ দিন', style: TextStyle(fontWeight: FontWeight.w600)),
            Expanded(
              child: ListView(
                children: [
                  for (final d in w.daily)
                    ListTile(
                      dense: true,
                      title: Text('${bn(d.date.day)} ${bnMonths[d.date.month - 1]}'),
                      subtitle: Text('${bn(d.minTemp.round())}°C – ${bn(d.maxTemp.round())}°C'),
                      trailing: Text('বৃষ্টি ${bn(d.maxRain)}%'),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            const Text('পূর্বাভাস, Open-Meteo', style: TextStyle(fontSize: 12)),
          ],
        ),
      ),
    ),
  );
}
