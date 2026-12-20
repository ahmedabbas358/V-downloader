import 'package:flutter/material.dart';
import '../core/l10n/app_strings.dart';
import '../core/theme/ambient_lighting.dart';
import '../core/theme/glass_widgets.dart';
import '../security_billing/pro_models.dart';
import '../ui/components/pro_gate_dialogs.dart';
import '../ui/pages/hub/social_hub_page.dart';
import '../ui/pages/library/library_page.dart';
import '../ui/pages/onboarding/onboarding_page.dart';
import '../ui/pages/pro/pro_upgrade_page.dart';
import '../ui/pages/queue/queue_page.dart';
import '../ui/pages/settings/appearance_page.dart';
import '../ui/pages/settings/settings_page.dart';
import '../ui/pages/tasks/task_list_page.dart';
import 'app_scope.dart';

class AppShell extends StatefulWidget {
  const AppShell({super.key});

  @override
  State<AppShell> createState() => _AppShellState();
}

class _AppShellState extends State<AppShell> with WidgetsBindingObserver {
  final GlobalKey<ScaffoldState> _scaffoldKey = GlobalKey<ScaffoldState>();
  int _tabIndex = 0;
  BillingNoticeEvent? _displayedNotice;
  bool _shownVersionDialog = false;
  late AppServices _services;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _services = AppServicesScope.of(context);
    _services.entitlements.removeListener(_onEntitlementChanged);
    _services.entitlements.addListener(_onEntitlementChanged);
  }

  @override
  void dispose() {
    _services.entitlements.removeListener(_onEntitlementChanged);
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && mounted) {
      _services.entitlements.syncRemoteControl();
    }
  }

  void _onEntitlementChanged() {
    if (!mounted) return;
    final entitlements = AppServicesScope.of(context).entitlements;
    final notice = entitlements.billingNotice;
    if (notice != null && notice != _displayedNotice) {
      _displayedNotice = notice;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted) return;
        showBillingNoticeDialog(
          context,
          notice: notice,
          supportDeviceId: entitlements.supportDeviceId,
          onDismiss: () {
            _displayedNotice = null;
            entitlements.consumeBillingNotice();
          },
          onOpenPlans: _openProUpgrade,
        );
      });
    }

    final policy = entitlements.remotePolicy;
    if (!_shownVersionDialog && policy.minRequiredVersionCode > entitlements.appVersionCode) {
      _shownVersionDialog = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted) return;
        final s = AppStrings.of(context);
        showDialog<void>(
          context: context,
          builder: (ctx) => AlertDialog(
            icon: const Icon(Icons.system_update_rounded, size: 32),
            title: Text(s.t('pro_update_required_title')),
            content: Text(s.t('pro_update_required_body')),
            actions: [
              FilledButton(
                onPressed: () => Navigator.pop(ctx),
                child: Text(s.t('ok')),
              ),
            ],
          ),
        );
      });
    }
  }

  void _openMenu() => _scaffoldKey.currentState?.openDrawer();

  void _openProUpgrade() {
    Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => const ProUpgradePage()),
    );
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final downloadMgr = services.downloadManager;
    final commandEngine = services.commandEngine;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return AnimatedBuilder(
      animation: Listenable.merge([prefs, entitlements, downloadMgr, commandEngine]),
      builder: (ctx, _) {
        if (!prefs.onboardingCompleted) {
          return OnboardingPage(onFinished: () => prefs.setOnboardingCompleted());
        }

        final policy = entitlements.remotePolicy;
        final isMaintenance = policy.maintenanceMode;
        final maintenanceMsg = s.isArabic
            ? (policy.maintenanceMessageAr.isNotEmpty
                ? policy.maintenanceMessageAr
                : s.t('pro_maintenance_banner_default'))
            : (policy.maintenanceMessageEn.isNotEmpty
                ? policy.maintenanceMessageEn
                : s.t('pro_maintenance_banner_default'));

        final tasksLocked = !entitlements.hasAccess(ProFeature.customCommands);

        return Scaffold(
          key: _scaffoldKey,
          backgroundColor: Colors.transparent,
          extendBody: true,
          drawer: _AppNavigationDrawer(
            selectedIndex: _tabIndex,
            onSelectTab: (idx) {
              Navigator.pop(ctx);
              setState(() => _tabIndex = idx);
            },
            onOpenAppearance: () {
              Navigator.pop(ctx);
              Navigator.of(ctx).push(
                MaterialPageRoute<void>(
                  builder: (_) => AppearancePreferencesPage(onOpenPlans: _openProUpgrade),
                ),
              );
            },
            onOpenPlans: () {
              Navigator.pop(ctx);
              _openProUpgrade();
            },
          ),
          body: CinematicAmbientBackdrop(
            enabled: prefs.ambientLighting,
            intensityScale: prefs.ambientIntensity,
            isHighContrast: prefs.isHighContrast,
            child: Column(
              children: [
                if (isMaintenance)
                  SafeArea(
                    bottom: false,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(14, 8, 14, 0),
                      child: CinematicGlass(
                        glassEnabled: prefs.glassEffects,
                        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                        child: Row(
                          children: [
                            Icon(Icons.engineering_rounded, color: scheme.tertiary, size: 20),
                            const SizedBox(width: 10),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    s.t('pro_maintenance_title'),
                                    style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12),
                                  ),
                                  Text(maintenanceMsg, style: const TextStyle(fontSize: 11)),
                                ],
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                Expanded(
                  child: IndexedStack(
                    index: _tabIndex,
                    children: [
                      QueuePage(onMenuOpen: _openMenu, onOpenPlans: _openProUpgrade),
                      SocialHubPage(onMenuOpen: _openMenu, onOpenPlans: _openProUpgrade),
                      LibraryPage(onMenuOpen: _openMenu, onOpenPlans: _openProUpgrade),
                      TaskListPage(onMenuOpen: _openMenu, onOpenPlans: _openProUpgrade),
                      SettingsPage(onOpenPlans: _openProUpgrade),
                    ],
                  ),
                ),
              ],
            ),
          ),
          bottomNavigationBar: GlassBottomNavigationBar(
            selectedIndex: _tabIndex,
            onSelectIndex: (idx) => setState(() => _tabIndex = idx),
            glassEnabled: prefs.glassEffects,
            activeDownloadCount: downloadMgr.activeCount,
            runningTaskCount: commandEngine.runningCount,
            isTasksLocked: tasksLocked,
          ),
        );
      },
    );
  }
}

