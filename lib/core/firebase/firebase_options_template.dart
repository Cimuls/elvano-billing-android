// Safe flavor selector template. The two files below are replaced by FlutterFire CLI.
// Generated FirebaseOptions carry the flavor-specific apiKey, appId and databaseURL.
import 'package:firebase_core/firebase_core.dart';
import '../../app/app_mode.dart';
import 'firebase_options_admin.dart' as admin;
import 'firebase_options_tv.dart' as tv;

class DefaultFirebaseOptionsTemplate {
  static FirebaseOptions forMode(AppMode mode) => switch (mode) {
    AppMode.admin => admin.DefaultFirebaseOptions.currentPlatform,
    AppMode.tv => tv.DefaultFirebaseOptions.currentPlatform,
  };

  static String? databaseUrlForMode(AppMode mode) => forMode(mode).databaseURL;
}
