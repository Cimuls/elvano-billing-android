import 'dart:math' as math;

class ResumeCalculation {
  const ResumeCalculation({required this.pauseDeltaMs, required this.newTotalPausedMs, required this.newExpectedEndAtMs, this.pausedAtMs});
  final int pauseDeltaMs;
  final int newTotalPausedMs;
  final int newExpectedEndAtMs;
  final int? pausedAtMs;
}

class BillingMath {
  static int remainingMs({required int expectedEndAtMs, required int nowServerMs, int? pausedAtMs}) {
    final reference = pausedAtMs ?? nowServerMs;
    return math.max(0, expectedEndAtMs - reference);
  }

  static ResumeCalculation resume({required int expectedEndAtMs, required int pausedAtMs, required int resumedAtMs, required int totalPausedMs}) {
    final delta = math.max(0, resumedAtMs - pausedAtMs);
    return ResumeCalculation(
      pauseDeltaMs: delta,
      newTotalPausedMs: totalPausedMs + delta,
      newExpectedEndAtMs: expectedEndAtMs + delta,
      pausedAtMs: null,
    );
  }

  static int totalBill({required int hourlyRateSnapshot, required int durationMinutes}) {
    if (hourlyRateSnapshot < 0 || durationMinutes < 0) throw ArgumentError('Rate and duration must be non-negative');
    return (hourlyRateSnapshot * durationMinutes + 59) ~/ 60;
  }

  static String paymentStatus({required int paidAmount, required int totalBill}) {
    if (paidAmount <= 0) return 'UNPAID';
    if (paidAmount < totalBill) return 'PARTIAL';
    return 'PAID';
  }
}
