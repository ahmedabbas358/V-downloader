import 'dart:io';
import 'package:flutter/material.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/format_utils.dart';
import '../../../engine/models/media_models.dart';
import '../../../engine/storage_repository.dart';
import '../../../security_billing/pro_models.dart';
import '../../components/pro_gate_dialogs.dart';

class FormatSettingsPage extends StatelessWidget {
  const FormatSettingsPage({super.key, required this.onOpenPlans});
  final VoidCallback onOpenPlans;

  static const _resOptions = <(int idx, int height, String label)>[
    (1, 2160, '2160p (4K UHD)'),
    (2, 1440, '1440p (2K QHD)'),
    (3, 1080, '1080p (Full HD)'),
    (4, 720, '720p (HD Default)'),
    (5, 480, '480p (SD)'),
    (6, 360, '360p (Compact)'),
  ];

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('format'))),
      body: AnimatedBuilder(
        animation: prefs,
        builder: (ctx, _) {
          final maxCap = entitlements.activeMaxVideoHeight();
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Text(
                s.t('video_quality'),
                style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary),
              ),
              const SizedBox(height: 8),
              ..._resOptions.map((opt) {
                final (idx, height, label) = opt;
                final locked = maxCap <= 4320 && height > maxCap;
                return Card(
                  child: ListTile(
                    selected: prefs.videoResolution == idx,
                    leading: Icon(
                      locked
                          ? Icons.lock_outline_rounded
                          : (prefs.videoResolution == idx
                              ? Icons.radio_button_checked
                              : Icons.radio_button_off),
                    ),
                    title: Text(label, style: const TextStyle(fontWeight: FontWeight.w600)),
                    trailing: locked ? const Chip(label: Text('PRO')) : null,
                    onTap: () {
                      if (locked) {
                        showProFeatureGateDialog(
                          ctx,
                          feature: ProFeature.ultraHd4k,
                          onOpenPlans: onOpenPlans,
                        );
                        return;
                      }
                      prefs.setVideoResolution(idx);
                    },
                  ),
                );
              }),
              const Divider(height: 28),
              SwitchListTile(
                title: Text(s.t('extract_audio')),
                subtitle: Text(s.t('extract_audio_summary')),
                value: prefs.extractAudio,
                onChanged: prefs.setExtractAudio,
              ),
              const SizedBox(height: 8),
              Text(
                s.t('audio_format'),
                style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary),
              ),
              const SizedBox(height: 8),
              SegmentedButton<int>(
                segments: const [
                  ButtonSegment(value: 0, label: Text('M4A (Native AAC)')),
                  ButtonSegment(value: 1, label: Text('MP3 (320k Studio)')),
                ],
                selected: {prefs.audioFormatIndex.clamp(0, 1)},
                onSelectionChanged: (sel) => prefs.setAudioFormatIndex(sel.first),
              ),
              const Divider(height: 28),
              SwitchListTile(
                title: Text(s.t('auto_save_photos')),
                subtitle: const Text('Camera Roll / Photo Library integration'),
                value: prefs.saveToPhotos,
                onChanged: prefs.setSaveToPhotos,
              ),
            ],
          );
        },
      ),
    );
  }
}

class SubtitleSettingsPage extends StatefulWidget {
  const SubtitleSettingsPage({super.key});

  @override
  State<SubtitleSettingsPage> createState() => _SubtitleSettingsPageState();
}

class _SubtitleSettingsPageState extends State<SubtitleSettingsPage> {
  late final TextEditingController _langCtrl;

  @override
  void initState() {
    super.initState();
    _langCtrl = TextEditingController();
  }

