import 'package:cloud_firestore/cloud_firestore.dart';
import 'package:firebase_auth/firebase_auth.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_database/firebase_database.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../app/app_mode.dart';

final firebaseReadyProvider = StateProvider<bool>((ref) => Firebase.apps.isNotEmpty);
final firebaseAuthProvider = Provider<FirebaseAuth>((ref) => FirebaseAuth.instance);
final firestoreProvider = Provider<FirebaseFirestore>((ref) => FirebaseFirestore.instance);
final rtdbProvider = Provider<FirebaseDatabase>((ref) => FirebaseDatabase.instance);

Future<bool> initializeElvanoFirebase(AppMode mode) async {
  const enabled = bool.fromEnvironment('USE_FIREBASE', defaultValue: false);
  if (!enabled) {
    debugPrint('ELVANO Firebase disabled (USE_FIREBASE=false); running local/offline scaffold.');
    return false;
  }
  try {
    // Generated options are flavor-specific and imported only after FlutterFire setup.
    // See docs/03_firebase_setup.md for the exact configure commands.
    throw StateError('Firebase options have not been generated. Run flutterfire configure for this flavor.');
  } catch (error, stack) {
    debugPrint('ELVANO Firebase initialization skipped: $error');
    debugPrintStack(stackTrace: stack);
    return false;
  }
}
