import 'package:flutter/widgets.dart';
import 'app/admin_app.dart';
import 'app/app_mode.dart';
import 'app/bootstrap.dart';

Future<void> main() => bootstrap(
      mode: AppMode.admin,
      builder: () => const ElvanoAdminApp(),
    );
