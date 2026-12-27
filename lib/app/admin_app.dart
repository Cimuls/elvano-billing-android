import 'package:flutter/material.dart';
import 'theme/elvano_theme.dart';
import 'widgets/hud_panel.dart';

class ElvanoAdminApp extends StatelessWidget {
  const ElvanoAdminApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Elvano Kasir',
        debugShowCheckedModeBanner: false,
        theme: ElvanoTheme.admin(),
        home: const _AdminStarterScreen(),
      );
}

class _AdminStarterScreen extends StatelessWidget {
  const _AdminStarterScreen();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('ELVANO STATION')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(20),
          children: [
            const HudPanel(
              accent: Color(0xFF0866FF),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('ELVANO STATION', style: TextStyle(fontSize: 24, fontWeight: FontWeight.w800)),
                  SizedBox(height: 8),
                  Text('KASIR CONTROL CENTER'),
                  SizedBox(height: 16),
                  Text('SISTEM SIAP DIKONFIGURASI', style: TextStyle(color: Color(0xFF9AA6B8))),
                ],
              ),
            ),
            const SizedBox(height: 20),
            Wrap(spacing: 8, runSpacing: 8, children: const [
              _StatusChip('AKTIF / LUNAS', Color(0xFFB7FF00)),
              _StatusChip('STANDBY', Color(0xFF00A3FF)),
              _StatusChip('PENDING / WARNING', Color(0xFFFF7518)),
            ]),
            const SizedBox(height: 24),
            FilledButton.icon(
              onPressed: () => ScaffoldMessenger.of(context).showSnackBar(
                const SnackBar(content: Text('Pairing perangkat tersedia pada STEP 4.')),
              ),
              icon: const Icon(Icons.add_link),
              label: const Text('TAMBAH PERANGKAT TV'),
            ),
          ],
        ),
      ),
    );
  }
}

class _StatusChip extends StatelessWidget {
  const _StatusChip(this.label, this.color);
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) => Chip(
        side: BorderSide(color: color.withValues(alpha: .65)),
        backgroundColor: color.withValues(alpha: .10),
        label: Text(label, style: TextStyle(color: color, fontWeight: FontWeight.bold)),
      );
}
