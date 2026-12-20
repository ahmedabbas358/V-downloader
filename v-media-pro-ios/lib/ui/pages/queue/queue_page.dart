import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:share_plus/share_plus.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/format_utils.dart';
import '../../../core/utils/url_normalizer.dart';
import '../../../engine/download_manager.dart';
import '../../../engine/subtitle_engine.dart';
import '../../../security_billing/daily_quota_engine.dart';
import '../../../security_billing/pro_models.dart';
import '../../components/media_trimmer_sheet.dart';
import '../../components/pro_gate_dialogs.dart';
import '../player/media_player_page.dart';
import 'download_config_sheet.dart';

enum QueueFilter { all, downloading, finished, video, audio, subtitle, canceled }

class QueuePage extends StatefulWidget {
  const QueuePage({
    super.key,
    required this.onMenuOpen,
    required this.onOpenPlans,
  });

  final VoidCallback onMenuOpen;
  final VoidCallback onOpenPlans;

  @override
  State<QueuePage> createState() => _QueuePageState();
}

class _QueuePageState extends State<QueuePage> with WidgetsBindingObserver {
  QueueFilter _filter = QueueFilter.all;
  bool _showSearch = false;
  final _searchCtrl = TextEditingController();
  String? _clipboardUrl;
  String? _lastDismissedClipboardUrl;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => _inspectClipboard());
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _inspectClipboard();
    }
  }

  Future<void> _inspectClipboard() async {
    if (!mounted) return;
    try {
      final services = AppServicesScope.of(context);
      if (!services.prefs.smartClipboard) return;
      final clip = await Clipboard.getData(Clipboard.kTextPlain);
      final url = SocialMediaUrlNormalizer.extractFirstUrl(clip?.text ?? '');
      if (!mounted || url == null || url == _lastDismissedClipboardUrl) return;
      setState(() => _clipboardUrl = url);
    } catch (_) {}
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _searchCtrl.dispose();
    super.dispose();
  }

  bool _matchesFilter(DownloadTaskEntry t) {
    final q = _searchCtrl.text.trim().toLowerCase();
    if (q.isNotEmpty &&
        !t.title.toLowerCase().contains(q) &&
        !t.uploader.toLowerCase().contains(q) &&
        !t.url.toLowerCase().contains(q)) {
      return false;
    }
    return switch (_filter) {
      QueueFilter.all => true,
      QueueFilter.downloading =>
        t.status == QueueTaskStatus.idle ||
            t.status == QueueTaskStatus.fetchingInfo ||
            t.status == QueueTaskStatus.ready ||
            t.status == QueueTaskStatus.running ||
            t.status == QueueTaskStatus.paused,
      QueueFilter.finished => t.status == QueueTaskStatus.completed,
      QueueFilter.video => !t.isSubtitleOnly && !t.preferences.extractAudio,
      QueueFilter.audio => !t.isSubtitleOnly && t.preferences.extractAudio,
      QueueFilter.subtitle => t.isSubtitleOnly || t.subtitleFilePaths.isNotEmpty,
      QueueFilter.canceled =>
        t.status == QueueTaskStatus.canceled || t.status == QueueTaskStatus.error,
    };
  }

  Future<void> _showSmartPlaylistSyncDialog(BuildContext context) async {
    final services = AppServicesScope.of(context);
    final s = AppStrings.of(context);
    if (!services.entitlements.hasAccess(ProFeature.smartPlaylistSync)) {
      await showProFeatureGateDialog(
        context,
        feature: ProFeature.smartPlaylistSync,
        onOpenPlans: widget.onOpenPlans,
      );
      return;
    }

    final urlCtrl = TextEditingController();
    var busy = false;
    String? feedback;

    await showDialog<void>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setState) => AlertDialog(
          icon: const Icon(Icons.sync_rounded),
          title: Text(s.t('playlist_sync')),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(s.t('playlist_sync_desc'), style: Theme.of(ctx).textTheme.bodySmall),
              const SizedBox(height: 12),
              TextField(
                controller: urlCtrl,
                decoration: InputDecoration(
                  hintText: 'https://www.youtube.com/playlist?list=...',
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                ),
              ),
              if (feedback != null) ...[
                const SizedBox(height: 8),
                Text(feedback!, style: const TextStyle(fontSize: 12)),
              ],
            ],
          ),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('cancel'))),
            FilledButton(
              onPressed: busy
                  ? null
                  : () async {
                      final url = SocialMediaUrlNormalizer.extractFirstUrl(urlCtrl.text);
                      if (url == null) return;
                      setState(() => busy = true);
                      try {
                        final res = await services.downloadManager.syncPlaylistSmart(
                          url,
                          preferences: services.prefs.buildDownloadPreferences(),
                        );
                        if (!ctx.mounted) return;
                        if (res.decision is QuotaExceeded) {
                          Navigator.pop(ctx);
                          await showQuotaExceededDialog(
                            context,
                            exceeded: res.decision as QuotaExceeded,
                            onOpenPlans: widget.onOpenPlans,
                          );
                          return;
                        }
                        Navigator.pop(ctx);
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text('Synced playlist: queued ${res.added} missing of ${res.total}'),
                          ),
                        );
                      } catch (e) {
                        setState(() {
                          busy = false;
                          feedback = e.toString();
                        });
                      }
                    },
              child: busy
                  ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                  : Text(s.t('sync_now')),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final s = AppStrings.of(context);
    final dm = services.downloadManager;
    final glassEnabled = services.prefs.glassEffects;
    final bottomNavSpace = MediaQuery.viewPaddingOf(context).bottom + 94;

    return Scaffold(
      backgroundColor: Colors.transparent,
      appBar: AppBar(
        leading: IconButton(
          icon: const Icon(Icons.menu_rounded),
          onPressed: widget.onMenuOpen,
        ),
        title: _showSearch
            ? TextField(
                controller: _searchCtrl,
                autofocus: true,
                onChanged: (_) => setState(() {}),
                decoration: InputDecoration(
                  hintText: s.t('search'),
                  border: InputBorder.none,
                ),
              )
            : Text(s.t('download_queue'), style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 19)),
        actions: [
          IconButton(
            icon: const Icon(Icons.sync_rounded),
            tooltip: s.t('playlist_sync'),
            onPressed: () => _showSmartPlaylistSyncDialog(context),
          ),
          IconButton(
            icon: Icon(_showSearch ? Icons.close_rounded : Icons.search_rounded),
            onPressed: () {
              setState(() {
                _showSearch = !_showSearch;
                if (!_showSearch) _searchCtrl.clear();
              });
            },
          ),
        ],
      ),
      floatingActionButton: Padding(
        padding: EdgeInsets.only(bottom: bottomNavSpace - 18),
        child: FloatingActionButton(
          onPressed: () => showDownloadConfigureSheet(
            context,
            onOpenPlans: widget.onOpenPlans,
          ),
          child: const Icon(Icons.add_rounded),
        ),
      ),
      body: AnimatedBuilder(
        animation: dm,
        builder: (context, _) {
          final allTasks = dm.tasks;
          final filtered = allTasks.where(_matchesFilter).toList();
          final active = allTasks
              .where(
                (t) =>
                    t.status == QueueTaskStatus.running ||
                    t.status == QueueTaskStatus.fetchingInfo,
              )
              .length;
          final queued = allTasks
              .where((t) => t.status == QueueTaskStatus.idle || t.status == QueueTaskStatus.paused)
              .length;

          return CustomScrollView(
            slivers: [
              // Horizontal filter bar
              SliverToBoxAdapter(
                child: SizedBox(
                  height: 46,
                  child: ListView(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                    children: [
                      for (final (f, label) in [
                        (QueueFilter.all, s.t('all')),
                        (QueueFilter.downloading, s.t('status_downloading')),
                        (QueueFilter.finished, s.t('status_completed')),
                        (QueueFilter.video, s.t('video')),
                        (QueueFilter.audio, s.t('audio')),
                        (QueueFilter.subtitle, s.t('subtitle')),
                        (QueueFilter.canceled, s.t('status_canceled')),
                      ])
                        Padding(
                          padding: const EdgeInsets.only(right: 8),
                          child: ChoiceChip(
                            label: Text(label),
                            selected: _filter == f,
                            onSelected: (_) => setState(() => _filter = f),
                          ),
                        ),
                    ],
                  ),
                ),
              ),

              // Smart Clipboard Banner
              if (_clipboardUrl != null)
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(14, 10, 14, 4),
                    child: CinematicGlass(
                      glassEnabled: glassEnabled,
                      padding: const EdgeInsets.all(12),
                      child: Row(
                        children: [
                          Icon(Icons.content_paste_rounded, color: Theme.of(context).colorScheme.primary),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(s.t('clipboard_detected_title'),
                                    style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12.5)),
                                Text(
                                  _clipboardUrl!,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: Theme.of(context).textTheme.bodySmall,
                                ),
                              ],
                            ),
                          ),
                          TextButton(
                            onPressed: () {
                              final url = _clipboardUrl!;
                              setState(() {
                                _lastDismissedClipboardUrl = url;
                                _clipboardUrl = null;
                              });
                              showDownloadConfigureSheet(
                                context,
                                initialUrl: url,
                                onOpenPlans: widget.onOpenPlans,
                              );
                            },
                            child: Text(s.t('configure')),
                          ),
                          FilledButton.tonal(
                            onPressed: () async {
                              final url = _clipboardUrl!;
                              setState(() {
                                _lastDismissedClipboardUrl = url;
                                _clipboardUrl = null;
                              });
                              final d = await dm.enqueueSingleUrl(
                                url,
                                preferences: services.prefs.buildDownloadPreferences(),
                              );
                              if (d is QuotaExceeded && context.mounted) {
                                await showQuotaExceededDialog(
                                  context,
                                  exceeded: d,
                                  onOpenPlans: widget.onOpenPlans,
                                );
                              }
                            },
                            child: Text(s.t('quick_download')),
                          ),
                          IconButton(
                            icon: const Icon(Icons.close, size: 18),
                            onPressed: () => setState(() {
                              _lastDismissedClipboardUrl = _clipboardUrl;
                              _clipboardUrl = null;
                            }),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),

              // Active summary + Pause/Resume bar
              if (allTasks.isNotEmpty)
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(14, 10, 14, 6),
                    child: CinematicGlass(
                      glassEnabled: glassEnabled,
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                      child: Row(
                        children: [
                          Text(
                            '${s.t('active_count', [active])} · ${s.t('queued_count', [queued])}',
                            style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 13),
                          ),
                          const Spacer(),
                          TextButton(
                            onPressed: active > 0 ? dm.pauseAll : dm.resumeAll,
                            child: Text(active > 0 ? s.t('pause_all') : s.t('resume_all')),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),

              if (filtered.isEmpty)
                SliverFillRemaining(
                  hasScrollBody: false,
                  child: Padding(
                    padding: EdgeInsets.fromLTRB(32, 32, 32, bottomNavSpace),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(
                          Icons.download_for_offline_outlined,
                          size: 64,
                          color: Theme.of(context).colorScheme.primary.withValues(alpha: 0.7),
                        ),
                        const SizedBox(height: 14),
                        Text(
                          s.t('empty_queue_title'),
                          style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
                        ),
                        const SizedBox(height: 6),
                        Text(
                          s.t('empty_queue_desc'),
                          textAlign: TextAlign.center,
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                  ),
                )
              else
                SliverPadding(
                  padding: EdgeInsets.fromLTRB(14, 6, 14, bottomNavSpace),
                  sliver: SliverList.separated(
                    itemCount: filtered.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 10),
                    itemBuilder: (ctx, i) => _TaskQueueCard(
                      task: filtered[i],
                      glassEnabled: glassEnabled,
                      onOpenPlans: widget.onOpenPlans,
                    ),
                  ),
                ),
            ],
          );
        },
      ),
    );
  }
}

