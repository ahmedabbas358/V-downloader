import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/ambient_lighting.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/format_utils.dart';
import '../../../security_billing/pro_models.dart';

class ProUpgradePage extends StatefulWidget {
  const ProUpgradePage({super.key});

  @override
  State<ProUpgradePage> createState() => _ProUpgradePageState();
}

class _ProUpgradePageState extends State<ProUpgradePage> with WidgetsBindingObserver {
  bool _isAnnual = true;
  String _selectedProductId = ProProductIds.proYearly;
  bool _isBusy = false;
  bool _isSyncing = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && mounted) {
      AppServicesScope.of(context).entitlements.syncRemoteControl();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;
    final glassEnabled = services.prefs.glassEffects;

    return Scaffold(
      backgroundColor: Colors.transparent,
      body: CinematicAmbientBackdrop(
        enabled: services.prefs.ambientLighting,
        intensityScale: services.prefs.ambientIntensity,
        isHighContrast: services.prefs.isHighContrast,
        child: AnimatedBuilder(
          animation: entitlements,
          builder: (ctx, _) {
            final state = entitlements.entitlementState;
            final tier = entitlements.currentTier;
            final limits = entitlements.remotePolicy.tierLimits.limitsForTier(tier);
            final quota = entitlements.quotaSnapshot;
            final isStoreClosed = !entitlements.isStoreBillingOpen;

            final cycleProducts = entitlements.products.where((p) {
              final yearly = ProProductIds.isYearly(p.productId);
              return _isAnnual ? yearly : !yearly;
            }).toList();
            final selectedProduct = cycleProducts
                    .where((p) => p.productId == _selectedProductId)
                    .firstOrNull ??
                cycleProducts.firstOrNull;

            return CustomScrollView(
              slivers: [
                SliverAppBar(
                  title: Text(s.t('pro_title'), style: const TextStyle(fontWeight: FontWeight.bold)),
                  actions: [
                    Padding(
                      padding: const EdgeInsets.only(right: 12),
                      child: Chip(
                        avatar: Icon(
                          state is EntitlementPro ? Icons.check_circle : Icons.workspace_premium_rounded,
                          size: 16,
                        ),
                        label: Text(
                          switch (state) {
                            EntitlementVerificationPending() => s.t('pro_status_pending'),
                            EntitlementPro() when tier == PlanTier.pro => s.t('pro_status_active'),
                            EntitlementPro() when tier == PlanTier.plus => s.t('pro_status_plus_active'),
                            _ => s.t('pro_status_free'),
                          },
                          style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12),
                        ),
                      ),
                    ),
                  ],
                ),
                SliverPadding(
                  padding: const EdgeInsets.all(16),
                  sliver: SliverList.list(
                    children: [
                      // Daily Quota Usage Card
                      CinematicGlass(
                        glassEnabled: glassEnabled,
                        padding: const EdgeInsets.all(16),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              children: [
                                Text(s.t('pro_daily_usage_title'),
                                    style: const TextStyle(fontWeight: FontWeight.bold)),
                                Chip(label: Text('${limits.maxVideoHeight}p Max')),
                              ],
                            ),
                            const SizedBox(height: 10),
                            _QuotaBar(s.t('pro_quota_downloads'), quota.downloadsUsed, limits.dailyDownloadsLimit),
                            const SizedBox(height: 8),
                            _QuotaBar(s.t('pro_quota_subtitles'), quota.subtitlesUsed, limits.dailySubtitlesLimit),
                            const SizedBox(height: 8),
                            _QuotaBar(s.t('pro_quota_playlists'), quota.playlistItemsUsed, limits.dailyPlaylistItemsLimit),
                            const SizedBox(height: 8),
                            _QuotaBar(s.t('pro_quota_trims'), quota.trimsUsed, limits.dailyTrimsLimit),
                          ],
                        ),
                      ),
                      const SizedBox(height: 14),

                      // Active Subscription Management Card
                      CinematicGlass(
                        glassEnabled: glassEnabled,
                        padding: const EdgeInsets.all(16),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              children: [
                                Text(
                                  state is EntitlementPro
                                      ? '${s.t('pro_active_plan_badge')}: ${s.isArabic ? tier.labelAr : tier.labelEn}'
                                      : s.t('pro_status_free'),
                                  style: const TextStyle(fontWeight: FontWeight.bold),
                                ),
                                IconButton(
                                  onPressed: _isSyncing
                                      ? null
                                      : () async {
                                          setState(() => _isSyncing = true);
                                          await entitlements.syncRemoteControl();
                                          if (mounted) setState(() => _isSyncing = false);
                                        },
                                  icon: _isSyncing
                                      ? const SizedBox(
                                          width: 18,
                                          height: 18,
                                          child: CircularProgressIndicator(strokeWidth: 2),
                                        )
                                      : const Icon(Icons.refresh_rounded),
                                ),
                              ],
                            ),
                            if (state is EntitlementPro) ...[
                              Text(
                                switch (state.source) {
                                  EntitlementSource.storeKit2ServerVerified ||
                                  EntitlementSource.storeKit2Local =>
                                    s.t('pro_source_apple'),
                                  EntitlementSource.adminVipGrant => s.t('pro_source_vip'),
                                  _ => s.t('pro_source_server'),
                                },
                                style: Theme.of(context).textTheme.bodySmall,
                              ),
                              if (state.expiresAtMs != null)
                                Padding(
                                  padding: const EdgeInsets.only(top: 4),
                                  child: Text(
                                    s.t('pro_expires_on', [FormatUtils.formatDateShort(state.expiresAtMs!)]),
                                    style: Theme.of(context).textTheme.bodySmall,
                                  ),
                                ),
                              const SizedBox(height: 10),
                              OutlinedButton(
                                onPressed: () => entitlements.manageSubscriptions(),
                                child: Text(s.t('pro_manage_subscription')),
                              ),
                            ],
                          ],
                        ),
                      ),
                      const SizedBox(height: 14),

                      // Annual / Monthly Cycle Selector
                      SegmentedButton<bool>(
                        segments: [
                          ButtonSegment(value: true, label: Text(s.t('pro_cycle_annual'))),
                          ButtonSegment(value: false, label: Text(s.t('pro_cycle_monthly'))),
                        ],
                        selected: {_isAnnual},
                        onSelectionChanged: (sel) {
                          final annual = sel.first;
                          setState(() {
                            _isAnnual = annual;
                            _selectedProductId =
                                annual ? ProProductIds.proYearly : ProProductIds.proMonthly;
                          });
                        },
                      ),
                      const SizedBox(height: 12),

                      ...cycleProducts.map((prod) {
                        final isSelected = prod.productId == selectedProduct?.productId;
                        return Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: Card(
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(18),
                              side: BorderSide(
                                width: isSelected ? 2 : 1,
                                color: isSelected
                                    ? scheme.primary
                                    : scheme.outlineVariant.withValues(alpha: 0.4),
                              ),
                            ),
                            child: ListTile(
                              onTap: () => setState(() => _selectedProductId = prod.productId),
                              leading: Icon(
                                prod.tier == PlanTier.pro
                                    ? Icons.workspace_premium_rounded
                                    : Icons.hd_rounded,
                                color: isSelected ? scheme.primary : null,
                              ),
                              title: Text(
                                '${s.isArabic ? prod.tier.labelAr : prod.tier.labelEn} · ${prod.formattedPrice}${prod.billingPeriodLabel}',
                                style: const TextStyle(fontWeight: FontWeight.bold),
                              ),
                              subtitle: Text(
                                prod.tier == PlanTier.pro
                                    ? '2160p 4K · 8x Queue · All Cinema Themes & Tools'
                                    : '1080p Full HD · Smart Sync · Subtitles & Trimmer',
                              ),
                              trailing: prod.hasFreeTrial
                                  ? Chip(label: Text('${prod.trialLabel} Free'))
                                  : null,
                            ),
                          ),
                        );
                      }),

                      if (isStoreClosed) ...[
                        CinematicGlass(
                          glassEnabled: glassEnabled,
                          padding: const EdgeInsets.all(12),
                          child: Text(
                            s.t('pro_billing_paused_notice'),
                            textAlign: TextAlign.center,
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ),
                        const SizedBox(height: 10),
                      ],

                      // Pure StoreKit 2 Purchase CTA + Restore Purchases (App Store Compliant ONLY!)
                      SizedBox(
                        height: 52,
                        child: FilledButton.icon(
                          onPressed: (_isBusy || isStoreClosed || selectedProduct == null)
                              ? null
                              : () async {
                                  setState(() => _isBusy = true);
                                  await entitlements.purchaseProduct(selectedProduct.productId);
                                  if (mounted) setState(() => _isBusy = false);
                                },
                          icon: const Icon(Icons.workspace_premium_rounded),
                          label: Text(
                            s.t('pro_cta_upgrade', [
                              '${selectedProduct?.formattedPrice ?? ""}${selectedProduct?.billingPeriodLabel ?? ""}',
                            ]),
                            style: const TextStyle(fontWeight: FontWeight.bold),
                          ),
                        ),
                      ),
                      const SizedBox(height: 10),
                      OutlinedButton.icon(
                        onPressed: _isBusy
                            ? null
                            : () async {
                                final messenger = ScaffoldMessenger.of(ctx);
                                setState(() => _isBusy = true);
                                final ok = await entitlements.restorePurchases();
                                if (mounted) {
                                  setState(() => _isBusy = false);
                                  messenger.showSnackBar(
                                    SnackBar(
                                      content: Text(s.t(ok ? 'pro_restore_success' : 'pro_restore_none')),
                                    ),
                                  );
                                }
                              },
                        icon: const Icon(Icons.restore_rounded),
                        label: Text(s.t('pro_restore_purchases')),
                      ),
                      const SizedBox(height: 18),

                      // Pro Benefits Matrix
                      CinematicGlass(
                        glassEnabled: glassEnabled,
                        padding: const EdgeInsets.all(16),
                        child: Column(
                          children: [
                            for (final (icon, tKey, dKey) in [
                              (Icons.high_quality_outlined, 'pro_feat_4k_title', 'pro_feat_4k_desc'),
                              (Icons.sync_rounded, 'pro_feat_sync_title', 'pro_feat_sync_desc'),
                              (Icons.subtitles_outlined, 'pro_feat_subs_title', 'pro_feat_subs_desc'),
                              (Icons.auto_awesome_outlined, 'pro_feat_cinema_title', 'pro_feat_cinema_desc'),
                              (Icons.content_cut_rounded, 'pro_feat_tools_title', 'pro_feat_tools_desc'),
                            ])
                              ListTile(
                                contentPadding: EdgeInsets.zero,
                                leading: CircleAvatar(
                                  backgroundColor: scheme.primaryContainer,
                                  child: Icon(icon, color: scheme.onPrimaryContainer),
                                ),
                                title: Text(s.t(tKey), style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 13.5)),
                                subtitle: Text(s.t(dKey), style: const TextStyle(fontSize: 12)),
                              ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 16),

                      // Hardware Security & Support ID Footer
                      Center(
                        child: Column(
                          children: [
                            Text(
                              s.t('pro_security_badge'),
                              textAlign: TextAlign.center,
                              style: Theme.of(context).textTheme.labelSmall,
                            ),
                            const SizedBox(height: 8),
                            ActionChip(
                              avatar: const Icon(Icons.shield_outlined, size: 16),
                              label: Text('${s.t('support_device_id')}: ${entitlements.supportDeviceId}'),
                              onPressed: () {
                                Clipboard.setData(ClipboardData(text: entitlements.supportDeviceId));
                                ScaffoldMessenger.of(context).showSnackBar(
                                  SnackBar(content: Text(s.t('support_device_id_copied'))),
                                );
                              },
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 24),
                    ],
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _QuotaBar extends StatelessWidget {
  const _QuotaBar(this.label, this.used, this.limit);
  final String label;
  final int used;
  final int limit;

  @override
  Widget build(BuildContext context) {
    final safe = limit < 1 ? 1 : limit;
    final val = (used / safe).clamp(0.0, 1.0);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(label, style: Theme.of(context).textTheme.labelMedium),
            Text('$used / $limit', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12)),
          ],
        ),
        const SizedBox(height: 4),
        LinearProgressIndicator(value: val, borderRadius: BorderRadius.circular(99)),
      ],
    );
  }
}