class _AppNavigationDrawer extends StatelessWidget {
  const _AppNavigationDrawer({
    required this.selectedIndex,
    required this.onSelectTab,
    required this.onOpenAppearance,
    required this.onOpenPlans,
  });

  final int selectedIndex;
  final ValueChanged<int> onSelectTab;
  final VoidCallback onOpenAppearance;
  final VoidCallback onOpenPlans;

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return NavigationDrawer(
      selectedIndex: selectedIndex,
      onDestinationSelected: onSelectTab,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 12),
          child: Row(
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(14),
                child: Image.asset('assets/images/brand_logo.png', width: 46, height: 46),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      s.appName,
                      style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    Text(
                      'v3.6.81 · ${s.isArabic ? entitlements.currentTier.labelAr : entitlements.currentTier.labelEn}',
                      style: Theme.of(context).textTheme.labelSmall?.copyWith(color: scheme.primary),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        const Divider(indent: 20, endIndent: 20),
        NavigationDrawerDestination(
          icon: const Icon(Icons.download_for_offline_outlined),
          selectedIcon: const Icon(Icons.download_for_offline_rounded),
          label: Text(s.navQueue),
        ),
        NavigationDrawerDestination(
          icon: const Icon(Icons.explore_outlined),
          selectedIcon: const Icon(Icons.explore_rounded),
          label: Text(s.navHub),
        ),
        NavigationDrawerDestination(
          icon: const Icon(Icons.video_library_outlined),
          selectedIcon: const Icon(Icons.video_library_rounded),
          label: Text(s.navLibrary),
        ),
        NavigationDrawerDestination(
          icon: const Icon(Icons.terminal_outlined),
          selectedIcon: const Icon(Icons.terminal_rounded),
          label: Text(s.navTasks),
        ),
        NavigationDrawerDestination(
          icon: const Icon(Icons.settings_outlined),
          selectedIcon: const Icon(Icons.settings_rounded),
          label: Text(s.navSettings),
        ),
        const Divider(indent: 20, endIndent: 20),
        ListTile(
          contentPadding: const EdgeInsets.symmetric(horizontal: 24),
          leading: const Icon(Icons.palette_outlined),
          title: Text(s.t('look_and_feel')),
          onTap: onOpenAppearance,
        ),
        ListTile(
          contentPadding: const EdgeInsets.symmetric(horizontal: 24),
          leading: const Icon(Icons.language_rounded),
          title: Text(s.t('language')),
          trailing: Text(
            prefs.localeCode.isEmpty ? 'AUTO' : prefs.localeCode.toUpperCase(),
            style: TextStyle(color: scheme.primary, fontWeight: FontWeight.bold, fontSize: 12),
          ),
          onTap: () {
            final next = switch (prefs.localeCode) {
              '' => 'ar',
              'ar' => 'en',
              _ => '',
            };
            prefs.setLocaleCode(next);
          },
        ),
        if (entitlements.showProUpgradeUi)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
            child: FilledButton.tonalIcon(
              onPressed: onOpenPlans,
              icon: const Icon(Icons.workspace_premium_rounded),
              label: Text(s.t('pro_title')),
            ),
          ),
      ],
    );
  }
}
