import 'package:flutter/material.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/ambient_lighting.dart';
import '../../../core/theme/glass_widgets.dart';
import 'about_troubleshooting_page.dart';
import 'appearance_page.dart';
import 'format_settings_page.dart';
import 'network_cookies_page.dart';
import 'templates_page.dart';

class SettingsPage extends StatelessWidget {
  const SettingsPage({super.key, required this.onOpenPlans});
  final VoidCallback onOpenPlans;

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('settings'))),
      body: AnimatedBuilder(
        animation: Listenable.merge([prefs, entitlements]),
        builder: (ctx, _) {
          return ListView(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 110),
            children: [
              if (entitlements.showProUpgradeUi) ...[
                AmbientGlowBox(
                  enabled: prefs.ambientLighting,
                  intensity: prefs.ambientIntensity,
                  imageUrl: '',
                  child: CinematicGlass(
                    glassEnabled: prefs.glassEffects,
                    padding: const EdgeInsets.all(16),
                    child: ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: CircleAvatar(
                        radius: 24,
                        backgroundColor: scheme.primaryContainer,
                        child: Icon(Icons.workspace_premium_rounded, color: scheme.onPrimaryContainer),
                      ),
                      title: Text(
                        entitlements.isProActive
                            ? '${s.t('pro_title')} · ${s.isArabic ? entitlements.currentTier.labelAr : entitlements.currentTier.labelEn}'
                            : s.t('pro_title'),
                        style: const TextStyle(fontWeight: FontWeight.bold),
                      ),
                      subtitle: Text(s.t('pro_settings_banner_desc')),
                      trailing: const Icon(Icons.chevron_right_rounded),
                      onTap: onOpenPlans,
                    ),
                  ),
                ),
                const SizedBox(height: 14),
              ],
              _SettingsTile(
                icon: Icons.palette_outlined,
                title: s.t('look_and_feel'),
                subtitle: '${s.t('cinema_theme_preset')} · ${s.t('ambient_lighting')}',
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => AppearancePreferencesPage(onOpenPlans: onOpenPlans)),
                ),
              ),
              _SettingsTile(
                icon: Icons.settings_applications_outlined,
                title: s.t('general_settings'),
                subtitle: 'On My iPhone › V-Media Pro',
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const GeneralDirectoryPage()),
                ),
              ),
              _SettingsTile(
                icon: Icons.video_settings_outlined,
                title: s.t('format'),
                subtitle: prefs.extractAudio ? 'Audio · ${prefs.audioFormatIndex == 1 ? "MP3" : "M4A"}' : 'Resolution preset #${prefs.videoResolution}',
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => FormatSettingsPage(onOpenPlans: onOpenPlans)),
                ),
              ),
              _SettingsTile(
                icon: Icons.subtitles_outlined,
                title: s.t('subtitle_prefs'),
                subtitle: prefs.subtitleLanguage,
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const SubtitleSettingsPage()),
                ),
              ),
              _SettingsTile(
                icon: Icons.wifi_protected_setup_rounded,
                title: s.t('network_cookies'),
                subtitle: s.t('cookie_profiles'),
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const NetworkCookiesPage()),
                ),
              ),
              _SettingsTile(
                icon: Icons.terminal_rounded,
                title: s.t('templates_title'),
                subtitle: 'yt-dlp / FFmpeg local templates',
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const TemplatesPage()),
                ),
              ),
              _SettingsTile(
                icon: Icons.language_rounded,
                title: s.t('language'),
                subtitle: switch (prefs.localeCode) {
                  'ar' => 'العربية',
                  'en' => 'English',
                  _ => s.t('follow_system'),
                },
                onTap: () async {
                  final next = await showDialog<String>(
                    context: ctx,
                    builder: (dCtx) => SimpleDialog(
                      title: Text(s.t('language')),
                      children: [
                        SimpleDialogOption(onPressed: () => Navigator.pop(dCtx, ''), child: Text(s.t('follow_system'))),
                        SimpleDialogOption(onPressed: () => Navigator.pop(dCtx, 'ar'), child: const Text('العربية')),
                        SimpleDialogOption(onPressed: () => Navigator.pop(dCtx, 'en'), child: const Text('English')),
                      ],
                    ),
                  );
                  if (next != null) await prefs.setLocaleCode(next);
                },
              ),
              _SettingsTile(
                icon: Icons.info_outline_rounded,
                title: s.t('about'),
                subtitle: 'V-Media Pro iOS · v3.6.81',
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const AboutPage()),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class _SettingsTile extends StatelessWidget {
  const _SettingsTile({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Card(
      margin: const EdgeInsets.only(bottom: 8),
      child: ListTile(
        leading: Icon(icon, color: scheme.primary),
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w600)),
        subtitle: Text(subtitle, maxLines: 1, overflow: TextOverflow.ellipsis),
        trailing: const Icon(Icons.chevron_right_rounded),
        onTap: onTap,
      ),
    );
  }
}
