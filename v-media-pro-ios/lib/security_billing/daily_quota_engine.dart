import 'pro_models.dart';

class DailyQuotaSnapshot {
  const DailyQuotaSnapshot({
    this.dayKey = '',
    this.downloadsUsed = 0,
    this.subtitlesUsed = 0,
    this.playlistItemsUsed = 0,
    this.trimsUsed = 0,
    this.lastUpdatedWallMs = 0,
    this.lastUpdatedUptimeMs = 0,
  });

  final String dayKey;
  final int downloadsUsed;
  final int subtitlesUsed;
  final int playlistItemsUsed;
  final int trimsUsed;
  final int lastUpdatedWallMs;
  final int lastUpdatedUptimeMs;

  factory DailyQuotaSnapshot.fromJson(Map<String, dynamic> json) => DailyQuotaSnapshot(
        dayKey: (json['dayKey'] ?? '').toString(),
        downloadsUsed: (json['downloadsUsed'] as num?)?.toInt() ?? 0,
        subtitlesUsed: (json['subtitlesUsed'] as num?)?.toInt() ?? 0,
        playlistItemsUsed: (json['playlistItemsUsed'] as num?)?.toInt() ?? 0,
        trimsUsed: (json['trimsUsed'] as num?)?.toInt() ?? 0,
        lastUpdatedWallMs: (json['lastUpdatedWallMs'] as num?)?.toInt() ?? 0,
        lastUpdatedUptimeMs: (json['lastUpdatedUptimeMs'] as num?)?.toInt() ?? 0,
      );

  Map<String, dynamic> toJson() => {
        'dayKey': dayKey,
        'downloadsUsed': downloadsUsed,
        'subtitlesUsed': subtitlesUsed,
        'playlistItemsUsed': playlistItemsUsed,
        'trimsUsed': trimsUsed,
        'lastUpdatedWallMs': lastUpdatedWallMs,
        'lastUpdatedUptimeMs': lastUpdatedUptimeMs,
      };
}

sealed class QuotaDecision {
  const QuotaDecision();
}

class QuotaAllowed extends QuotaDecision {
  const QuotaAllowed({required this.usedAfter, required this.limit});
  final int usedAfter;
  final int limit;
}

class QuotaExceeded extends QuotaDecision {
  const QuotaExceeded({
    required this.resource,
    required this.used,
    required this.limit,
    required this.tier,
  });
  final QuotaResource resource;
  final int used;
  final int limit;
  final PlanTier tier;
}

class DailyQuotaEngine {
  DailyQuotaEngine._();

  static String formatDayKey(int epochMs) {
    final dt = DateTime.fromMillisecondsSinceEpoch(epochMs, isUtc: true);
    return '${dt.year}-${dt.month.toString().padLeft(2, '0')}-${dt.day.toString().padLeft(2, '0')}';
  }

  static DailyQuotaSnapshot rollDayIfValid({
    required DailyQuotaSnapshot? snapshot,
    required int nowWallMs,
    required int nowUptimeMs,
  }) {
    final today = formatDayKey(nowWallMs);
    if (snapshot == null || snapshot.dayKey.isEmpty) {
      return DailyQuotaSnapshot(
        dayKey: today,
        lastUpdatedWallMs: nowWallMs,
        lastUpdatedUptimeMs: nowUptimeMs,
      );
    }
    if (nowWallMs + 120000 < snapshot.lastUpdatedWallMs) {
      return DailyQuotaSnapshot(
        dayKey: snapshot.dayKey,
        downloadsUsed: snapshot.downloadsUsed,
        subtitlesUsed: snapshot.subtitlesUsed,
        playlistItemsUsed: snapshot.playlistItemsUsed,
        trimsUsed: snapshot.trimsUsed,
        lastUpdatedWallMs: snapshot.lastUpdatedWallMs,
        lastUpdatedUptimeMs: nowUptimeMs,
      );
    }
    if (snapshot.dayKey != today) {
      return DailyQuotaSnapshot(
        dayKey: today,
        lastUpdatedWallMs: nowWallMs,
        lastUpdatedUptimeMs: nowUptimeMs,
      );
    }
    return snapshot;
  }

  static ({QuotaDecision decision, DailyQuotaSnapshot updated}) evaluateAndConsume({
    required DailyQuotaSnapshot? snapshot,
    required QuotaResource resource,
    required int amount,
    required TierLimits limits,
    required PlanTier tier,
    required int nowWallMs,
    required int nowUptimeMs,
    bool consume = true,
  }) {
    final rolled = rollDayIfValid(
      snapshot: snapshot,
      nowWallMs: nowWallMs,
      nowUptimeMs: nowUptimeMs,
    );
    final limit = switch (resource) {
      QuotaResource.download => limits.dailyDownloadsLimit,
      QuotaResource.subtitle => limits.dailySubtitlesLimit,
      QuotaResource.playlistItem => limits.dailyPlaylistItemsLimit,
      QuotaResource.mediaTrim => limits.dailyTrimsLimit,
    };
    final used = switch (resource) {
      QuotaResource.download => rolled.downloadsUsed,
      QuotaResource.subtitle => rolled.subtitlesUsed,
      QuotaResource.playlistItem => rolled.playlistItemsUsed,
      QuotaResource.mediaTrim => rolled.trimsUsed,
    };

    if (used + amount > limit) {
      return (
        decision: QuotaExceeded(resource: resource, used: used, limit: limit, tier: tier),
        updated: rolled,
      );
    }
    final nextUsed = used + amount;
    if (!consume) {
      return (decision: QuotaAllowed(usedAfter: nextUsed, limit: limit), updated: rolled);
    }
    final updated = DailyQuotaSnapshot(
      dayKey: rolled.dayKey,
      downloadsUsed: resource == QuotaResource.download ? nextUsed : rolled.downloadsUsed,
      subtitlesUsed: resource == QuotaResource.subtitle ? nextUsed : rolled.subtitlesUsed,
      playlistItemsUsed: resource == QuotaResource.playlistItem ? nextUsed : rolled.playlistItemsUsed,
      trimsUsed: resource == QuotaResource.mediaTrim ? nextUsed : rolled.trimsUsed,
      lastUpdatedWallMs: nowWallMs,
      lastUpdatedUptimeMs: nowUptimeMs,
    );
    return (decision: QuotaAllowed(usedAfter: nextUsed, limit: limit), updated: updated);
  }
}
