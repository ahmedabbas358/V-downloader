enum BillingChannel {
  appleStore('APPLE_STORE');

  const BillingChannel(this.wireName);
  final String wireName;
}

enum PlanTier {
  free('Free', 'مجاني'),
  plus('Plus', 'Plus'),
  pro('Pro', 'Pro');

  const PlanTier(this.labelEn, this.labelAr);
  final String labelEn;
  final String labelAr;
}

enum ProFeature {
  fullHd1080('FULL_HD_1080', PlanTier.plus),
  ultraHd4k('ULTRA_HD_4K', PlanTier.pro),
  smartPlaylistSync('SMART_PLAYLIST_SYNC', PlanTier.plus),
  unlimitedConcurrency('UNLIMITED_CONCURRENCY', PlanTier.plus),
  proSubtitleSuite('PRO_SUBTITLE_SUITE', PlanTier.plus),
  cinemaThemes('CINEMA_THEMES', PlanTier.pro),
  mediaTrimmer('MEDIA_TRIMMER', PlanTier.plus),
  customCommands('CUSTOM_COMMANDS', PlanTier.pro);

  const ProFeature(this.wireKey, this.minimumTier);
  final String wireKey;
  final PlanTier minimumTier;
}

enum QuotaResource {
  download,
  subtitle,
  playlistItem,
  mediaTrim,
}

class ProProductIds {
  ProProductIds._();

  static const String plusMonthly = 'vdownloader_plus_monthly';
  static const String plusYearly = 'vdownloader_plus_yearly';
  static const String proMonthly = 'vdownloader_pro_monthly';
  static const String proYearly = 'vdownloader_pro_yearly';

  static const List<String> allIds = [
    proYearly,
    plusYearly,
    proMonthly,
    plusMonthly,
  ];

  static PlanTier tierForProduct(String productId) {
    if (productId.contains('plus')) return PlanTier.plus;
    if (productId.contains('pro')) return PlanTier.pro;
    return PlanTier.free;
  }

  static bool isYearly(String productId) => productId.contains('yearly');
}

class TierLimits {
  const TierLimits({
    required this.maxVideoHeight,
    required this.dailyDownloadsLimit,
    required this.dailySubtitlesLimit,
    required this.dailyPlaylistItemsLimit,
    required this.dailyTrimsLimit,
    required this.maxConcurrentDownloads,
  });

  final int maxVideoHeight;
  final int dailyDownloadsLimit;
  final int dailySubtitlesLimit;
  final int dailyPlaylistItemsLimit;
  final int dailyTrimsLimit;
  final int maxConcurrentDownloads;

  static const TierLimits unrestricted = TierLimits(
    maxVideoHeight: 4320,
    dailyDownloadsLimit: 100000,
    dailySubtitlesLimit: 100000,
    dailyPlaylistItemsLimit: 100000,
    dailyTrimsLimit: 100000,
    maxConcurrentDownloads: 8,
  );
}

class RemoteTierLimitsConfig {
  const RemoteTierLimitsConfig({
    this.freeMaxVideoHeight = 720,
    this.freeDailyDownloads = 4,
    this.freeDailySubtitles = 3,
    this.freeDailyPlaylistItems = 5,
    this.freeDailyTrims = 1,
    this.freeMaxConcurrency = 1,
    this.plusMaxVideoHeight = 1080,
    this.plusDailyDownloads = 25,
    this.plusDailySubtitles = 20,
    this.plusDailyPlaylistItems = 50,
    this.plusDailyTrims = 10,
    this.plusMaxConcurrency = 3,
    this.proDailyDownloads = 150,
    this.proDailySubtitles = 150,
    this.proDailyPlaylistItems = 500,
    this.proDailyTrims = 100,
    this.proMaxConcurrency = 8,
  });

  final int freeMaxVideoHeight;
  final int freeDailyDownloads;
  final int freeDailySubtitles;
  final int freeDailyPlaylistItems;
  final int freeDailyTrims;
  final int freeMaxConcurrency;
  final int plusMaxVideoHeight;
  final int plusDailyDownloads;
  final int plusDailySubtitles;
  final int plusDailyPlaylistItems;
  final int plusDailyTrims;
  final int plusMaxConcurrency;
  final int proDailyDownloads;
  final int proDailySubtitles;
  final int proDailyPlaylistItems;
  final int proDailyTrims;
  final int proMaxConcurrency;

