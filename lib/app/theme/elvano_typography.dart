import 'dart:ui';
import 'package:flutter/material.dart';

abstract final class ElvanoTypography {
  static const displayFamily = 'ElvanoDisplay';
  static const bodyFamily = 'ElvanoBody';

  static TextTheme build({required bool tv}) {
    final scale = tv ? 1.0 : 1.0;
    return TextTheme(
      displayLarge: TextStyle(fontFamily: displayFamily, fontSize: 96 * scale, fontWeight: FontWeight.w800, height: 1, color: Colors.white, fontFeatures: const [FontFeature.tabularFigures()]),
      displayMedium: TextStyle(fontFamily: displayFamily, fontSize: 64 * scale, fontWeight: FontWeight.w800, color: Colors.white),
      headlineMedium: TextStyle(fontFamily: displayFamily, fontSize: (tv ? 32 : 28) * scale, fontWeight: FontWeight.w700, color: Colors.white),
      titleMedium: TextStyle(fontFamily: bodyFamily, fontSize: (tv ? 20 : 16) * scale, fontWeight: FontWeight.w600, color: Colors.white, fontFeatures: const [FontFeature.tabularFigures()]),
      bodyLarge: TextStyle(fontFamily: bodyFamily, fontSize: (tv ? 18 : 16) * scale, color: const Color(0xFF9AA6B8)),
      bodyMedium: TextStyle(fontFamily: bodyFamily, fontSize: (tv ? 16 : 14) * scale, color: const Color(0xFF9AA6B8)),
      labelLarge: TextStyle(fontFamily: bodyFamily, fontSize: (tv ? 18 : 14) * scale, fontWeight: FontWeight.w700, letterSpacing: 1.1),
    );
  }
}
