import 'dart:convert';
import 'dart:math';
import 'package:crypto/crypto.dart';

class PinHasher {
  PinHasher({Random? random}) : _random = random ?? Random.secure();
  final Random _random;

  String hashPin(String pin) {
    if (pin.isEmpty) throw ArgumentError.value(pin, 'pin', 'PIN cannot be empty');
    final salt = List<int>.generate(16, (_) => _random.nextInt(256));
    final saltText = base64UrlEncode(salt);
    final digest = sha256.convert([...salt, ...utf8.encode(pin)]).toString();
    return '$saltText:$digest';
  }

  bool verifyPin(String inputPin, String storedHash) {
    final parts = storedHash.split(':');
    if (parts.length != 2) return false;
    try {
      final salt = base64Url.decode(base64Url.normalize(parts[0]));
      final expected = parts[1].toLowerCase();
      final actual = sha256.convert([...salt, ...utf8.encode(inputPin)]).toString();
      return _constantTimeEquals(actual, expected);
    } catch (_) {
      return false;
    }
  }

  bool _constantTimeEquals(String a, String b) {
    final aa = utf8.encode(a);
    final bb = utf8.encode(b);
    var diff = aa.length ^ bb.length;
    final maxLength = max(aa.length, bb.length);
    for (var i = 0; i < maxLength; i++) {
      final x = i < aa.length ? aa[i] : 0;
      final y = i < bb.length ? bb[i] : 0;
      diff |= x ^ y;
    }
    return diff == 0;
  }
}
