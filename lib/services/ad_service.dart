import 'package:flutter/material.dart';
import 'package:flutter/foundation.dart';
import 'package:google_mobile_ads/google_mobile_ads.dart';

/// AdMob integration. Test ad unit IDs are used until the publisher supplies
/// their own production IDs through --dart-define / GitHub Actions secrets.
class AdService {
  AdService._();
  static final AdService instance = AdService._();

  static const String _testBanner = 'ca-app-pub-3940256099942544/6300978111';
  static const String _testInterstitial = 'ca-app-pub-3940256099942544/1033173712';
  static const String _testRewarded = 'ca-app-pub-3940256099942544/5224354917';

  static const String bannerId = String.fromEnvironment('ADMOB_BANNER_ID', defaultValue: _testBanner);
  static const String interstitialId = String.fromEnvironment('ADMOB_INTERSTITIAL_ID', defaultValue: _testInterstitial);
  static const String rewardedId = String.fromEnvironment('ADMOB_REWARDED_ID', defaultValue: _testRewarded);

  bool _initialized = false;
  InterstitialAd? _interstitial;
  RewardedAd? _rewarded;

  Future<void> initialize() async {
    if (_initialized || kIsWeb) return;
    try {
      await MobileAds.instance.initialize();
      _initialized = true;
      loadInterstitial();
      loadRewarded();
    } catch (error) {
      debugPrint('AdMob initialization failed: $error');
    }
  }

  void loadInterstitial() {
    if (!_initialized) return;
    InterstitialAd.load(
      adUnitId: interstitialId,
      request: const AdRequest(),
      adLoadCallback: InterstitialAdLoadCallback(
        onAdLoaded: (ad) => _interstitial = ad,
        onAdFailedToLoad: (error) {
          _interstitial = null;
          debugPrint('Interstitial failed: $error');
        },
      ),
    );
  }

  /// Call only at a natural break, never during active playback.
  void showInterstitial() {
    final ad = _interstitial;
    if (ad == null) {
      loadInterstitial();
      return;
    }
    _interstitial = null;
    ad.fullScreenContentCallback = FullScreenContentCallback(
      onAdDismissedFullScreenContent: (ad) {
        ad.dispose();
        loadInterstitial();
      },
      onAdFailedToShowFullScreenContent: (ad, error) {
        ad.dispose();
        loadInterstitial();
      },
    );
    ad.show();
  }

  void loadRewarded() {
    if (!_initialized) return;
    RewardedAd.load(
      adUnitId: rewardedId,
      request: const AdRequest(),
      rewardedAdLoadCallback: RewardedAdLoadCallback(
        onAdLoaded: (ad) => _rewarded = ad,
        onAdFailedToLoad: (error) {
          _rewarded = null;
          debugPrint('Rewarded ad failed: $error');
        },
      ),
    );
  }

  /// Reward is granted only by Google's earned-reward callback.
  void showRewarded({required void Function(RewardItem reward) onReward}) {
    final ad = _rewarded;
    if (ad == null) {
      loadRewarded();
      return;
    }
    _rewarded = null;
    ad.fullScreenContentCallback = FullScreenContentCallback(
      onAdDismissedFullScreenContent: (ad) {
        ad.dispose();
        loadRewarded();
      },
      onAdFailedToShowFullScreenContent: (ad, error) {
        ad.dispose();
        loadRewarded();
      },
    );
    ad.show(onUserEarnedReward: (_, reward) => onReward(reward));
  }

  void dispose() {
    _interstitial?.dispose();
    _rewarded?.dispose();
    _interstitial = null;
    _rewarded = null;
  }
}

class AdMobBanner extends StatefulWidget {
  const AdMobBanner({super.key});
  @override
  State<AdMobBanner> createState() => _AdMobBannerState();
}

class _AdMobBannerState extends State<AdMobBanner> {
  BannerAd? _banner;
  bool _loaded = false;

  @override
  void initState() {
    super.initState();
    _createBanner();
  }

  void _createBanner() {
    final banner = BannerAd(
      adUnitId: AdService.bannerId,
      request: const AdRequest(),
      size: AdSize.banner,
      listener: BannerAdListener(
        onAdLoaded: (ad) {
          if (!mounted) {
            ad.dispose();
            return;
          }
          setState(() => _loaded = true);
        },
        onAdFailedToLoad: (ad, error) {
          ad.dispose();
          debugPrint('Banner ad failed: $error');
        },
      ),
    );
    _banner = banner;
    banner.load();
  }

  @override
  void dispose() {
    _banner?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final banner = _banner;
    if (!_loaded || banner == null) return const SizedBox.shrink();
    return SafeArea(
      top: false,
      child: SizedBox(
        width: banner.size.width.toDouble(),
        height: banner.size.height.toDouble(),
        child: AdWidget(ad: banner),
      ),
    );
  }
}
