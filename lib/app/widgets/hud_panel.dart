import 'package:flutter/material.dart';
import '../theme/elvano_colors.dart';

class HudPanel extends StatelessWidget {
  const HudPanel({super.key, required this.child, this.accent = ElvanoColors.electricBlue, this.padding = const EdgeInsets.all(20)});
  final Widget child;
  final Color accent;
  final EdgeInsetsGeometry padding;

  @override
  Widget build(BuildContext context) => CustomPaint(
        painter: _HudPainter(accent),
        child: Container(
          padding: padding,
          decoration: BoxDecoration(color: ElvanoColors.bgSurface.withValues(alpha: .96), border: Border.all(color: ElvanoColors.bgBorder)),
          child: child,
        ),
      );
}

class _HudPainter extends CustomPainter {
  const _HudPainter(this.accent);
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final glow = Paint()..color = accent.withValues(alpha: .10)..style = PaintingStyle.stroke..strokeWidth = 5..maskFilter = const MaskFilter.blur(BlurStyle.normal, 5);
    final line = Paint()..color = accent.withValues(alpha: .85)..style = PaintingStyle.stroke..strokeWidth = 2;
    const c = 18.0;
    final path = Path()
      ..moveTo(0, c)..lineTo(0, 0)..lineTo(c, 0)
      ..moveTo(size.width-c, 0)..lineTo(size.width, 0)..lineTo(size.width, c)
      ..moveTo(size.width, size.height-c)..lineTo(size.width, size.height)..lineTo(size.width-c, size.height)
      ..moveTo(c, size.height)..lineTo(0, size.height)..lineTo(0, size.height-c);
    canvas.drawPath(path, glow);
    canvas.drawPath(path, line);
  }

  @override
  bool shouldRepaint(covariant _HudPainter oldDelegate) => oldDelegate.accent != accent;
}