  @override
  void dispose() {
    _langCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('subtitle_prefs'))),
      body: AnimatedBuilder(
        animation: prefs,
        builder: (ctx, _) {
          if (_langCtrl.text != prefs.subtitleLanguage) {
            _langCtrl.text = prefs.subtitleLanguage;
          }
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              SwitchListTile(
                title: Text(s.t('subtitles_toggle')),
                value: prefs.downloadSubtitle,
                onChanged: prefs.setDownloadSubtitle,
              ),
              SwitchListTile(
                title: Text(s.t('auto_subtitles')),
                value: prefs.autoSubtitle,
                onChanged: prefs.setAutoSubtitle,
              ),
              SwitchListTile(
                title: Text(s.t('auto_translate_subs')),
                value: prefs.autoTranslatedSubtitles,
                onChanged: prefs.setAutoTranslatedSubtitles,
              ),
              SwitchListTile(
                title: Text(s.t('embed_subtitles')),
                value: prefs.embedSubtitle,
                onChanged: prefs.setEmbedSubtitle,
              ),
              SwitchListTile(
                title: Text(s.isArabic ? 'الاحتفاظ بملفات الترجمة منفصلة' : 'Keep standalone subtitle files'),
                value: prefs.keepSubtitleFiles,
                onChanged: prefs.setKeepSubtitleFiles,
              ),
              const SizedBox(height: 12),
              Text(
                s.t('subtitle_format'),
                style: Theme.of(ctx).textTheme.labelLarge?.copyWith(color: scheme.primary),
              ),
              const SizedBox(height: 8),
              SegmentedButton<int>(
                segments: [
                  for (var i = 0; i < SubtitleTargetFormat.values.length; i++)
                    ButtonSegment(
                      value: i,
                      label: Text(SubtitleTargetFormat.values[i].ext.toUpperCase()),
                    ),
                ],
                selected: {prefs.subtitleFormatIndex.clamp(0, SubtitleTargetFormat.values.length - 1)},
                onSelectionChanged: (sel) => prefs.setSubtitleFormatIndex(sel.first),
              ),
              const SizedBox(height: 16),
              TextField(
                controller: _langCtrl,
                decoration: InputDecoration(
                  labelText: s.t('subtitle_langs'),
                  suffixIcon: IconButton(
                    icon: const Icon(Icons.check_rounded),
                    onPressed: () {
                      prefs.setSubtitleLanguage(_langCtrl.text.trim());
                      ScaffoldMessenger.of(ctx).showSnackBar(
                        SnackBar(content: Text(s.t('save'))),
                      );
                    },
                  ),
                ),
                onSubmitted: (v) => prefs.setSubtitleLanguage(v.trim()),
              ),
            ],
          );
        },
      ),
    );
  }
}

class GeneralDirectoryPage extends StatefulWidget {
  const GeneralDirectoryPage({super.key});

  @override
  State<GeneralDirectoryPage> createState() => _GeneralDirectoryPageState();
}

class _GeneralDirectoryPageState extends State<GeneralDirectoryPage> {
  String _docsPath = '';
  int _usedBytes = 0;
  int _itemCount = 0;

  @override
  void initState() {
    super.initState();
    _scanStorage();
  }

  Future<void> _scanStorage() async {
    try {
      final docs = await getApplicationDocumentsDirectory();
      final mediaDir = Directory(p.join(docs.path, 'Downloads'));
      var total = 0;
      var files = 0;
      if (await mediaDir.exists()) {
        await for (final entity in mediaDir.list(recursive: true, followLinks: false)) {
          if (entity is File) {
            files++;
            total += await entity.length();
          }
        }
      }
      if (!mounted) return;
      setState(() {
        _docsPath = mediaDir.path;
        _usedBytes = total;
        _itemCount = files;
      });
    } catch (_) {}
  }

  Future<void> _clearTempCache() async {
    try {
      final tmp = await getTemporaryDirectory();
      if (await tmp.exists()) {
        await for (final entity in tmp.list(followLinks: false)) {
          await entity.delete(recursive: true);
        }
      }
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(AppStrings.of(context).t('clear'))),
      );
      await _scanStorage();
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('general_settings'))),
      body: AnimatedBuilder(
        animation: prefs,
        builder: (ctx, _) {
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              CinematicGlass(
                glassEnabled: prefs.glassEffects,
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(Icons.folder_shared_outlined, color: scheme.primary),
                        const SizedBox(width: 8),
                        Text(
                          s.isArabic ? 'تطبيق الملفات على آيفون (Files App)' : 'iOS Files App Directory',
                          style: const TextStyle(fontWeight: FontWeight.bold),
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Text(
                      _docsPath.isEmpty ? 'On My iPhone › V-Media Pro' : _docsPath,
                      style: Theme.of(ctx).textTheme.bodySmall,
                    ),
                    const SizedBox(height: 8),
                    Text(
                      '$_itemCount files · ${FormatUtils.formatBytes(_usedBytes)}',
                      style: Theme.of(ctx).textTheme.labelMedium?.copyWith(color: scheme.primary),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),
              SwitchListTile(
                title: Text(s.t('smart_clipboard')),
                value: prefs.smartClipboard,
                onChanged: prefs.setSmartClipboard,
              ),
              SwitchListTile(
                title: Text(s.t('playlist_numbering')),
                value: prefs.playlistNumbering,
                onChanged: prefs.setPlaylistNumbering,
              ),
              const Divider(height: 24),
              ListTile(
                leading: const Icon(Icons.cleaning_services_outlined),
                title: Text(s.isArabic ? 'تنظيف الملفات المؤقتة' : 'Clear Temporary Cache'),
                onTap: _clearTempCache,
              ),
              ListTile(
                leading: const Icon(Icons.upload_file_outlined),
                title: Text(s.t('export_backup')),
                onTap: () async {
                  final messenger = ScaffoldMessenger.of(ctx);
                  final json = await StorageRepository.instance.exportLibraryJson();
                  if (!mounted) return;
                  messenger.showSnackBar(
                    SnackBar(content: Text('${s.t('backup_exported')} (${json.length} chars)')),
                  );
                },
              ),
            ],
          );
        },
      ),
    );
  }
}