  TierLimits limitsForTier(PlanTier tier) {
    switch (tier) {
      case PlanTier.free:
        return TierLimits(
          maxVideoHeight: freeMaxVideoHeight.clamp(360, 720),
          dailyDownloadsLimit: freeDailyDownloads.clamp(1, 500),
          dailySubtitlesLimit: freeDailySubtitles.clamp(1, 500),
          dailyPlaylistItemsLimit: freeDailyPlaylistItems.clamp(1, 500),
          dailyTrimsLimit: freeDailyTrims.clamp(0, 100),
          maxConcurrentDownloads: freeMaxConcurrency.clamp(1, 2),
        );
      case PlanTier.plus:
        return TierLimits(
          maxVideoHeight: plusMaxVideoHeight.clamp(720, 1080),
          dailyDownloadsLimit: plusDailyDownloads.clamp(5, 1000),
          dailySubtitlesLimit: plusDailySubtitles.clamp(5, 1000),
          dailyPlaylistItemsLimit: plusDailyPlaylistItems.clamp(10, 2000),
          dailyTrimsLimit: plusDailyTrims.clamp(2, 500),
          maxConcurrentDownloads: plusMaxConcurrency.clamp(1, 5),
        );
      case PlanTier.pro:
        return TierLimits(
          maxVideoHeight: 4320,
          dailyDownloadsLimit: proDailyDownloads.clamp(50, 10000),
          dailySubtitlesLimit: proDailySubtitles.clamp(50, 10000),
          dailyPlaylistItemsLimit: proDailyPlaylistItems.clamp(100, 10000),
          dailyTrimsLimit: proDailyTrims.clamp(20, 5000),
          maxConcurrentDownloads: proMaxConcurrency.clamp(2, 10),
        );
    }
  }

  factory RemoteTierLimitsConfig.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const RemoteTierLimitsConfig();
    return RemoteTierLimitsConfig(
      freeMaxVideoHeight: (json['freeMaxVideoHeight'] as num?)?.toInt() ?? 720,
      freeDailyDownloads: (json['freeDailyDownloads'] as num?)?.toInt() ?? 4,
      freeDailySubtitles: (json['freeDailySubtitles'] as num?)?.toInt() ?? 3,
      freeDailyPlaylistItems: (json['freeDailyPlaylistItems'] as num?)?.toInt() ?? 5,
      freeDailyTrims: (json['freeDailyTrims'] as num?)?.toInt() ?? 1,
      freeMaxConcurrency: (json['freeMaxConcurrency'] as num?)?.toInt() ?? 1,
      plusMaxVideoHeight: (json['plusMaxVideoHeight'] as num?)?.toInt() ?? 1080,
      plusDailyDownloads: (json['plusDailyDownloads'] as num?)?.toInt() ?? 25,
      plusDailySubtitles: (json['plusDailySubtitles'] as num?)?.toInt() ?? 20,
      plusDailyPlaylistItems: (json['plusDailyPlaylistItems'] as num?)?.toInt() ?? 50,
      plusDailyTrims: (json['plusDailyTrims'] as num?)?.toInt() ?? 10,
      plusMaxConcurrency: (json['plusMaxConcurrency'] as num?)?.toInt() ?? 3,
      proDailyDownloads: (json['proDailyDownloads'] as num?)?.toInt() ?? 150,
      proDailySubtitles: (json['proDailySubtitles'] as num?)?.toInt() ?? 150,
      proDailyPlaylistItems: (json['proDailyPlaylistItems'] as num?)?.toInt() ?? 500,
      proDailyTrims: (json['proDailyTrims'] as num?)?.toInt() ?? 100,
      proMaxConcurrency: (json['proMaxConcurrency'] as num?)?.toInt() ?? 8,
    );
  }

  Map<String, dynamic> toJson() => {
        'freeMaxVideoHeight': freeMaxVideoHeight,
        'freeDailyDownloads': freeDailyDownloads,
        'freeDailySubtitles': freeDailySubtitles,
        'freeDailyPlaylistItems': freeDailyPlaylistItems,
        'freeDailyTrims': freeDailyTrims,
        'freeMaxConcurrency': freeMaxConcurrency,
        'plusMaxVideoHeight': plusMaxVideoHeight,
        'plusDailyDownloads': plusDailyDownloads,
        'plusDailySubtitles': plusDailySubtitles,
        'plusDailyPlaylistItems': plusDailyPlaylistItems,
        'plusDailyTrims': plusDailyTrims,
        'plusMaxConcurrency': plusMaxConcurrency,
        'proDailyDownloads': proDailyDownloads,
        'proDailySubtitles': proDailySubtitles,
        'proDailyPlaylistItems': proDailyPlaylistItems,
        'proDailyTrims': proDailyTrims,
        'proMaxConcurrency': proMaxConcurrency,
      };
}

class BillingProduct {
  const BillingProduct({
    required this.productId,
    required this.formattedPrice,
    required this.billingPeriodLabel,
    required this.hasFreeTrial,
    required this.trialLabel,
    required this.isBestValue,
    required this.isStoreBacked,
    required this.tier,
  });

  final String productId;
  final String formattedPrice;
  final String billingPeriodLabel;
  final bool hasFreeTrial;
  final String trialLabel;
  final bool isBestValue;
  final bool isStoreBacked;
  final PlanTier tier;
}

