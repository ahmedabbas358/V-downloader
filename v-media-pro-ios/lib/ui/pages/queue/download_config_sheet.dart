import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/utils/url_normalizer.dart';
import '../../../engine/models/media_models.dart';
import '../../../security_billing/daily_quota_engine.dart';
import '../../../security_billing/pro_models.dart';
import '../../components/pro_gate_dialogs.dart';
import 'format_selection_page.dart';
import 'playlist_selection_page.dart';

Future<void> showDownloadConfigureSheet(
  BuildContext context, {
  String initialUrl = '',
  required VoidCallback onOpenPlans,
}) async {
  final services = AppServicesScope.of(context);
  final s = AppStrings.of(context);
  final urlCtrl = TextEditingController(text: initialUrl);
  var prefs = services.prefs.buildDownloadPreferences();
  var selectedMode = prefs.extractAudio
      ? 1
      : (SocialMediaUrlNormalizer.isPlaylistUrl(initialUrl) ? 2 : 0); // 0=Video,1=Audio,2=Playlist
  var isLoadingInfo = false;
  var customMode = false;
  String? errorMsg;

  await showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, setState) {
        final maxHeightCap = services.entitlements.activeMaxVideoHeight();
        return Padding(
          padding: EdgeInsets.fromLTRB(20, 16, 20, MediaQuery.viewInsetsOf(ctx).bottom + 24),
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(
                  s.t('configure_download'),
                  style: Theme.of(ctx).textTheme.titleLarge?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: urlCtrl,
                  decoration: InputDecoration(
                    hintText: s.t('paste_url_hint'),
                    prefixIcon: const Icon(Icons.link_rounded),
                    suffixIcon: IconButton(
                      icon: const Icon(Icons.content_paste_rounded),
                      onPressed: () async {
                        final clip = await Clipboard.getData(Clipboard.kTextPlain);
                        final found = SocialMediaUrlNormalizer.extractFirstUrl(clip?.text ?? '');
                        if (found != null) {
                          setState(() => urlCtrl.text = found);
                        }
                      },
                    ),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(16)),
                  ),
                ),
                const SizedBox(height: 12),
                SegmentedButton<int>(
                  segments: [
                    ButtonSegment(value: 0, icon: const Icon(Icons.videocam_outlined), label: Text(s.t('tab_video'))),
                    ButtonSegment(value: 1, icon: const Icon(Icons.music_note_outlined), label: Text(s.t('tab_audio'))),
                    ButtonSegment(value: 2, icon: const Icon(Icons.playlist_play_rounded), label: Text(s.t('tab_playlist'))),
                  ],
                  selected: {selectedMode},
                  onSelectionChanged: (sel) {
                    final m = sel.first;
                    setState(() {
                      selectedMode = m;
                      prefs = prefs.copyWith(extractAudio: m == 1);
                    });
                  },
                ),
                const SizedBox(height: 14),
                if (selectedMode == 0) ...[
                  Text(s.t('preset_mode'), style: Theme.of(ctx).textTheme.labelLarge),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final preset in [
                        VideoResolutionPreset.best,
                        VideoResolutionPreset.uhd4k,
                        VideoResolutionPreset.qhd2k,
                        VideoResolutionPreset.fhd1080,
                        VideoResolutionPreset.hd720,
                        VideoResolutionPreset.sd480,
                        VideoResolutionPreset.ld360,
                      ])
                        ChoiceChip(
                          label: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              if (preset.maxHeight > maxHeightCap && preset != VideoResolutionPreset.best)
                                const Padding(
                                  padding: EdgeInsets.only(right: 4),
                                  child: Icon(Icons.lock_outline, size: 14),
                                ),
                              Text(preset.label),
                            ],
                          ),
                          selected: !customMode && prefs.videoResolution == preset.indexCode,
                          onSelected: (_) async {
                            if (preset.maxHeight > 1080 &&
                                !services.entitlements.hasAccess(ProFeature.ultraHd4k)) {
                              await showProFeatureGateDialog(
                                ctx,
                                feature: ProFeature.ultraHd4k,
                                onOpenPlans: onOpenPlans,
                              );
                              return;
                            }
                            if (preset.maxHeight == 1080 &&
                                !services.entitlements.hasAccess(ProFeature.fullHd1080)) {
                              await showProFeatureGateDialog(
                                ctx,
                                feature: ProFeature.fullHd1080,
                                onOpenPlans: onOpenPlans,
                              );
                              return;
                            }
                            setState(() {
                              customMode = false;
                              prefs = prefs.copyWith(
                                videoResolution: preset.indexCode,
                                selectedVideoFormatId: '',
                              );
                            });
                            await services.prefs.setVideoResolution(preset.indexCode);
                          },
                        ),
                      FilterChip(
                        label: Text(s.t('custom_format')),
                        selected: customMode,
                        onSelected: (v) => setState(() => customMode = v),
                      ),
                    ],
                  ),
                ],
                if (selectedMode == 1) ...[
                  Text(s.t('audio_format'), style: Theme.of(ctx).textTheme.labelLarge),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    children: [
                      for (final fmt in AudioTargetFormat.values)
                        ChoiceChip(
                          label: Text(fmt.label),
                          selected: prefs.audioFormat == fmt,
                          onSelected: (_) => setState(() => prefs = prefs.copyWith(audioFormat: fmt)),
                        ),
                    ],
                  ),
                ],
                const SizedBox(height: 10),
                SwitchListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(s.t('subtitles_toggle')),
                  subtitle: Text(prefs.subtitleLanguage),
                  value: prefs.downloadSubtitle || prefs.skipDownloadSubtitleOnly,
                  onChanged: (v) => setState(() => prefs = prefs.copyWith(downloadSubtitle: v)),
                ),
                if (prefs.downloadSubtitle) ...[
                  SwitchListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    title: Text(s.t('auto_translate_subs')),
                    value: prefs.autoTranslatedSubtitles,
                    onChanged: (v) => setState(() => prefs = prefs.copyWith(autoTranslatedSubtitles: v)),
                  ),
                  SwitchListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    title: Text(s.t('embed_subtitles')),
                    value: prefs.embedSubtitle,
                    onChanged: (v) => setState(() => prefs = prefs.copyWith(embedSubtitle: v)),
                  ),
                ],
                SwitchListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(s.t('trim_clip_toggle')),
                  value: prefs.videoClip,
                  onChanged: (v) => setState(() => prefs = prefs.copyWith(videoClip: v)),
                ),
                if (prefs.videoClip)
                  Row(
                    children: [
                      Expanded(
                        child: TextFormField(
                          initialValue: prefs.clipStart,
                          decoration: InputDecoration(labelText: s.t('trim_start')),
                          onChanged: (v) => prefs = prefs.copyWith(clipStart: v),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: TextFormField(
                          initialValue: prefs.clipEnd,
                          decoration: InputDecoration(labelText: s.t('trim_end')),
                          onChanged: (v) => prefs = prefs.copyWith(clipEnd: v),
                        ),
                      ),
                    ],
                  ),
                if (errorMsg != null) ...[
                  const SizedBox(height: 8),
                  Text(errorMsg!, style: TextStyle(color: Theme.of(ctx).colorScheme.error, fontSize: 12)),
                ],
                const SizedBox(height: 16),
                Row(
                  children: [
                    if (selectedMode != 2)
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: isLoadingInfo
                              ? null
                              : () async {
                                  final url = SocialMediaUrlNormalizer.extractFirstUrl(urlCtrl.text);
                                  if (url == null) return;
                                  final decision = await services.downloadManager.enqueueSingleUrl(
                                    url,
                                    preferences: prefs.copyWith(
                                      skipDownloadSubtitleOnly: true,
                                      downloadSubtitle: true,
                                    ),
                                  );
                                  if (decision is QuotaExceeded && ctx.mounted) {
                                    Navigator.pop(ctx);
                                    await showQuotaExceededDialog(
                                      context,
                                      exceeded: decision,
                                      onOpenPlans: onOpenPlans,
                                    );
                                    return;
                                  }
                                  if (ctx.mounted) Navigator.pop(ctx);
                                },
                          icon: const Icon(Icons.subtitles_outlined, size: 18),
                          label: Text(s.t('subtitle')),
                        ),
                      ),
                    if (selectedMode != 2) const SizedBox(width: 10),
                    Expanded(
                      flex: 2,
                      child: FilledButton.icon(
                        onPressed: isLoadingInfo
                            ? null
                            : () async {
                                final url = SocialMediaUrlNormalizer.extractFirstUrl(urlCtrl.text);
                                if (url == null) return;

                                if (selectedMode == 2) {
                                  setState(() {
                                    isLoadingInfo = true;
                                    errorMsg = null;
                                  });
                                  try {
                                    final playlist = await services.extractor.extractPlaylist(url);
                                    if (!ctx.mounted) return;
                                    Navigator.pop(ctx);
                                    await Navigator.of(context).push(
                                      MaterialPageRoute<void>(
                                        builder: (_) => PlaylistSelectionPage(
                                          playlist: playlist,
                                          initialNumbering: prefs.playlistNumbering,
                                          onStartSelected: (items, numbering) async {
                                            final d = await services.downloadManager.enqueuePlaylistItems(
                                              playlist: playlist,
                                              selectedItems: items,
                                              preferences: prefs.copyWith(playlistNumbering: numbering),
                                            );
                                            if (d is QuotaExceeded && context.mounted) {
                                              await showQuotaExceededDialog(
                                                context,
                                                exceeded: d,
                                                onOpenPlans: onOpenPlans,
                                              );
                                            }
                                          },
                                        ),
                                      ),
                                    );
                                  } catch (e) {
                                    setState(() {
                                      isLoadingInfo = false;
                                      errorMsg = e.toString();
                                    });
                                  }
                                  return;
                                }

                                if (customMode) {
                                  setState(() {
                                    isLoadingInfo = true;
                                    errorMsg = null;
                                  });
                                  try {
                                    final info = await services.extractor.extractInfo(url);
                                    if (!ctx.mounted) return;
                                    Navigator.pop(ctx);
                                    await Navigator.of(context).push(
                                      MaterialPageRoute<void>(
                                        builder: (_) => FormatSelectionPage(
                                          info: info,
                                          maxHeightCap: maxHeightCap,
                                          initialVideoFormatId: prefs.selectedVideoFormatId,
                                          initialAudioFormatId: prefs.selectedAudioFormatId,
                                          onConfirm: (vId, aId) {
                                            services.downloadManager.enqueueSingleUrl(
                                              url,
                                              preferences: prefs.copyWith(
                                                selectedVideoFormatId: vId,
                                                selectedAudioFormatId: aId,
                                              ),
                                            );
                                          },
                                        ),
                                      ),
                                    );
                                  } catch (e) {
                                    setState(() {
                                      isLoadingInfo = false;
                                      errorMsg = e.toString();
                                    });
                                  }
                                  return;
                                }

                                final decision = await services.downloadManager.enqueueSingleUrl(
                                  url,
                                  preferences: prefs,
                                );
                                if (decision is QuotaExceeded && ctx.mounted) {
                                  Navigator.pop(ctx);
                                  await showQuotaExceededDialog(
                                    context,
                                    exceeded: decision,
                                    onOpenPlans: onOpenPlans,
                                  );
                                  return;
                                }
                                if (ctx.mounted) Navigator.pop(ctx);
                              },
                        icon: isLoadingInfo
                            ? const SizedBox(
                                width: 18,
                                height: 18,
                                child: CircularProgressIndicator(strokeWidth: 2),
                              )
                            : const Icon(Icons.download_rounded),
                        label: Text(s.t('download')),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        );
      },
    ),
  );
}