class _TaskQueueCard extends StatelessWidget {
  const _TaskQueueCard({
    required this.task,
    required this.glassEnabled,
    required this.onOpenPlans,
  });

  final DownloadTaskEntry task;
  final bool glassEnabled;
  final VoidCallback onOpenPlans;

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final dm = AppServicesScope.of(context).downloadManager;
    final scheme = Theme.of(context).colorScheme;

    return CinematicGlass(
      glassEnabled: glassEnabled,
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(12),
                child: SizedBox(
                  width: 96,
                  height: 60,
                  child: task.thumbnailUrl.isNotEmpty
                      ? Image.network(task.thumbnailUrl, fit: BoxFit.cover, errorBuilder: (_, _, _) => _thumbPlaceholder(scheme))
                      : _thumbPlaceholder(scheme),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      task.title,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 13.5),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      '${task.extractor}${task.resolutionLabel.isNotEmpty ? " · ${task.resolutionLabel}" : ""}${task.speedBytesPerSec > 0 ? " · ${FormatUtils.formatSpeed(task.speedBytesPerSec)}" : ""}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
              PopupMenuButton<String>(
                onSelected: (action) async {
                  switch (action) {
                    case 'play':
                      if (task.outputFilePath != null) {
                        await Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) => MediaPlayerPage(
                              filePath: task.outputFilePath!,
                              title: task.title,
                              thumbnailUrl: task.thumbnailUrl,
                              isAudio: task.preferences.extractAudio,
                            ),
                          ),
                        );
                      }
                    case 'share':
                      if (task.outputFilePath != null) {
                        await SharePlus.instance.share(
                          ShareParams(files: [XFile(task.outputFilePath!)], text: task.title),
                        );
                      }
                    case 'photos':
                      if (task.outputFilePath != null) {
                        final messenger = ScaffoldMessenger.of(context);
                        final ok = await VdlIosNative.saveToPhotos(
                          task.outputFilePath!,
                          isVideo: !task.preferences.extractAudio,
                        );
                        if (context.mounted) {
                          messenger.showSnackBar(
                            SnackBar(content: Text(s.t(ok ? 'saved_to_photos' : 'saved_to_photos_failed'))),
                          );
                        }
                      }
                    case 'trim':
                      if (task.outputFilePath != null) {
                        await showMediaTrimmerSheet(
                          context,
                          filePath: task.outputFilePath!,
                          title: task.title,
                          onOpenPlans: onOpenPlans,
                        );
                      }
                    case 'shift_sub':
                      if (task.subtitleFilePaths.isNotEmpty) {
                        await _promptSubtitleShift(context, task.subtitleFilePaths.first);
                      }
                    case 'copy_url':
                      await Clipboard.setData(ClipboardData(text: task.url));
                    case 'redownload':
                      await dm.enqueueSingleUrl(task.url, preferences: task.preferences);
                    case 'delete':
                      await dm.deleteTask(task.id, removeFile: true);
                  }
                },
                itemBuilder: (_) => [
                  if (task.outputFilePath != null && task.status == QueueTaskStatus.completed) ...[
                    PopupMenuItem(value: 'play', child: Text(s.t('play'))),
                    PopupMenuItem(value: 'share', child: Text(s.t('share'))),
                    if (!task.preferences.extractAudio)
                      PopupMenuItem(value: 'photos', child: Text(s.t('save_to_photos'))),
                    PopupMenuItem(value: 'trim', child: Text(s.t('trim_media'))),
                  ],
                  if (task.subtitleFilePaths.isNotEmpty)
                    PopupMenuItem(value: 'shift_sub', child: Text(s.t('shift_subtitles'))),
                  PopupMenuItem(value: 'copy_url', child: Text(s.t('copy'))),
                  PopupMenuItem(value: 'redownload', child: Text(s.t('redownload'))),
                  PopupMenuItem(value: 'delete', child: Text(s.t('delete'))),
                ],
              ),
            ],
          ),
          if (task.status == QueueTaskStatus.running || task.status == QueueTaskStatus.fetchingInfo) ...[
            const SizedBox(height: 8),
            LinearProgressIndicator(
              value: task.progress > 0 ? task.progress : null,
              borderRadius: BorderRadius.circular(99),
            ),
          ],
          const SizedBox(height: 6),
          Row(
            children: [
              Text(
                _statusLabel(s, task.status),
                style: TextStyle(
                  fontSize: 11.5,
                  fontWeight: FontWeight.bold,
                  color: task.status == QueueTaskStatus.completed
                      ? const Color(0xFF10B981)
                      : task.status == QueueTaskStatus.error
                          ? scheme.error
                          : scheme.primary,
                ),
              ),
              const Spacer(),
              if (task.status == QueueTaskStatus.running || task.status == QueueTaskStatus.fetchingInfo)
                IconButton(
                  icon: const Icon(Icons.pause_rounded, size: 20),
                  onPressed: () => dm.pauseTask(task.id),
                )
              else if (task.status == QueueTaskStatus.paused ||
                  task.status == QueueTaskStatus.error ||
                  task.status == QueueTaskStatus.canceled)
                IconButton(
                  icon: const Icon(Icons.play_arrow_rounded, size: 20),
                  onPressed: () => dm.resumeOrRetryTask(task.id),
                )
              else if (task.status == QueueTaskStatus.completed && task.outputFilePath != null)
                FilledButton.tonalIcon(
                  onPressed: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => MediaPlayerPage(
                        filePath: task.outputFilePath!,
                        title: task.title,
                        thumbnailUrl: task.thumbnailUrl,
                        isAudio: task.preferences.extractAudio,
                      ),
                    ),
                  ),
                  icon: const Icon(Icons.play_arrow_rounded, size: 18),
                  label: Text(s.t('play')),
                ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _thumbPlaceholder(ColorScheme scheme) => Container(
        color: scheme.surfaceContainerHighest,
        alignment: Alignment.center,
        child: Icon(Icons.movie_outlined, color: scheme.onSurfaceVariant),
      );

  String _statusLabel(AppStrings s, QueueTaskStatus st) => switch (st) {
        QueueTaskStatus.idle => s.t('status_downloading'),
        QueueTaskStatus.fetchingInfo => s.t('status_downloading'),
        QueueTaskStatus.ready => s.t('status_downloading'),
        QueueTaskStatus.running => '${(task.progress * 100).toStringAsFixed(0)}%',
        QueueTaskStatus.paused => s.t('status_paused'),
        QueueTaskStatus.completed => s.t('status_completed'),
        QueueTaskStatus.canceled => s.t('status_canceled'),
        QueueTaskStatus.error => s.t('status_failed'),
      };

  Future<void> _promptSubtitleShift(BuildContext context, String path) async {
    final s = AppStrings.of(context);
    final ctrl = TextEditingController(text: '500');
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.t('shift_subtitles')),
        content: TextField(
          controller: ctrl,
          keyboardType: const TextInputType.numberWithOptions(signed: true),
          decoration: const InputDecoration(hintText: '+500 or -500 ms'),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('cancel'))),
          FilledButton(
            onPressed: () async {
              final ms = int.tryParse(ctrl.text.trim()) ?? 0;
              final f = File(path);
              if (await f.exists()) {
                final shifted = SubtitleConverter.shiftTimestamps(
                  await f.readAsString(),
                  ms,
                  ext: path.split('.').last,
                );
                await f.writeAsString(shifted, flush: true);
              }
              if (ctx.mounted) Navigator.pop(ctx);
            },
            child: Text(s.t('confirm')),
          ),
        ],
      ),
    );
  }
}
