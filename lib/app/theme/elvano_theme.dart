import 'package:flutter/material.dart';
import 'elvano_colors.dart';
import 'elvano_typography.dart';

abstract final class ElvanoTheme {
  static ThemeData admin() => _build(tv: false);
  static ThemeData tv() => _build(tv: true);

  static ThemeData _build({required bool tv}) {
    final scheme = const ColorScheme.dark(
      primary: ElvanoColors.electricBlue,
      onPrimary: Colors.white,
      secondary: ElvanoColors.limeGreen,
      onSecondary: ElvanoColors.bgPrimary,
      surface: ElvanoColors.bgSurface,
      onSurface: ElvanoColors.textPrimary,
      error: ElvanoColors.foxOrange,
      onError: Colors.white,
    );
    final shape = BeveledRectangleBorder(
      borderRadius: BorderRadius.circular(5),
      side: const BorderSide(color: ElvanoColors.bgBorder),
    );
    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      colorScheme: scheme,
      scaffoldBackgroundColor: ElvanoColors.bgPrimary,
      fontFamily: ElvanoTypography.bodyFamily,
      textTheme: ElvanoTypography.build(tv: tv),
      cardTheme: CardThemeData(color: ElvanoColors.bgSurface, shape: shape, elevation: 0),
      appBarTheme: const AppBarTheme(backgroundColor: ElvanoColors.bgPrimary, foregroundColor: Colors.white, centerTitle: false),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: ElvanoColors.bgSurface,
        border: OutlineInputBorder(borderRadius: BorderRadius.zero, borderSide: const BorderSide(color: ElvanoColors.bgBorder)),
        enabledBorder: const OutlineInputBorder(borderRadius: BorderRadius.zero, borderSide: BorderSide(color: ElvanoColors.bgBorder)),
        focusedBorder: const OutlineInputBorder(borderRadius: BorderRadius.zero, borderSide: BorderSide(color: ElvanoColors.electricBlue, width: 2)),
        labelStyle: const TextStyle(color: ElvanoColors.textSecondary),
      ),
      elevatedButtonTheme: ElevatedButtonThemeData(style: ElevatedButton.styleFrom(shape: shape, backgroundColor: ElvanoColors.electricBlue, foregroundColor: Colors.white, minimumSize: Size(0, tv ? 58 : 48))),
      filledButtonTheme: FilledButtonThemeData(style: FilledButton.styleFrom(shape: shape, backgroundColor: ElvanoColors.electricBlue, foregroundColor: Colors.white, minimumSize: Size(0, tv ? 58 : 48))),
      chipTheme: ChipThemeData(backgroundColor: ElvanoColors.bgSurface, side: const BorderSide(color: ElvanoColors.bgBorder), shape: shape, labelStyle: const TextStyle(color: Colors.white)),
      focusColor: ElvanoColors.limeGreen,
      visualDensity: VisualDensity.standard,
    );
  }
}
