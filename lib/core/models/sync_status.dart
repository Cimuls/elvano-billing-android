enum SyncStatus {
  pending, synced, failed;
  String get value => name.toUpperCase();
  static SyncStatus fromValue(dynamic value) => SyncStatus.values.firstWhere((e) => e.value == value.toString().toUpperCase(), orElse: () => SyncStatus.pending);
}
