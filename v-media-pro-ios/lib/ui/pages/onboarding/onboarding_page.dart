import 'package:flutter/material.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/ambient_lighting.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../engine/models/media_models.dart';

class OnboardingPage extends StatefulWidget {
  const OnboardingPage({super.key, required this.onFinished});
  final VoidCallback onFinished;

  @override
  State<OnboardingPage> createState() => _OnboardingPageState();
}

class _OnboardingPageState extends State<OnboardingPage> {
  final _controller = PageController();
  int _page = 0;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final prefs = AppServicesScope.of(context).prefs;
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      backgroundColor: Colors.transparent,
      body: CinematicAmbientBackdrop(
        enabled: prefs.ambientLighting,
        intensityScale: prefs.ambientIntensity,
        isHighContrast: prefs.isHighContrast,
        child: SafeArea(
          child: Column(
            children: [
              Expanded(
                child: PageView(
                  controller: _controller,
                  onPageChanged: (idx) => setState(() => _page = idx),
                  children: [
                    _StepLanguage(prefs: prefs, s: s),
                    _StepTour(s: s),
                    _StepEnginePrefs(prefs: prefs, s: s),
                    _StepReady(
                      s: s,
                      onFinish: () async {
                        await prefs.setOnboardingCompleted();
                        widget.onFinished();
                      },
                    ),
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(24, 8, 24, 20),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    if (_page > 0)
                      TextButton.icon(
                        onPressed: () => _controller.previousPage(
                          duration: const Duration(milliseconds: 280),
                          curve: Curves.easeOut,
                        ),
                        icon: const Icon(Icons.arrow_back_rounded, size: 18),
                        label: Text(s.t('back')),
                      )
                    else
                      const SizedBox(width: 72),
                    Row(
                      children: List.generate(4, (i) {
                        final active = i == _page;
                        return AnimatedContainer(
                          duration: const Duration(milliseconds: 220),
                          margin: const EdgeInsets.symmetric(horizontal: 4),
                          width: active ? 22 : 7,
                          height: 7,
                          decoration: BoxDecoration(
                            color: active ? scheme.primary : scheme.onSurface.withValues(alpha: 0.22),
                            borderRadius: BorderRadius.circular(99),
                          ),
                        );
                      }),
                    ),
                    if (_page < 3)
                      FilledButton.icon(
                        onPressed: () => _controller.nextPage(
                          duration: const Duration(milliseconds: 280),
                          curve: Curves.easeOut,
                        ),
                        icon: const Icon(Icons.arrow_forward_rounded, size: 18),
                        label: Text(s.t('next')),
                      )
                    else
                      const SizedBox(width: 72),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _StepLanguage extends StatelessWidget {
  const _StepLanguage({required this.prefs, required this.s});
  final dynamic prefs;
  final AppStrings s;

  @override
  Widget build(BuildContext context) {
    final current = prefs.localeCode as String;
    return Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(24),
            child: Image.asset('assets/images/brand_logo.png', width: 92, height: 92),
          ),
          const SizedBox(height: 18),
          Text(
            s.t('onboarding_lang_title'),
            style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold),
            textAlign: TextAlign.center,
          ),
          const SizedBox(height: 8),
          Text(
            s.t('onboarding_lang_desc'),
            style: Theme.of(context).textTheme.bodyMedium,
            textAlign: TextAlign.center,
          ),
          const SizedBox(height: 22),
          CinematicGlass(
            padding: const EdgeInsets.all(8),
            child: RadioGroup<String>(
              groupValue: current,
              onChanged: (v) => prefs.setLocaleCode(v ?? ''),
              child: Column(
                children: [
                  RadioListTile<String>(
                    value: '',
                    title: Text(s.t('follow_system')),
                  ),
                  const RadioListTile<String>(
                    value: 'ar',
                    title: Text('العربية (RTL)'),
                  ),
                  const RadioListTile<String>(
                    value: 'en',
                    title: Text('English (LTR)'),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _StepTour extends StatelessWidget {
  const _StepTour({required this.s});
  final AppStrings s;

  @override
  Widget build(BuildContext context) {
    final features = [
      (Icons.high_quality_rounded, s.t('pro_feat_4k_title'), s.t('pro_feat_4k_desc')),
      (Icons.sync_rounded, s.t('pro_feat_sync_title'), s.t('pro_feat_sync_desc')),
      (Icons.subtitles_rounded, s.t('pro_feat_subs_title'), s.t('pro_feat_subs_desc')),
      (Icons.content_cut_rounded, s.t('pro_feat_tools_title'), s.t('pro_feat_tools_desc')),
    ];
    return ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const SizedBox(height: 16),
        Text(
          s.t('onboarding_tour_title'),
          style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold),
          textAlign: TextAlign.center,
        ),
        const SizedBox(height: 8),
        Text(
          s.t('onboarding_tour_desc'),
          style: Theme.of(context).textTheme.bodyMedium,
          textAlign: TextAlign.center,
        ),
        const SizedBox(height: 20),
        for (final (icon, title, desc) in features) ...[
          CinematicGlass(
            padding: const EdgeInsets.all(14),
            child: Row(
              children: [
                CircleAvatar(
                  backgroundColor: Theme.of(context).colorScheme.primaryContainer,
                  child: Icon(icon, color: Theme.of(context).colorScheme.onPrimaryContainer),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(title, style: Theme.of(context).textTheme.titleSmall?.copyWith(fontWeight: FontWeight.bold)),
                      const SizedBox(height: 2),
                      Text(desc, style: Theme.of(context).textTheme.bodySmall),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 10),
        ],
      ],
    );
  }
}

class _StepEnginePrefs extends StatelessWidget {
  const _StepEnginePrefs({required this.prefs, required this.s});
  final dynamic prefs;
  final AppStrings s;

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.all(24),
      children: [
        const SizedBox(height: 16),
        Text(
          s.t('onboarding_prefs_title'),
          style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold),
          textAlign: TextAlign.center,
        ),
        const SizedBox(height: 8),
        Text(
          s.t('onboarding_prefs_desc'),
          style: Theme.of(context).textTheme.bodyMedium,
          textAlign: TextAlign.center,
        ),
        const SizedBox(height: 20),
        CinematicGlass(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(s.t('video_quality'), style: Theme.of(context).textTheme.titleSmall?.copyWith(fontWeight: FontWeight.bold)),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  for (final preset in [
                    VideoResolutionPreset.uhd4k,
                    VideoResolutionPreset.fhd1080,
                    VideoResolutionPreset.hd720,
                    VideoResolutionPreset.sd480,
                  ])
                    ChoiceChip(
                      label: Text(preset.label),
                      selected: prefs.videoResolution == preset.indexCode,
                      onSelected: (_) => prefs.setVideoResolution(preset.indexCode),
                    ),
                ],
              ),
              const Divider(height: 24),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(s.t('subtitles_toggle')),
                value: prefs.downloadSubtitle as bool,
                onChanged: (v) => prefs.setDownloadSubtitle(v),
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(s.t('ambient_lighting')),
                value: prefs.ambientLighting as bool,
                onChanged: (v) => prefs.setAmbientLighting(v),
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(s.t('glass_effects')),
                value: prefs.glassEffects as bool,
                onChanged: (v) => prefs.setGlassEffects(v),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _StepReady extends StatelessWidget {
  const _StepReady({required this.s, required this.onFinish});
  final AppStrings s;
  final VoidCallback onFinish;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          Icon(Icons.rocket_launch_rounded, size: 72, color: Theme.of(context).colorScheme.primary),
          const SizedBox(height: 20),
          Text(
            s.t('onboarding_ready_title'),
            style: Theme.of(context).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.bold),
            textAlign: TextAlign.center,
          ),
          const SizedBox(height: 10),
          Text(
            s.t('onboarding_ready_desc'),
            style: Theme.of(context).textTheme.bodyMedium,
            textAlign: TextAlign.center,
          ),
          const SizedBox(height: 24),
          OutlinedButton.icon(
            onPressed: () async {
              try {
                final plugin = FlutterLocalNotificationsPlugin();
                await plugin
                    .resolvePlatformSpecificImplementation<IOSFlutterLocalNotificationsPlugin>()
                    ?.requestPermissions(alert: true, badge: true, sound: true);
              } catch (_) {}
            },
            icon: const Icon(Icons.notifications_active_outlined),
            label: Text(s.t('enable_notifications')),
          ),
          const SizedBox(height: 14),
          SizedBox(
            width: double.infinity,
            height: 54,
            child: FilledButton(
              onPressed: onFinish,
              child: Text(s.t('start_using_app'), style: const TextStyle(fontWeight: FontWeight.bold)),
            ),
          ),
        ],
      ),
    );
  }
}
