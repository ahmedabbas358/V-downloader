import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../core/l10n/app_strings.dart';
import '../../security_billing/daily_quota_engine.dart';
import '../../security_billing/pro_models.dart';

Future<void> showProFeatureGateDialog(
  BuildContext context, {
  required ProFeature feature,
  required VoidCallback onOpenPlans,
}) async {
  final s = AppStrings.of(context);
  final descKey = switch (feature) {
    ProFeature.customCommands => 'pro_gate_tasks_desc',
    ProFeature.cinemaThemes => 'pro_gate_cinema_desc',
    ProFeature.smartPlaylistSync => 'pro_gate_sync_desc',
    _ => 'pro_gate_trim_desc',
  };
  await showDialog<void>(
    context: context,
    builder: (ctx) => AlertDialog(
      icon: Icon(Icons.workspace_premium_rounded, color: Theme.of(ctx).colorScheme.primary, size: 32),
      title: Text(s.t('pro_gate_dialog_title')),
      content: Text(s.t(descKey)),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('cancel'))),
        FilledButton(
          onPressed: () {
            Navigator.pop(ctx);
            onOpenPlans();
          },
          child: Text(s.t('pro_gate_cta_upgrade')),
        ),
      ],
    ),
  );
}

Future<void> showQuotaExceededDialog(
  BuildContext context, {
  required QuotaExceeded exceeded,
  required VoidCallback onOpenPlans,
}) async {
  final s = AppStrings.of(context);
  await showDialog<void>(
    context: context,
    builder: (ctx) => AlertDialog(
      icon: Icon(Icons.speed_rounded, color: Theme.of(ctx).colorScheme.tertiary, size: 32),
      title: Text(s.t('pro_daily_usage_title')),
      content: Text(s.t('pro_daily_quota_exceeded', [exceeded.used, exceeded.limit])),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('close'))),
        FilledButton(
          onPressed: () {
            Navigator.pop(ctx);
            onOpenPlans();
          },
          child: Text(s.t('pro_gate_cta_upgrade')),
        ),
      ],
    ),
  );
}

Future<void> showBillingNoticeDialog(
  BuildContext context, {
  required BillingNoticeEvent notice,
  required String supportDeviceId,
  required VoidCallback onDismiss,
  required VoidCallback onOpenPlans,
}) async {
  final s = AppStrings.of(context);
  String title;
  String body;
  IconData icon;
  bool allowRetry = false;

  switch (notice) {
    case BillingNoticeActivated(:final productId, :final tier):
      title = s.t('billing_notice_activated_title');
      final isYearly = ProProductIds.isYearly(productId);
      final tierLabel = s.isArabic ? tier.labelAr : tier.labelEn;
      final cycleLabel = isYearly ? s.t('pro_cycle_annual') : s.t('pro_cycle_monthly');
      body = s.t('billing_notice_activated_body', [tierLabel, cycleLabel]);
      icon = Icons.verified_rounded;
    case BillingNoticePending():
      title = s.t('billing_notice_pending_title');
      body = s.t('billing_notice_pending_body');
      icon = Icons.hourglass_top_rounded;
    case BillingNoticeCanceled():
      title = s.t('billing_notice_canceled_title');
      body = s.t('billing_notice_canceled_body');
      icon = Icons.info_outline_rounded;
    case BillingNoticeUnavailable(:final message):
      title = s.t('billing_notice_unavailable_title');
      body = BillingErrorSanitizer.sanitizeUserMessage(message, s.t('pro_verification_failed_safe'));
      icon = Icons.pause_circle_outline_rounded;
    case BillingNoticeFailed(:final message):
      title = s.t('billing_notice_failed_title');
      body = BillingErrorSanitizer.sanitizeUserMessage(message, s.t('pro_verification_failed_safe'));
      icon = Icons.error_outline_rounded;
      allowRetry = true;
    case BillingNoticeRevoked(:final reason):
      title = s.t('billing_notice_revoked_title');
      body = BillingErrorSanitizer.sanitizeUserMessage(reason, s.t('pro_subscription_inactive_safe'));
      icon = Icons.block_rounded;
  }

  await showDialog<void>(
    context: context,
    barrierDismissible: true,
    builder: (ctx) => AlertDialog(
      icon: Icon(icon, color: Theme.of(ctx).colorScheme.primary, size: 32),
      title: Text(title),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(body, textAlign: TextAlign.center),
          const SizedBox(height: 10),
          InkWell(
            borderRadius: BorderRadius.circular(20),
            onTap: () {
              Clipboard.setData(ClipboardData(text: supportDeviceId));
              ScaffoldMessenger.of(ctx).showSnackBar(
                SnackBar(content: Text(s.t('support_device_id_copied'))),
              );
            },
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              decoration: BoxDecoration(
                color: Theme.of(ctx).colorScheme.surfaceContainerHighest,
                borderRadius: BorderRadius.circular(20),
              ),
              child: Text(
                '${s.t('support_device_id')}: $supportDeviceId',
                style: Theme.of(ctx).textTheme.labelSmall,
              ),
            ),
          ),
        ],
      ),
      actions: [
        if (allowRetry)
          TextButton(
            onPressed: () {
              Navigator.pop(ctx);
              onDismiss();
              onOpenPlans();
            },
            child: Text(s.t('retry')),
          ),
        FilledButton(
          onPressed: () {
            Navigator.pop(ctx);
            onDismiss();
          },
          child: Text(s.t('ok')),
        ),
      ],
    ),
  );
}
