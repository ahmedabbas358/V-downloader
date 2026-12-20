import 'pro_models.dart';

sealed class ClockValidationStatus {
  const ClockValidationStatus();
}

class ClockValid extends ClockValidationStatus {
  const ClockValid({required this.inOfflineGrace});
  final bool inOfflineGrace;
}

class ClockTampered extends ClockValidationStatus {
  const ClockTampered(this.reason);
  final String reason;
}

class ClockExpired extends ClockValidationStatus {
  const ClockExpired();
}

class ClockGraceExpired extends ClockValidationStatus {
  const ClockGraceExpired();
}

/// Anti-clock-tamper + offline grace evaluator matching Android `ClockGuard.kt`.
class ClockGuard {
  ClockGuard._();

  static const int maxBackwardsClockToleranceMs = 5 * 60 * 1000;

  static ClockValidationStatus evaluate({
    required EntitlementRecord record,
    required int nowWallMs,
    required int nowUptimeMs,
    required int offlineGraceMs,
  }) {
    if (nowWallMs + maxBackwardsClockToleranceMs < record.verifiedAtWallMs) {
      return const ClockTampered('Device clock moved backwards');
    }

    if (!record.isLifetime) {
      final exp = record.expiresAtWallMs;
      if (exp == null || nowWallMs > exp) {
        return const ClockExpired();
      }
      if (nowUptimeMs >= record.verifiedAtUptimeMs && record.verifiedAtUptimeMs > 0) {
        final elapsedSinceVerify = nowUptimeMs - record.verifiedAtUptimeMs;
        final monotonicWall = record.verifiedAtWallMs + elapsedSinceVerify;
        if (monotonicWall > exp) {
          return const ClockExpired();
        }
      }
    }

    final sinceVerifyWall = (nowWallMs - record.verifiedAtWallMs).clamp(0, 1 << 50);
    if (sinceVerifyWall > offlineGraceMs) {
      return const ClockGraceExpired();
    }
    return ClockValid(inOfflineGrace: sinceVerifyWall > 12 * 60 * 60 * 1000);
  }
}
