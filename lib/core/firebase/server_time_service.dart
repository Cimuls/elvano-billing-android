import 'dart:async';
import 'package:firebase_database/firebase_database.dart';
import 'package:hive/hive.dart';

class ServerTimeService {
  ServerTimeService(this._database, this._settingsBox);
  final FirebaseDatabase _database;
  final Box<dynamic> _settingsBox;
  StreamSubscription<DatabaseEvent>? _subscription;
  int _offsetMs = 0;

  int get offsetMs => _offsetMs;
  int nowServerMs() => DateTime.now().millisecondsSinceEpoch + _offsetMs;

  Future<void> start() async {
    _offsetMs = (_settingsBox.get('server_time_offset_ms') as num?)?.toInt() ?? 0;
    await _subscription?.cancel();
    _subscription = _database.ref('.info/serverTimeOffset').onValue.listen((event) async {
      final value = event.snapshot.value;
      if (value is num) {
        _offsetMs = value.toInt();
        await _settingsBox.put('server_time_offset_ms', _offsetMs);
      }
    });
  }

  Future<void> dispose() async => _subscription?.cancel();
}
