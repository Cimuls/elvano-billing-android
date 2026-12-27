import 'dart:convert';
import 'package:cloud_firestore/cloud_firestore.dart';

int parseEpochMs(dynamic value, {int fallback = 0}) => parseNullableEpochMs(value) ?? fallback;

int? parseNullableEpochMs(dynamic value) {
  if (value == null) return null;
  if (value is Timestamp) return value.millisecondsSinceEpoch;
  if (value is DateTime) return value.millisecondsSinceEpoch;
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) {
    final asInt = int.tryParse(value);
    if (asInt != null) return asInt;
    return DateTime.tryParse(value)?.millisecondsSinceEpoch;
  }
  if (value is Map && value['_seconds'] is num) {
    final seconds = (value['_seconds'] as num).toInt();
    final nanos = value['_nanoseconds'] is num ? (value['_nanoseconds'] as num).toInt() : 0;
    return seconds * 1000 + nanos ~/ 1000000;
  }
  return null;
}

int parseInt(dynamic value, {int fallback = 0}) => value is num ? value.toInt() : int.tryParse(value?.toString() ?? '') ?? fallback;
double parseDouble(dynamic value, {double fallback = 0}) => value is num ? value.toDouble() : double.tryParse(value?.toString() ?? '') ?? fallback;
bool parseBool(dynamic value, {bool fallback = false}) {
  if (value is bool) return value;
  if (value is num) return value != 0;
  if (value is String) {
    if (value.toLowerCase() == 'true' || value == '1') return true;
    if (value.toLowerCase() == 'false' || value == '0') return false;
  }
  return fallback;
}
Map<String, dynamic> parseStringMap(dynamic value) {
  if (value is Map<String, dynamic>) return Map<String, dynamic>.from(value);
  if (value is Map) return value.map((key, val) => MapEntry(key.toString(), val));
  if (value is String) {
    try { return parseStringMap(jsonDecode(value)); } catch (_) { return <String, dynamic>{}; }
  }
  return <String, dynamic>{};
}
