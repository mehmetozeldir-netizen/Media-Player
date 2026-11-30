import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'screens/home_screen.dart';

void main() {
  // Render Flutter UI first. Native services are optional and must never
  // prevent the first frame from appearing.
  WidgetsFlutterBinding.ensureInitialized();

  // Keep uncaught Flutter/plugin errors visible in logs instead of silently
  // leaving the user with a blank screen.
  FlutterError.onError = (details) {
    FlutterError.presentError(details);
    debugPrint('Flutter framework error: ${details.exception}');
    debugPrintStack(stackTrace: details.stack);
  };
  ui.PlatformDispatcher.instance.onError = (error, stackTrace) {
    debugPrint('Uncaught application error: $error');
    debugPrintStack(stackTrace: stackTrace);
    return true;
  };

  runApp(const MediaPlayerApp());
  // AdMob is intentionally not initialized during launch while Android
  // device startup stability is being verified. Ads can be re-enabled later.
}

class MediaPlayerApp extends StatelessWidget {
  const MediaPlayerApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Media Player',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme.fromSeed(
          seedColor: const Color(0xFFE53935),
          brightness: Brightness.light,
        ),
        scaffoldBackgroundColor: const Color(0xFFF7F7F8),
        appBarTheme: const AppBarTheme(
          backgroundColor: Colors.white,
          surfaceTintColor: Colors.white,
          elevation: 0,
        ),
      ),
      builder: (context, child) => child ?? const SizedBox.shrink(),
      home: const HomeScreen(),
    );
  }
}