enum EntitlementSource {
  none,
  storeKit2ServerVerified,
  storeKit2Local,
  serverSubscriptionSync,
  adminVipGrant,
}

sealed class EntitlementState {
  const EntitlementState();
}

class EntitlementFree extends EntitlementState {
  const EntitlementFree();
}

class EntitlementVerificationPending extends EntitlementState {
  const EntitlementVerificationPending();
}

class EntitlementRevoked extends EntitlementState {
  const EntitlementRevoked(this.reason);
  final String reason;
}

class EntitlementPro extends EntitlementState {
  const EntitlementPro({
    required this.productId,
    required this.source,
    required this.isLifetime,
    required this.verifiedAtMs,
    this.expiresAtMs,
    this.isInOfflineGrace = false,
    this.orderIdMasked = '',
    this.allowedFeatures = const [],
    this.tier = PlanTier.pro,
  });

  final String productId;
  final EntitlementSource source;
  final bool isLifetime;
  final int verifiedAtMs;
  final int? expiresAtMs;
  final bool isInOfflineGrace;
  final String orderIdMasked;
  final List<String> allowedFeatures;
  final PlanTier tier;
}

class EntitlementRecord {
  const EntitlementRecord({
    required this.productId,
    required this.source,
    required this.isLifetime,
    required this.purchaseTokenHash,
    required this.orderIdMasked,
    required this.verifiedAtWallMs,
    required this.verifiedAtUptimeMs,
    this.expiresAtWallMs,
    required this.bundleId,
    this.allowedFeatures = const [],
  });

  final String productId;
  final EntitlementSource source;
  final bool isLifetime;
  final String purchaseTokenHash;
  final String orderIdMasked;
  final int verifiedAtWallMs;
  final int verifiedAtUptimeMs;
  final int? expiresAtWallMs;
  final String bundleId;
  final List<String> allowedFeatures;

  factory EntitlementRecord.fromJson(Map<String, dynamic> json) {
    return EntitlementRecord(
      productId: (json['productId'] ?? '').toString(),
      source: EntitlementSource.values.firstWhere(
        (e) => e.name == json['source'],
        orElse: () => EntitlementSource.none,
      ),
      isLifetime: json['isLifetime'] == true,
      purchaseTokenHash: (json['purchaseTokenHash'] ?? '').toString(),
      orderIdMasked: (json['orderIdMasked'] ?? '').toString(),
      verifiedAtWallMs: (json['verifiedAtWallMs'] as num?)?.toInt() ?? 0,
      verifiedAtUptimeMs: (json['verifiedAtUptimeMs'] as num?)?.toInt() ?? 0,
      expiresAtWallMs: (json['expiresAtWallMs'] as num?)?.toInt(),
      bundleId: (json['bundleId'] ?? '').toString(),
      allowedFeatures: (json['allowedFeatures'] as List?)?.map((e) => e.toString()).toList() ?? const [],
    );
  }

  Map<String, dynamic> toJson() => {
        'productId': productId,
        'source': source.name,
        'isLifetime': isLifetime,
        'purchaseTokenHash': purchaseTokenHash,
        'orderIdMasked': orderIdMasked,
        'verifiedAtWallMs': verifiedAtWallMs,
        'verifiedAtUptimeMs': verifiedAtUptimeMs,
        'expiresAtWallMs': expiresAtWallMs,
        'bundleId': bundleId,
        'allowedFeatures': allowedFeatures,
      };
}

class BillingErrorSanitizer {
  BillingErrorSanitizer._();

  static final RegExp _leakPattern = RegExp(
    r'https?://|vercel|neon|blob|etag|kv_state|service\s*account|googleapis|app\s*store\s*connect|http\s*[45]\d\d|exception|stack|socket',
    caseSensitive: false,
  );

  static String sanitizeUserMessage(String? raw, String fallback) {
    final clean = (raw ?? '').trim();
    if (clean.isEmpty || _leakPattern.hasMatch(clean) || clean.length > 140) {
      return fallback;
    }
    return clean;
  }
}

sealed class BillingNoticeEvent {
  const BillingNoticeEvent();
}

class BillingNoticeActivated extends BillingNoticeEvent {
  const BillingNoticeActivated({
    required this.productId,
    required this.tier,
    this.viaVipGrant = false,
  });
  final String productId;
  final PlanTier tier;
  final bool viaVipGrant;
}

class BillingNoticePending extends BillingNoticeEvent {
  const BillingNoticePending();
}

class BillingNoticeCanceled extends BillingNoticeEvent {
  const BillingNoticeCanceled();
}

class BillingNoticeUnavailable extends BillingNoticeEvent {
  const BillingNoticeUnavailable(this.message);
  final String message;
}

class BillingNoticeFailed extends BillingNoticeEvent {
  const BillingNoticeFailed(this.message);
  final String message;
}

class BillingNoticeRevoked extends BillingNoticeEvent {
  const BillingNoticeRevoked(this.reason);
  final String reason;
}
