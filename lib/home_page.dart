part of 'main.dart';

// ═════════════ Logo ═════════════
class Logo extends StatelessWidget {
  final double size;
  const Logo({super.key, this.size = 48});
  @override
  Widget build(BuildContext context) => SizedBox(
        width: size,
        height: size,
        child: ClipOval(
          child: Image.asset('assets/logo.png', fit: BoxFit.cover, errorBuilder: (_, __, ___) => CustomPaint(painter: _LogoPainter())),
        ),
      );
}

class _LogoPainter extends CustomPainter {
  @override
  void paint(Canvas c, Size z) {
    final s = z.width;
    c.drawCircle(Offset(s / 2, s / 2), s / 2,
        Paint()..shader = const RadialGradient(colors: [green2, green]).createShader(Rect.fromLTWH(0, 0, s, s)));
    final g = Paint()..color = gold;
    final a = Path()..addOval(Rect.fromCircle(center: Offset(.5 * s, .36 * s), radius: .22 * s));
    final b = Path()..addOval(Rect.fromCircle(center: Offset(.57 * s, .32 * s), radius: .19 * s));
    c.drawPath(Path.combine(PathOperation.difference, a, b), g);
    final d = Path()
      ..moveTo(.30 * s, .80 * s)
      ..quadraticBezierTo(.30 * s, .62 * s, .5 * s, .60 * s)
      ..quadraticBezierTo(.70 * s, .62 * s, .70 * s, .80 * s)
      ..close();
    c.drawPath(d, g);
    c.drawRect(Rect.fromLTRB(.28 * s, .80 * s, .72 * s, .84 * s), g);
    final st = Path();
    for (var i = 0; i < 10; i++) {
      final r = (i % 2 == 0 ? .05 : .02) * s;
