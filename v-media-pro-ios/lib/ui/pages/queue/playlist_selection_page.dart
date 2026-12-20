import 'package:flutter/material.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/utils/format_utils.dart';
import '../../../engine/models/media_models.dart';

class PlaylistSelectionPage extends StatefulWidget {
  const PlaylistSelectionPage({
    super.key,
    required this.playlist,
    required this.initialNumbering,
    required this.onStartSelected,
  });

  final PlaylistMetadata playlist;
  final bool initialNumbering;
  final void Function(List<PlaylistItemEntry> items, bool numbering) onStartSelected;

  @override
  State<PlaylistSelectionPage> createState() => _PlaylistSelectionPageState();
}

class _PlaylistSelectionPageState extends State<PlaylistSelectionPage> {
  late Set<String> _selectedIds;
  late bool _numbering;

  @override
  void initState() {
    super.initState();
    _selectedIds = widget.playlist.items.map((e) => e.id).toSet();
    _numbering = widget.initialNumbering;
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final items = widget.playlist.items;
    return Scaffold(
      appBar: AppBar(
        title: Text(s.t('playlist_selection_title')),
        actions: [
          TextButton(
            onPressed: _selectedIds.isEmpty
                ? null
                : () {
                    final chosen = items.where((e) => _selectedIds.contains(e.id)).toList();
                    widget.onStartSelected(chosen, _numbering);
                    Navigator.pop(context);
                  },
            child: Text(s.t('download'), style: const TextStyle(fontWeight: FontWeight.bold)),
          ),
        ],
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  widget.playlist.title,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                Row(
                  children: [
                    Text(s.t('selected_items_count', [_selectedIds.length])),
                    const Spacer(),
                    TextButton(
                      onPressed: () {
                        setState(() {
                          if (_selectedIds.length == items.length) {
                            _selectedIds.clear();
                          } else {
                            _selectedIds = items.map((e) => e.id).toSet();
                          }
                        });
                      },
                      child: Text(
                        _selectedIds.length == items.length
                            ? s.t('deselect_all')
                            : s.t('select_all'),
                      ),
                    ),
                  ],
                ),
                SwitchListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(s.t('playlist_numbering')),
                  value: _numbering,
                  onChanged: (v) => setState(() => _numbering = v),
                ),
              ],
            ),
          ),
          const Divider(height: 1),
          Expanded(
            child: ListView.builder(
              itemCount: items.length,
              itemBuilder: (ctx, i) {
                final item = items[i];
                final checked = _selectedIds.contains(item.id);
                return CheckboxListTile(
                  value: checked,
                  onChanged: (v) {
                    setState(() {
                      if (v == true) {
                        _selectedIds.add(item.id);
                      } else {
                        _selectedIds.remove(item.id);
                      }
                    });
                  },
                  title: Text(
                    '${item.index}. ${item.title}',
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                  ),
                  subtitle: Text(
                    '${item.uploader} · ${FormatUtils.formatDuration(item.durationSeconds)}',
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}
