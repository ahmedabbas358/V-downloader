import 'package:flutter/material.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/utils/format_utils.dart';
import '../../../engine/format_selector_engine.dart';
import '../../../engine/models/media_models.dart';

class FormatSelectionPage extends StatefulWidget {
  const FormatSelectionPage({
    super.key,
    required this.info,
    required this.maxHeightCap,
    required this.initialVideoFormatId,
    required this.initialAudioFormatId,
    required this.onConfirm,
  });

  final VideoMediaInfo info;
  final int maxHeightCap;
  final String initialVideoFormatId;
  final String initialAudioFormatId;
  final void Function(String videoId, String audioId) onConfirm;

  @override
  State<FormatSelectionPage> createState() => _FormatSelectionPageState();
}

class _FormatSelectionPageState extends State<FormatSelectionPage> {
  late String _selectedVideoId;
  late String _selectedAudioId;

  @override
  void initState() {
    super.initState();
    final auto = FormatSelectorEngine.selectBestMatch(
      info: widget.info,
      prefs: const DownloadPreferences(videoResolution: 0),
      maxHeightCap: widget.maxHeightCap,
    );
    _selectedVideoId = widget.initialVideoFormatId.isNotEmpty
        ? widget.initialVideoFormatId
        : (auto.videoStream?.formatId ?? '');
    _selectedAudioId = widget.initialAudioFormatId.isNotEmpty
        ? widget.initialAudioFormatId
        : (auto.audioStream?.formatId ?? '');
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;
    final videos = widget.info.formats.where((f) => f.height > 0).toList()
      ..sort((a, b) => b.height.compareTo(a.height));
    final audios = widget.info.formats.where((f) => f.isAudioOnly).toList()
      ..sort((a, b) => b.bitrateBps.compareTo(a.bitrateBps));

    return Scaffold(
      appBar: AppBar(
        title: Text(s.t('format_selection')),
        actions: [
          TextButton(
            onPressed: () {
              widget.onConfirm(_selectedVideoId, _selectedAudioId);
              Navigator.pop(context);
            },
            child: Text(s.t('download'), style: const TextStyle(fontWeight: FontWeight.bold)),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text(
            widget.info.title,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
          ),
          const SizedBox(height: 16),
          Text(
            s.t('tab_video'),
            style: Theme.of(context).textTheme.labelLarge?.copyWith(color: scheme.primary),
          ),
          const SizedBox(height: 8),
          ...videos.map((fmt) {
            final lockedByCap = widget.maxHeightCap <= 4320 && fmt.height > widget.maxHeightCap;
            return Card(
              child: ListTile(
                enabled: !lockedByCap,
                selected: _selectedVideoId == fmt.formatId,
                onTap: lockedByCap ? null : () => setState(() => _selectedVideoId = fmt.formatId),
                leading: Icon(
                  lockedByCap
                      ? Icons.lock_outline_rounded
                      : (_selectedVideoId == fmt.formatId
                          ? Icons.radio_button_checked
                          : Icons.radio_button_off),
                ),
                title: Text(fmt.displayLabel, style: const TextStyle(fontWeight: FontWeight.w600)),
                subtitle: Text(
                  '${fmt.vcodec}${fmt.isVideoOnly ? " (video-only · auto-mux)" : " (muxed)"} · ${FormatUtils.formatBytes(fmt.fileSizeBytes)}',
                ),
                trailing: fmt.height >= 2160
                    ? const Chip(label: Text('4K'))
                    : fmt.height >= 1080
                        ? const Chip(label: Text('HD'))
                        : null,
              ),
            );
          }),
          if (audios.isNotEmpty) ...[
            const SizedBox(height: 18),
            Text(
              s.t('tab_audio'),
              style: Theme.of(context).textTheme.labelLarge?.copyWith(color: scheme.primary),
            ),
            const SizedBox(height: 8),
            for (final fmt in audios)
              Card(
                child: ListTile(
                  selected: _selectedAudioId == fmt.formatId,
                  onTap: () => setState(() => _selectedAudioId = fmt.formatId),
                  leading: Icon(
                    _selectedAudioId == fmt.formatId
                        ? Icons.radio_button_checked
                        : Icons.radio_button_off,
                  ),
                  title: Text(fmt.displayLabel, style: const TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: Text(
                    '${fmt.acodec} · ${FormatUtils.formatBytes(fmt.fileSizeBytes)}',
                  ),
                ),
              ),
          ],
        ],
      ),
    );
  }
}
