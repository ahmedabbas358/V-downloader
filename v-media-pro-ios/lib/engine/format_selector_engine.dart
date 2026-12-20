import 'models/media_models.dart';

class ResolvedMediaSelection {
  const ResolvedMediaSelection({
    this.videoStream,
    this.audioStream,
    this.requiresMux = false,
  });

  final StreamFormatInfo? videoStream;
  final StreamFormatInfo? audioStream;
  final bool requiresMux;
}

/// Strictly selects the exact requested preset resolution (never mistakenly overriding to Best)
/// and enforces tier resolution caps (`720p` Free / `1080p` Plus / `2160p` Pro) while guaranteeing
/// silent video-only DASH streams are ALWAYS paired with an audio stream for FFmpeg muxing.
class FormatSelectorEngine {
  FormatSelectorEngine._();

  static ResolvedMediaSelection selectBestMatch({
    required VideoMediaInfo info,
    required DownloadPreferences prefs,
    int maxHeightCap = 99999,
  }) {
    final audioStreams = info.formats
        .where((f) => f.isAudioOnly || f.isMuxed)
        .toList()
      ..sort((a, b) => b.bitrateBps.compareTo(a.bitrateBps));

    final pureAudio = info.formats
        .where((f) => f.isAudioOnly)
        .toList()
      ..sort((a, b) {
        // Prefer m4a/aac first for iOS native AVFoundation compatibility, then highest bitrate
        final aM4a = a.ext.toLowerCase() == 'm4a' ? 1 : 0;
        final bM4a = b.ext.toLowerCase() == 'm4a' ? 1 : 0;
        if (aM4a != bM4a) return bM4a.compareTo(aM4a);
        return b.bitrateBps.compareTo(a.bitrateBps);
      });

    final bestAudio = pureAudio.firstOrNull ?? audioStreams.firstOrNull;

    if (prefs.skipDownloadSubtitleOnly) {
      return const ResolvedMediaSelection();
    }

    if (prefs.extractAudio) {
      final explicitAudio = prefs.selectedAudioFormatId.isNotEmpty
          ? info.formats.where((f) => f.formatId == prefs.selectedAudioFormatId).firstOrNull
          : null;
      return ResolvedMediaSelection(audioStream: explicitAudio ?? bestAudio);
    }

    final preset = VideoResolutionPreset.fromCode(prefs.videoResolution);
    final effectiveCap = maxHeightCap < preset.maxHeight ? maxHeightCap : preset.maxHeight;

    // If user explicitly picked a specific video format AND it's within tier cap:
    if (prefs.selectedVideoFormatId.isNotEmpty) {
      final pickedVideo = info.formats
          .where((f) => f.formatId == prefs.selectedVideoFormatId)
          .firstOrNull;
      if (pickedVideo != null && (maxHeightCap > 4320 || pickedVideo.height <= maxHeightCap)) {
        final chosenAudio = prefs.selectedAudioFormatId.isNotEmpty
            ? info.formats.where((f) => f.formatId == prefs.selectedAudioFormatId).firstOrNull
            : bestAudio;
        final needsMux = pickedVideo.isVideoOnly && chosenAudio != null;
        return ResolvedMediaSelection(
          videoStream: pickedVideo,
          audioStream: needsMux ? chosenAudio : null,
          requiresMux: needsMux,
        );
      }
    }

    final videoCandidates = info.formats.where((f) => f.height > 0).toList();
    if (videoCandidates.isEmpty) {
      return ResolvedMediaSelection(audioStream: bestAudio);
    }

    if (preset == VideoResolutionPreset.lowest) {
      videoCandidates.sort((a, b) {
        if (a.height != b.height) return a.height.compareTo(b.height);
        return a.bitrateBps.compareTo(b.bitrateBps);
      });
      final lowest = videoCandidates.first;
      final needsMux = lowest.isVideoOnly && bestAudio != null;
      return ResolvedMediaSelection(
        videoStream: lowest,
        audioStream: needsMux ? bestAudio : null,
        requiresMux: needsMux,
      );
    }

    // Filter to streams <= effective height ceiling (fallback to smallest available if none fit)
    var underCap = videoCandidates.where((f) => f.height <= effectiveCap).toList();
    if (underCap.isEmpty) {
      videoCandidates.sort((a, b) => a.height.compareTo(b.height));
      underCap = [videoCandidates.first];
    }

    underCap.sort((a, b) {
      // Closest & highest resolution under preset cap wins
      if (a.height != b.height) return b.height.compareTo(a.height);
      // Prefer mp4 container when heights match, then muxed or higher bitrate
      final aMp4 = a.ext.toLowerCase() == 'mp4' ? 1 : 0;
      final bMp4 = b.ext.toLowerCase() == 'mp4' ? 1 : 0;
      if (aMp4 != bMp4) return bMp4.compareTo(aMp4);
      if (a.isMuxed != b.isMuxed) return a.isMuxed ? -1 : 1;
      return b.bitrateBps.compareTo(a.bitrateBps);
    });

    final chosenVideo = underCap.first;
    final needsMux = chosenVideo.isVideoOnly && bestAudio != null;
    return ResolvedMediaSelection(
      videoStream: chosenVideo,
      audioStream: needsMux ? bestAudio : null,
      requiresMux: needsMux,
    );
  }
}
