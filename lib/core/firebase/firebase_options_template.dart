// SAFE TEMPLATE ONLY. Copy the generated flavor options into separate files.
// Never commit real API keys or service-account credentials in a public repository.
import '../app/app_mode.dart';

class FirebaseOptionsTemplate {
  static Object forMode(AppMode mode) {
    switch (mode) {
      case AppMode.admin:
        throw StateError('Generate lib/core/firebase/firebase_options_admin.dart with FlutterFire CLI.');
      case AppMode.tv:
        throw StateError('Generate lib/core/firebase/firebase_options_tv.dart with FlutterFire CLI.');
    }
  }
}
