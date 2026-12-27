// Safe documentation template. Never put real credentials in this file.
// FlutterFire CLI generates firebase_options_admin.dart and firebase_options_tv.dart.
import '../../app/app_mode.dart';

class FirebaseOptionsTemplate {
  static String outputFileForMode(AppMode mode) => switch (mode) {
    AppMode.admin => 'lib/core/firebase/firebase_options_admin.dart',
    AppMode.tv => 'lib/core/firebase/firebase_options_tv.dart',
  };
}
