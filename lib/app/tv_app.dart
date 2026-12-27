import 'package:flutter/material.dart';
import 'theme/elvano_theme.dart';
import 'widgets/hud_panel.dart';

class ElvanoTvApp extends StatelessWidget {
  const ElvanoTvApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Elvano TV',
        debugShowCheckedModeBanner: false,
        theme: ElvanoTheme.tv(),
        home: const _TvStarterScreen(),
      );
}

class _TvStarterScreen extends StatefulWidget {
  const _TvStarterScreen();

  @override
  State<_TvStarterScreen> createState() => _TvStarterScreenState();
}

class _TvStarterScreenState extends State<_TvStarterScreen> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, result) {
        if (!didPop) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('ELVANO TV tetap pada layar standby.')),
          );
        }
      },
      child: Scaffold(
        body: LayoutBuilder(builder: (context, constraints) {
          final horizontal = (constraints.maxWidth * .05).clamp(24.0, 48.0);
          final vertical = (constraints.maxHeight * .05).clamp(16.0, 27.0);
          return Padding(
            padding: EdgeInsets.symmetric(horizontal: horizontal, vertical: vertical),
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 1200),
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    const Text('ELVANO STATION', style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800, letterSpacing: 3)),
                    const SizedBox(height: 28),
                    HudPanel(
                      accent: const Color(0xFF0866FF),
                      padding: const EdgeInsets.symmetric(horizontal: 32, vertical: 28),
                      child: const Column(children: [
                        Text('02:00:00', style: TextStyle(fontSize: 88, fontWeight: FontWeight.w800, fontFeatures: [FontFeature.tabularFigures()])),
                        SizedBox(height: 10),
                        Text('TV DISPLAY MODE • READY TO PAIR', style: TextStyle(fontSize: 18, letterSpacing: 2)),
                      ]),
                    ),
                    const SizedBox(height: 28),
                    Focus(
                      autofocus: true,
                      onFocusChange: (value) => setState(() => _focused = value),
                      child: Builder(builder: (context) {
                        return AnimatedScale(
                          scale: _focused ? 1.035 : 1,
                          duration: const Duration(milliseconds: 140),
                          child: FilledButton(
                            style: FilledButton.styleFrom(
                              backgroundColor: _focused ? const Color(0xFFB7FF00) : const Color(0xFF151B27),
                              foregroundColor: _focused ? const Color(0xFF080B12) : Colors.white,
                              side: BorderSide(color: _focused ? const Color(0xFFD4FF66) : const Color(0xFF252D3A), width: _focused ? 3 : 1),
                              padding: const EdgeInsets.symmetric(horizontal: 36, vertical: 20),
                              shadowColor: const Color(0xFFB7FF00),
                              elevation: _focused ? 12 : 0,
                            ),
                            onPressed: () => ScaffoldMessenger.of(context).showSnackBar(
                              const SnackBar(content: Text('Uji fokus D-pad berhasil. Pairing masuk STEP 4.')),
                            ),
                            child: const Text('UJI FOKUS D-PAD', style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
                          ),
                        );
                      }),
                    ),
                  ],
                ),
              ),
            ),
          );
        }),
      ),
    );
  }
}
