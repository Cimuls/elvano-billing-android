import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:hive_flutter/hive_flutter.dart';
import 'package:wakelock_plus/wakelock_plus.dart';

import 'app_mode.dart';
import '../core/firebase/firebase_providers.dart';

Future<void> bootstrap({
  required AppMode mode,
  required Widget Function() builder,
}) async {
  WidgetsFlutterBinding.ensureInitialized();

  if (mode == AppMode.tv) {
    await SystemChrome.setPreferredOrientations(
      const [DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight],
    );
    await SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
    await WakelockPlus.enable();
  } else {
    await SystemChrome.setPreferredOrientations(
      const [DeviceOrientation.portraitUp, DeviceOrientation.portraitDown],
    );
  }

  SystemChrome.setSystemUIOverlayStyle(const SystemUiOverlayStyle(
    statusBarColor: Color(0xFF080B12),
    systemNavigationBarColor: Color(0xFF080B12),
    statusBarIconBrightness: Brightness.light,
    systemNavigationBarIconBrightness: Brightness.light,
  ));

  await Hive.initFlutter();
  await Hive.openBox<dynamic>('settings_box');
  await Hive.openBox<dynamic>('devices_box');
  await Hive.openBox<dynamic>('sessions_box');
  await Hive.openBox<dynamic>('outbox_box');

  await initializeElvanoFirebase(mode);

  runApp(ProviderScope(
    overrides: [appModeProvider.overrideWithValue(mode)],
    child: builder(),
  ));
}
