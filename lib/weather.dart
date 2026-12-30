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

Weather? _parseWeather(String body) {
  try {
    final j = jsonDecode(body) as Map<String, dynamic>;
    final temp = (j['current']['temperature_2m'] as num).toDouble();

    final d = j['daily'];
    final dates = (d['time'] as List).map((e) => DateTime.parse(e as String)).toList();
    final rains = (d['precipitation_probability_max'] as List).map((e) => ((e ?? 0) as num).toInt()).toList();
    final maxs = (d['temperature_2m_max'] as List).map((e) => (e as num).toDouble()).toList();
    final mins = (d['temperature_2m_min'] as List).map((e) => (e as num).toDouble()).toList();
    final today = dOnly(now0());
    final daily = <DayForecast>[
      for (var i = 0; i < dates.length; i++)
        if (!dates[i].isBefore(today)) DayForecast(dates[i], rains[i], maxs[i], mins[i]),
    ];

    // শুধু আজকের ২৪ ঘণ্টা
    final all = (j['hourly']['precipitation_probability'] as List).map((e) => ((e ?? 0) as num).toInt()).toList();
    final hourly = all.skip(math.max(0, daysBetween(dates.first, today)) * 24).take(24).toList();
    final h = now0().hour;

    return Weather(temp, h < hourly.length ? hourly[h] : 0, hourly, daily);
  } catch (_) {
    return null;
  }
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
    final body = utf8.decode(r.bodyBytes);
    final w = _parseWeather(body);
    if (w != null) {
      final sp = await SharedPreferences.getInstance();
      await sp.setString('wx_body', body);
    }
    return w;
  } catch (_) {
    return null;
  }
}

/// আবহাওয়া নিজে থেকেই হালনাগাদ হয়: প্রতি ১০ মিনিটে, আর ব্যর্থ হলে ৩০ সেকেন্ড পর আবার।
/// ইন্টারনেট না থাকলে শেষবারের তথ্য দেখায়।
class WeatherCard extends StatefulWidget {
  final AppState s;
  const WeatherCard(this.s, {super.key});
  @override
  State<WeatherCard> createState() => _WeatherCardState();
}

class _WeatherCardState extends State<WeatherCard> {
  Weather? w;
  Timer? timer;
  String _loc = '';
  DateTime? _ok, _try;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    timer = Timer.periodic(const Duration(seconds: 5), (_) => _tick());
    _start();
  }

  Future<void> _start() async {
    final sp = await SharedPreferences.getInstance();
    final body = sp.getString('wx_body');
    if (body != null && mounted && w == null) setState(() => w = _parseWeather(body));
    await _tick();
  }

  Future<void> _tick({bool force = false}) async {
    if (_busy || !mounted) return;
    final loc = '${widget.s.lat},${widget.s.lon}';
    final now = DateTime.now();
    final moved = loc != _loc;
    final stale = _ok == null || now.difference(_ok!).inMinutes >= 10;
    final waited = _try == null || now.difference(_try!).inSeconds >= 30;
    if (!force && !moved && !(stale && waited)) return;
    _busy = true;
    _loc = loc;
    _try = now;
    final r = await fetchWeather(widget.s.lat, widget.s.lon);
    _busy = false;
    if (r != null) {
      _ok = DateTime.now();
      if (mounted) setState(() => w = r);
    }
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final x = w;
    return Card(
      child: ListTile(
        onTap: x == null ? () => _tick(force: true) : () => showWeatherDetail(context, x),
        leading: const Icon(Icons.thermostat),
        title: Text(x == null ? 'আবহাওয়া পাওয়া যায়নি' : '${bn(x.temp.round())}°C'),
        subtitle: Text(x == null ? '' : 'বৃষ্টির সম্ভাবনা: ${bn(x.rainChance)}% (পূর্বাভাস)'),
        trailing: const Icon(Icons.chevron_right),
      ),
    );
  }
}

void showWeatherDetail(BuildContext context, Weather w) {
  final now = DateTime.now().hour;
  final maxRain = w.hourly.skip(now).fold<int>(0, (a, b) => b > a ? b : a);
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
