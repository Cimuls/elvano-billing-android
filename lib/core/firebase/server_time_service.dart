import 'dart:async';
import 'package:firebase_database/firebase_database.dart';
import 'package:hive/hive.dart';

class ServerTimeService {
  ServerTimeService(this._database, this._settingsBox);
  final FirebaseDatabase _database;
  final Box<dynamic> _settingsBox;
  StreamSubscription<DatabaseEvent>? _subscription;
  int _offsetMs = 0;
  int _anchorServerMs = 0;
  final Stopwatch _monotonic = Stopwatch();

  int get offsetMs => _offsetMs;

  // Monotonic elapsed time keeps the estimate stable if the wall clock changes
  // while the process remains alive and the network is unavailable.
  int nowServerMs() {
    if (!_monotonic.isRunning) {
      return DateTime.now().millisecondsSinceEpoch + _offsetMs;
    }
    return _anchorServerMs + _monotonic.elapsedMilliseconds;
  }

  Future<void> start() async {
    _offsetMs = (_settingsBox.get('server_time_offset_ms') as num?)?.toInt() ?? 0;
    _anchorServerMs = DateTime.now().millisecondsSinceEpoch + _offsetMs;
    _monotonic
      ..reset()
      ..start();
    await _subscription?.cancel();
    _subscription = _database.ref('.info/serverTimeOffset').onValue.listen((event) async {
      final value = event.snapshot.value;
      if (value is num) {
        _offsetMs = value.toInt();
        _anchorServerMs = DateTime.now().millisecondsSinceEpoch + _offsetMs;
        _monotonic.reset();
        await _settingsBox.put('server_time_offset_ms', _offsetMs);
      }
    });
  }

  Future<void> dispose() async {
    await _subscription?.cancel();
    _monotonic.stop();
  }
}
