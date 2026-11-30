import 'package:flutter/material.dart';
import 'package:google_mobile_ads/google_mobile_ads.dart';
import 'package:just_audio_background/just_audio_background.dart';
import 'screens/home_screen.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // A failure in an optional platform service must not prevent the player UI
  // from starting. Keep startup resilient and report the failure in logcat.
  try {
    await JustAudioBackground.init(
      androidNotificationChannelId: 'com.example.media_player.audio',
      androidNotificationChannelName: 'Media Player',
      androidNotificationOngoing: true,
    );
  } catch (error, stackTrace) {
    debugPrint('Background audio initialization failed: $error');
    debugPrintStack(stackTrace: stackTrace);
  }

  try {
    await MobileAds.instance.initialize();
  } catch (error, stackTrace) {
    debugPrint('AdMob initialization failed: $error');
    debugPrintStack(stackTrace: stackTrace);
  }

  runApp(const MediaPlayerApp());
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
      home: const HomeScreen(),
    );
  }
}
