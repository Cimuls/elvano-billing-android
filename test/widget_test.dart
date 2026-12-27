import 'package:flutter_test/flutter_test.dart';
import 'package:flutter/material.dart';
import 'package:elvano_billing/app/admin_app.dart';
import 'package:elvano_billing/app/tv_app.dart';
import 'package:elvano_billing/app/widgets/hud_panel.dart';

void main() {
  testWidgets('admin starter renders ELVANO STATION and HUD', (tester) async {
    await tester.pumpWidget(const ElvanoAdminApp());
    expect(find.text('ELVANO STATION'), findsOneWidget);
    expect(find.byType(HudPanel), findsOneWidget);
  });

  testWidgets('TV starter renders countdown and HUD', (tester) async {
    await tester.binding.setSurfaceSize(const Size(1280, 720));
    await tester.pumpWidget(const ElvanoTvApp());
    expect(find.text('02:00:00'), findsOneWidget);
    expect(find.byType(HudPanel), findsOneWidget);
    await tester.binding.setSurfaceSize(null);
  });
}
