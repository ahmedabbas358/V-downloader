import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:share_plus/share_plus.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/format_utils.dart';
import '../../../engine/models/media_models.dart';
import '../../../engine/storage_repository.dart';
import '../../components/media_trimmer_sheet.dart';
import '../player/media_player_page.dart';

class LibraryPage extends StatefulWidget {
  const LibraryPage({
    super.key,
    required this.onMenuOpen,
    required this.onOpenPlans,
  });

  final VoidCallback onMenuOpen;
  final VoidCallback onOpenPlans;

  @override
  State<LibraryPage> createState() => _LibraryPageState();
}

class _LibraryPageState extends State<LibraryPage> {
  List<MediaLibraryItem> _items = const [];
  final Set<int> _selectedIds = {};
  bool _gridLayout = false;
  bool _showSearch = false;
  int _typeFilter = 0; // 0=all, 1=video, 2=audio, 3=subtitle
  final _searchCtrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _reload();
  }

  Future<void> _reload() async {
    try {
      final loaded = await StorageRepository.instance.getLibraryItems();
      if (!mounted) return;
      setState(() => _items = loaded);
    } catch (_) {}
  }

  @override
  void dispose() {
    _searchCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final glassEnabled = AppServicesScope.of(context).prefs.glassEffects;
    final bottomPad = MediaQuery.viewPaddingOf(context).bottom + 94;
    final q = _searchCtrl.text.trim().toLowerCase();

    final filtered = _items.where((it) {
      if (q.isNotEmpty &&
          !it.title.toLowerCase().contains(q) &&
          !it.uploader.toLowerCase().contains(q)) {
        return false;
      }
      return switch (_typeFilter) {
        1 => !it.isAudio && !it.isSubtitle,
        2 => it.isAudio,
        3 => it.isSubtitle,
        _ => true,
      };
    }).toList();

    return Scaffold(
      backgroundColor: Colors.transparent,
      appBar: AppBar(
        leading: IconButton(icon: const Icon(Icons.menu_rounded), onPressed: widget.onMenuOpen),
        title: _showSearch
            ? TextField(
                controller: _searchCtrl,
                autofocus: true,
                onChanged: (_) => setState(() {}),
                decoration: InputDecoration(hintText: s.t('search'), border: InputBorder.none),
              )
            : Text(s.t('downloads_history'), style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 19)),
        actions: [
          if (_selectedIds.isNotEmpty)
            IconButton(
              icon: const Icon(Icons.delete_sweep_outlined),
              onPressed: () async {
                final ids = _selectedIds.toList();
                for (final it in _items.where((e) => e.id != null && ids.contains(e.id))) {
                  final f = File(it.filePath);
                  if (await f.exists()) await f.delete();
                }
                await StorageRepository.instance.deleteLibraryItems(ids);
                setState(() => _selectedIds.clear());
                await _reload();
              },
            ),
          IconButton(
            icon: Icon(_gridLayout ? Icons.view_list_rounded : Icons.grid_view_rounded),
            onPressed: () => setState(() => _gridLayout = !_gridLayout),
          ),
          IconButton(
            icon: Icon(_showSearch ? Icons.close_rounded : Icons.search_rounded),
            onPressed: () => setState(() {
              _showSearch = !_showSearch;
              if (!_showSearch) _searchCtrl.clear();
            }),
          ),
          PopupMenuButton<String>(
            onSelected: (v) async {
              if (v == 'export') {
                final jsonStr = await StorageRepository.instance.exportLibraryJson();
                await SharePlus.instance.share(
                  ShareParams(text: jsonStr, subject: 'V-Media Pro Backup JSON'),
                );
              } else if (v == 'import') {
                final messenger = ScaffoldMessenger.of(context);
                final clip = await Clipboard.getData(Clipboard.kTextPlain);
                if ((clip?.text ?? '').trim().startsWith('{')) {
                  await StorageRepository.instance.importLibraryJson(clip!.text!);
                  await _reload();
                  if (mounted) {
                    messenger.showSnackBar(
                      SnackBar(content: Text(s.t('backup_imported'))),
                    );
                  }
                }
              } else if (v == 'refresh') {
                await _reload();
              }
            },
            itemBuilder: (_) => [
              PopupMenuItem(value: 'refresh', child: Text(s.t('pro_sync_refresh'))),
              PopupMenuItem(value: 'export', child: Text(s.t('export_backup'))),
              PopupMenuItem(value: 'import', child: Text(s.t('import_backup'))),
            ],
          ),
        ],
      ),
      body: Column(
        children: [
          SizedBox(
            height: 44,
            child: ListView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 14),
              children: [
                for (final (idx, label) in [
                  (0, s.t('all')),
                  (1, s.t('video')),
                  (2, s.t('audio')),
                  (3, s.t('subtitle')),
                ])
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: ChoiceChip(
                      label: Text(label),
                      selected: _typeFilter == idx,
                      onSelected: (_) => setState(() => _typeFilter = idx),
                    ),
                  ),
              ],
            ),
          ),
          Expanded(
            child: filtered.isEmpty
                ? Padding(
                    padding: EdgeInsets.fromLTRB(32, 32, 32, bottomPad),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(
                          Icons.video_library_outlined,
                          size: 64,
                          color: Theme.of(context).colorScheme.primary.withValues(alpha: 0.7),
                        ),
                        const SizedBox(height: 12),
                        Text(s.t('library_empty_title'),
                            style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold)),
                        const SizedBox(height: 6),
                        Text(s.t('library_empty_desc'),
                            textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
                      ],
                    ),
                  )
                : RefreshIndicator(
                    onRefresh: _reload,
                    child: _gridLayout
                        ? GridView.builder(
                            padding: EdgeInsets.fromLTRB(14, 10, 14, bottomPad),
                            gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                              crossAxisCount: 2,
                              mainAxisSpacing: 10,
                              crossAxisSpacing: 10,
                              childAspectRatio: 0.92,
                            ),
                            itemCount: filtered.length,
                            itemBuilder: (_, i) => _buildItemCard(filtered[i], glassEnabled, s),
                          )
                        : ListView.separated(
                            padding: EdgeInsets.fromLTRB(14, 10, 14, bottomPad),
                            itemCount: filtered.length,
                            separatorBuilder: (_, _) => const SizedBox(height: 10),
                            itemBuilder: (_, i) => _buildItemCard(filtered[i], glassEnabled, s),
                          ),
                  ),
          ),
        ],
      ),
    );
  }

  Widget _buildItemCard(MediaLibraryItem item, bool glassEnabled, AppStrings s) {
    final isSel = item.id != null && _selectedIds.contains(item.id);
    return InkWell(
      borderRadius: BorderRadius.circular(18),
      onLongPress: () {
        if (item.id == null) return;
        setState(() {
          if (isSel) {
            _selectedIds.remove(item.id);
          } else {
            _selectedIds.add(item.id!);
          }
        });
      },
      onTap: () => _openDetailSheet(item, s),
      child: CinematicGlass(
        glassEnabled: glassEnabled,
        cornerRadius: 18,
        padding: const EdgeInsets.all(10),
        child: _gridLayout
            ? Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(12),
                      child: item.thumbnailUrl.isNotEmpty
                          ? Image.network(item.thumbnailUrl, width: double.infinity, fit: BoxFit.cover)
                          : Container(
                              color: Theme.of(context).colorScheme.surfaceContainerHighest,
                              alignment: Alignment.center,
                              child: Icon(item.isAudio ? Icons.music_note_rounded : Icons.movie_rounded, size: 34),
                            ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(item.title, maxLines: 2, overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12.5)),
                  Text('${item.resolutionLabel} · ${FormatUtils.formatBytes(item.fileSizeBytes)}',
                      style: Theme.of(context).textTheme.labelSmall),
                ],
              )
            : Row(
                children: [
                  ClipRRect(
                    borderRadius: BorderRadius.circular(12),
                    child: SizedBox(
                      width: 84,
                      height: 54,
                      child: item.thumbnailUrl.isNotEmpty
                          ? Image.network(item.thumbnailUrl, fit: BoxFit.cover)
                          : Container(
                              color: Theme.of(context).colorScheme.surfaceContainerHighest,
                              alignment: Alignment.center,
                              child: Icon(item.isAudio ? Icons.music_note_rounded : Icons.movie_rounded),
                            ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(item.title, maxLines: 2, overflow: TextOverflow.ellipsis,
                            style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 13.5)),
                        Text(
                          '${item.extractor} · ${item.resolutionLabel} · ${FormatUtils.formatBytes(item.fileSizeBytes)}',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                  ),
                  if (isSel) Icon(Icons.check_circle, color: Theme.of(context).colorScheme.primary),
                ],
              ),
      ),
    );
  }

  Future<void> _openDetailSheet(MediaLibraryItem item, AppStrings s) async {
    await showModalBottomSheet<void>(
      context: context,
      useSafeArea: true,
      builder: (ctx) => Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(item.title, style: Theme.of(ctx).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold)),
            const SizedBox(height: 4),
            Text('${item.uploader} · ${item.extractor} · ${FormatUtils.formatBytes(item.fileSizeBytes)}'),
            const SizedBox(height: 16),
            Wrap(
              spacing: 10,
              runSpacing: 10,
              children: [
                if (!item.isSubtitle)
                  FilledButton.icon(
                    onPressed: () {
                      Navigator.pop(ctx);
                      Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => MediaPlayerPage(
                            filePath: item.filePath,
                            title: item.title,
                            thumbnailUrl: item.thumbnailUrl,
                            isAudio: item.isAudio,
                          ),
                        ),
                      );
                    },
                    icon: const Icon(Icons.play_arrow_rounded),
                    label: Text(s.t('play')),
                  ),
                FilledButton.tonalIcon(
                  onPressed: () => SharePlus.instance.share(
                    ShareParams(files: [XFile(item.filePath)], text: item.title),
                  ),
                  icon: const Icon(Icons.share_rounded),
                  label: Text(s.t('share')),
                ),
                if (!item.isAudio && !item.isSubtitle)
                  OutlinedButton.icon(
                    onPressed: () async {
                      final messenger = ScaffoldMessenger.of(ctx);
                      final ok = await VdlIosNative.saveToPhotos(item.filePath, isVideo: true);
                      if (ctx.mounted) {
                        messenger.showSnackBar(
                          SnackBar(content: Text(s.t(ok ? 'saved_to_photos' : 'saved_to_photos_failed'))),
                        );
                      }
                    },
                    icon: const Icon(Icons.photo_library_outlined),
                    label: Text(s.t('save_to_photos')),
                  ),
                if (!item.isSubtitle)
                  OutlinedButton.icon(
                    onPressed: () {
                      Navigator.pop(ctx);
                      showMediaTrimmerSheet(
                        context,
                        filePath: item.filePath,
                        title: item.title,
                        onOpenPlans: widget.onOpenPlans,
                        onTrimCompleted: _reload,
                      );
                    },
                    icon: const Icon(Icons.content_cut_rounded),
                    label: Text(s.t('trim_media')),
                  ),
                OutlinedButton.icon(
                  onPressed: () async {
                    if (item.id != null) {
                      final f = File(item.filePath);
                      if (await f.exists()) await f.delete();
                      await StorageRepository.instance.deleteLibraryItems([item.id!]);
                    }
                    if (ctx.mounted) Navigator.pop(ctx);
                    await _reload();
                  },
                  icon: const Icon(Icons.delete_outline),
                  label: Text(s.t('delete')),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
