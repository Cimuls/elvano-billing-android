import 'dart:math';
import 'package:flutter_test/flutter_test.dart';
import 'package:elvano_billing/core/utils/billing_math.dart';
import 'package:elvano_billing/core/utils/pin_hasher.dart';

void main() {
  group('BillingMath Zero-Tick-Sync', () {
    test('ACTIVE countdown is expectedEndAt minus server now', () {
      expect(BillingMath.remainingMs(expectedEndAtMs:5000,nowServerMs:1200),3800);
      expect(BillingMath.remainingMs(expectedEndAtMs:1000,nowServerMs:2000),0);
    });
    test('PAUSED countdown freezes at pausedAt', () {
      expect(BillingMath.remainingMs(expectedEndAtMs:10000,nowServerMs:9000,pausedAtMs:4000),6000);
    });
    test('RESUME shifts expected end and accumulates pause duration', () {
      final result=BillingMath.resume(expectedEndAtMs:10000,pausedAtMs:4000,resumedAtMs:7000,totalPausedMs:500);
      expect(result.pauseDeltaMs,3000);
      expect(result.newTotalPausedMs,3500);
      expect(result.newExpectedEndAtMs,13000);
      expect(result.pausedAtMs,isNull);
    });
  });

  group('BillingMath payment', () {
    test('total bill rounds up integer Rupiah', () {
      expect(BillingMath.totalBill(hourlyRateSnapshot:7000,durationMinutes:120),14000);
      expect(BillingMath.totalBill(hourlyRateSnapshot:5000,durationMinutes:1),84);
    });
    test('payment status derives unpaid, partial, paid', () {
      expect(BillingMath.paymentStatus(paidAmount:0,totalBill:5000),'UNPAID');
      expect(BillingMath.paymentStatus(paidAmount:2000,totalBill:5000),'PARTIAL');
      expect(BillingMath.paymentStatus(paidAmount:5000,totalBill:5000),'PAID');
    });
  });

  group('PinHasher', () {
    test('matches correct PIN and rejects mismatch', () {
      final hasher=PinHasher();
      final hash=hasher.hashPin('1234');
      expect(hasher.verifyPin('1234',hash),isTrue);
      expect(hasher.verifyPin('4321',hash),isFalse);
    });
    test('uses a unique random salt for each hash', () {
      final hasher=PinHasher(random:Random.secure());
      final first=hasher.hashPin('1234');
      final second=hasher.hashPin('1234');
      expect(first.split(':').first,isNot(second.split(':').first));
    });
  });
}
