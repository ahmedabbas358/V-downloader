import 'package:flutter/material.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/ambient_lighting.dart';
import '../../../core/theme/cinema_themes.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../security_billing/pro_models.dart';
import '../../components/pro_gate_dialogs.dart';

class AppearancePreferencesPage extends StatelessWidget {
  const AppearancePreferencesPage({super.key, required this.onOpenPlans});
  final VoidCallback onOpenPlans;

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('look_and_feel'))),
      body: AnimatedBuilder(
        animation: prefs,
        builder: (ctx, _) {
          final cinemaLocked = !entitlements.hasAccess(ProFeature.cinemaThemes);
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              // Live Cinema Glass & Ambient Glow Preview Card
              AmbientGlowBox(
                enabled: prefs.ambientLighting,
                intensity: prefs.ambientIntensity * 1.2,
                imageUrl: '',
                child: CinematicGlass(
                  glassEnabled: prefs.glassEffects,
                  padding: const EdgeInsets.all(14),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          for (final c in [scheme.primary, scheme.secondary, scheme.tertiary])
                            Container(
                              width: 10,
                              height: 10,
                              margin: const EdgeInsets.only(right: 6),
                              decoration: BoxDecoration(color: c, shape: BoxShape.circle),
                            ),
                          Text(
                            prefs.isYouTubeTheme
                                ? s.t('youtube_theme_title')
                                : s.t('cinema_theme_preset'),
                            style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12),
                          ),
                          const Spacer(),
                          Icon(Icons.blur_on_rounded, size: 18, color: prefs.glassEffects ? scheme.primary : scheme.outline),
                          const SizedBox(width: 6),
                          Icon(Icons.auto_awesome_rounded, size: 18, color: prefs.ambientLighting ? scheme.tertiary : scheme.outline),
                        ],
                      ),
                      const SizedBox(height: 12),
                      Text(s.t('sample_video_title'), style: const TextStyle(fontWeight: FontWeight.bold)),
                      Text(s.t('sample_video_creator'), style: Theme.of(ctx).textTheme.bodySmall),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 16),

              // 6 Curated Cinema Theme Presets + Adaptive + YouTube OLED
              Text(s.t('cinema_theme_preset'), style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary)),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  for (final (presetId, labelKey) in [
                    (CinemaThemePresetId.adaptive, 'theme_preset_adaptive'),
                    (CinemaThemePresetId.midnightCinema, 'theme_preset_midnight_cinema'),
                    (CinemaThemePresetId.emeraldFrost, 'theme_preset_emerald_frost'),
                    (CinemaThemePresetId.crimsonStudio, 'theme_preset_crimson_studio'),
                    (CinemaThemePresetId.amethystAurora, 'theme_preset_amethyst_aurora'),
                    (CinemaThemePresetId.sunsetAmber, 'theme_preset_sunset_amber'),
                    (CinemaThemePresetId.oceanicAbyss, 'theme_preset_oceanic_abyss'),
                  ])
                    ChoiceChip(
                      label: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          if (cinemaLocked && presetId > 0)
                            const Padding(
                              padding: EdgeInsets.only(right: 4),
                              child: Icon(Icons.lock_outline, size: 14),
                            ),
                          Text(s.t(labelKey)),
                        ],
                      ),
                      selected: !prefs.isYouTubeTheme && prefs.cinemaPreset == presetId,
                      onSelected: (_) async {
                        if (cinemaLocked && presetId > 0) {
                          await showProFeatureGateDialog(
                            context,
                            feature: ProFeature.cinemaThemes,
                            onOpenPlans: onOpenPlans,
                          );
                          return;
                        }
                        await prefs.setCinemaPreset(presetId);
                      },
                    ),
                ],
              ),
              const SizedBox(height: 14),

              // Palette Seed Swatches
              SizedBox(
                height: 46,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  itemCount: CinemaThemeBuilder.seedPalette.length,
                  separatorBuilder: (_, _) => const SizedBox(width: 10),
                  itemBuilder: (_, idx) {
                    final color = CinemaThemeBuilder.seedPalette[idx];
                    final sel = !prefs.isYouTubeTheme &&
                        prefs.cinemaPreset == CinemaThemePresetId.adaptive &&
                        prefs.seedColorIndex == idx;
                    return InkWell(
                      borderRadius: BorderRadius.circular(99),
                      onTap: () => prefs.setSeedColorIndex(idx),
                      child: CircleAvatar(
                        backgroundColor: color,
                        radius: 20,
                        child: sel ? const Icon(Icons.check, color: Colors.white, size: 18) : null,
                      ),
                    );
                  },
                ),
              ),
              const SizedBox(height: 12),

              SwitchListTile(
                title: Text(s.t('youtube_theme_title')),
                subtitle: Text(s.t('youtube_theme_desc')),
                value: prefs.isYouTubeTheme,
                onChanged: (v) => prefs.setYouTubeTheme(v),
              ),
              SwitchListTile(
                title: Text(s.t('ambient_lighting')),
                subtitle: Text(s.t('ambient_lighting_desc')),
                value: prefs.ambientLighting,
                onChanged: (v) => prefs.setAmbientLighting(v),
              ),
              if (prefs.ambientLighting) ...[
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
                  child: SegmentedButton<double>(
                    segments: [
                      ButtonSegment(value: 0.65, label: Text(s.t('ambient_intensity_subtle'))),
                      ButtonSegment(value: 1.0, label: Text(s.t('ambient_intensity_balanced'))),
                      ButtonSegment(value: 1.4, label: Text(s.t('ambient_intensity_vivid'))),
                    ],
                    selected: {prefs.ambientIntensity},
                    onSelectionChanged: (sel) => prefs.setAmbientIntensity(sel.first),
                  ),
                ),
              ],
              SwitchListTile(
                title: Text(s.t('glass_effects')),
                subtitle: Text(s.t('glass_effects_desc')),
                value: prefs.glassEffects,
                onChanged: (v) => prefs.setGlassEffects(v),
              ),
              const Divider(),
              Text(s.t('dark_theme'), style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary)),
              RadioGroup<int>(
                groupValue: prefs.darkModeSetting,
                onChanged: (v) => prefs.setDarkMode(v ?? 0),
                child: Column(
                  children: [
                    RadioListTile<int>(
                      value: 0,
                      title: Text(s.t('follow_system')),
                    ),
                    RadioListTile<int>(
                      value: 1,
                      title: Text(s.t('on')),
                    ),
                    RadioListTile<int>(
                      value: 2,
                      title: Text(s.t('off')),
                    ),
                  ],
                ),
              ),
              SwitchListTile(
                title: Text(s.t('high_contrast')),
                subtitle: Text(s.t('high_contrast_desc')),
                value: prefs.isHighContrast,
                onChanged: (v) => prefs.setHighContrast(v),
              ),
              const Divider(),
              Text(s.t('language'), style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary)),
              RadioGroup<String>(
                groupValue: prefs.localeCode,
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
            ],
          );
        },
      ),
    );
  }
}
