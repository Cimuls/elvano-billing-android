import 'package:flutter/material.dart';

abstract final class ElvanoColors {
  static const bgPrimary = Color(0xFF080B12);
  static const bgSurface = Color(0xFF151B27);
  static const bgBorder = Color(0xFF252D3A);
  static const electricBlue = Color(0xFF0866FF);
  static const electricBlueDark = Color(0xFF0047AB);
  static const electricBlueBright = Color(0xFF00A3FF);
  static const limeGreen = Color(0xFFB7FF00);
  static const limeGreenDark = Color(0xFF78B900);
  static const limeGreenSoft = Color(0xFFD4FF66);
  static const foxOrange = Color(0xFFFF7518);
  static const foxOrangeDark = Color(0xFFC94D13);
  static const foxOrangeLight = Color(0xFFFFAA55);
  static const textPrimary = Color(0xFFFFFFFF);
  static const textSecondary = Color(0xFF9AA6B8);
  static const textMuted = Color(0xFF667387);

  static const statusOnline = limeGreen;
  static const statusActive = limeGreen;
  static const statusPaid = limeGreen;
  static const statusStandby = electricBlueBright;
  static const statusWarning = foxOrange;
  static const statusUnpaid = foxOrange;
  static const statusPendingSync = foxOrangeLight;
  static const statusOffline = textMuted;
}
