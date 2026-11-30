
part of 'main.dart';

class Weather {
  final double temp;
  final int rainChance;
  Weather(this.temp, this.rainChance);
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
    final rain = j['hourly']['precipitation_probability'] as List;
    final h = DateTime.now().hour;
    final chance = h < rain.length ? (rain[h] as num).toInt() : 0;
    return Weather(temp, chance);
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
            leading: const Icon(Icons.thermostat),
            title: Text(w == null ? 'আবহাওয়া পাওয়া যায়নি' : '${bn(w.temp.round())}°C'),
            subtitle: Text(w == null ? '' : 'বৃষ্টির সম্ভাবনা: ${bn(w.rainChance)}% (পূর্বাভাস)'),
          ),
        );
      },
    );
  }
}
