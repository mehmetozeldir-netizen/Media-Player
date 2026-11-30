import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:google_mobile_ads/google_mobile_ads.dart';
import 'package:just_audio_background/just_audio_background.dart';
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
}

class _StartupGate extends StatefulWidget {
  const _StartupGate();

  @override
  State<_StartupGate> createState() => _StartupGateState();
}

class _StartupGateState extends State<_StartupGate> {
  bool _ready = false;
  bool _adsEnabled = false;

  @override
  void initState() {
    super.initState();
    _initializeServices();
  }

  Future<bool> _initializeAudioService() async {
    try {
      await JustAudioBackground.init(
        androidNotificationChannelId: 'com.example.media_player.audio',
        androidNotificationChannelName: 'Media Player',
        androidNotificationOngoing: true,
      ).timeout(const Duration(seconds: 6));
      return true;
    } catch (error, stackTrace) {
      debugPrint('Background audio unavailable; app will continue: $error');
      debugPrintStack(stackTrace: stackTrace);
      return false;
    }
  }

  Future<bool> _initializeAds() async {
    try {
      await MobileAds.instance.initialize().timeout(const Duration(seconds: 6));
      return true;
    } catch (error, stackTrace) {
      debugPrint('Ads unavailable; app will continue without ads: $error');
      debugPrintStack(stackTrace: stackTrace);
      return false;
    }
  }

  Future<void> _initializeServices() async {
    final results = await Future.wait<bool>([
      _initializeAudioService(),
      _initializeAds(),
    ]);
    if (!mounted) return;
    setState(() {
      _adsEnabled = results[1];
      _ready = true;
    });
  }

  @override
  Widget build(BuildContext context) {
    if (_ready) return HomeScreen(adsEnabled: _adsEnabled);
    return const Scaffold(
      backgroundColor: Color(0xFFF7F7F8),
      body: Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.play_circle_fill, color: Color(0xFFE53935), size: 64),
            SizedBox(height: 16),
            Text('Media Player', style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold)),
            SizedBox(height: 16),
            CircularProgressIndicator(),
          ],
        ),
      ),
    );
  }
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
      home: const _StartupGate(),
    );
  }
}
