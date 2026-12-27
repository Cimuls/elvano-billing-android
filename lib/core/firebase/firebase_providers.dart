import 'package:cloud_firestore/cloud_firestore.dart';
import 'package:firebase_auth/firebase_auth.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_database/firebase_database.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../app/app_mode.dart';
import 'firebase_options_admin.dart';
import 'firebase_options_tv.dart';

final firebaseReadyProvider = Provider<bool>((ref) => Firebase.apps.isNotEmpty);
final firebaseAuthProvider = Provider<FirebaseAuth>((ref) => FirebaseAuth.instance);
final firestoreProvider = Provider< FirebaseFirestore>((ref) => FirebaseFirestore.instance);
final rtdbProvider = Provider<FirebaseDatabase>((ref) {
  final mode = ref.watch(appModeProvider);
  final url = mode == AppMode.admin ? firebaseDatabaseUrlAdmin : firebaseDatabaseUrlTv;
  final app = Firebase.app();
  return url == null || url.isEmpty
      ? FirebaseDatabase.instanceFor(app: app)
      : FirebaseDatabase.instanceFor(app: app, databaseURL: url);
});

Future<bool> initializeElvanoFirebase(AppMode mode) async {
  const enabled = bool.fromEnvironment('USE_FIREBASE', defaultValue: false);
  if (!enabled) {
    debugPrint('ELVANO Firebase disabled (USE_FIREBASE=false); local/offline mode.');
    return false;
  }
  try {
    final options = mode == AppMode.admin ? firebaseOptionsAdmin : firebaseOptionsTv;
    final databaseUrl = mode == AppMode.admin ? firebaseDatabaseUrlAdmin : firebaseDatabaseUrlTv;
    final app = Firebase.apps.isEmpty
        ? await Firebase.initializeApp(options: options)
        : Firebase.app();
    final firestore = FirebaseFirestore.instanceFor(app: app);
    try {
      firestore.settings = const Settings(
        persistenceEnabled: true,
        cacheSizeBytes: Settings.CACHE_SIZE_UNLIMITED,
      );
    } catch (error) {
      debugPrint('Firestore persistence setting not applied (possibly already initialized): $error');
    }
    final database = databaseUrl == null || databaseUrl.isEmpty
        ? FirebaseDatabase.instanceFor(app: app)
        : FirebaseDatabase.instanceFor(app: app, databaseURL: databaseUrl);
    try {
      database.setPersistenceEnabled(true);
    } catch (error) {
      debugPrint('RTDB persistence setting not applied: $error');
    }
    debugPrint('ELVANO Firebase initialized for $mode.');
    return true;
  } catch (error, stack) {
    debugPrint('ELVANO Firebase initialization skipped: $error');
    debugPrintStack(stackTrace: stack);
    return false;
  }
}
