import 'package:flutter_riverpod/flutter_riverpod.dart';

enum AppMode { admin, tv }

final appModeProvider = Provider<AppMode>(
  (ref) => throw StateError('appModeProvider must be overridden in bootstrap'),
);
