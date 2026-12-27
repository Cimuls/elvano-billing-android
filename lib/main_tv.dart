import 'package:flutter/widgets.dart';
import 'app/app_mode.dart';
import 'app/bootstrap.dart';
import 'app/tv_app.dart';

Future<void> main() => bootstrap(
      mode: AppMode.tv,
      builder: () => const ElvanoTvApp(),
    );
