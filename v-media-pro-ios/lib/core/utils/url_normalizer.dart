class SocialMediaUrlNormalizer {
  SocialMediaUrlNormalizer._();

  static final RegExp _urlRegex = RegExp(
    r'https?://[^\s<>"{}|\\^`\[\]]+',
    caseSensitive: false,
  );

  static String? extractFirstUrl(String raw) {
    final m = _urlRegex.firstMatch(raw.trim());
    if (m == null) return null;
    var candidate = m.group(0) ?? '';
    while (candidate.isNotEmpty && ".,;:!?)]'\"".contains(candidate[candidate.length - 1])) {
      candidate = candidate.substring(0, candidate.length - 1);
    }
    return candidate.startsWith('http') ? candidate : null;
  }

  static List<String> extractAllUrls(String raw) {
    return _urlRegex
        .allMatches(raw)
        .map((m) => m.group(0) ?? '')
        .map((u) => u.replaceAll(RegExp(r'[.,;:!?)\]\x27"]+$'), ''))
        .where((u) => u.startsWith('http'))
        .toSet()
        .toList();
  }

  static String normalize(String url) {
    final clean = extractFirstUrl(url) ?? url.trim();
    final uri = Uri.tryParse(clean);
    if (uri == null || !uri.hasScheme) return clean;
    final host = uri.host.toLowerCase();

    // Normalize YouTube Shorts / youtu.be -> canonical watch or playlist URL
    if (host == 'youtu.be' && uri.pathSegments.isNotEmpty) {
      final id = uri.pathSegments.first;
      final listId = uri.queryParameters['list'];
      return listId != null
          ? 'https://www.youtube.com/watch?v=$id&list=$listId'
          : 'https://www.youtube.com/watch?v=$id';
    }
    if (host.contains('youtube.com') && uri.pathSegments.length >= 2 && uri.pathSegments.first == 'shorts') {
      return 'https://www.youtube.com/watch?v=${uri.pathSegments[1]}';
    }
    // Strip noisy tracking params while preserving essential playback params
    const noisy = {'si', 'fbclid', 'igshid', 'igsh', 'utm_source', 'utm_medium', 'utm_campaign', 'utm_content', 'feature'};
    if (uri.queryParameters.isNotEmpty) {
      final filtered = Map<String, String>.fromEntries(
        uri.queryParameters.entries.where((e) => !noisy.contains(e.key.toLowerCase())),
      );
      return uri.replace(queryParameters: filtered.isEmpty ? null : filtered).toString();
    }
    return clean;
  }

  static bool isPlaylistUrl(String url) {
    final u = url.toLowerCase();
    return u.contains('list=') || u.contains('/playlist') || u.endsWith('.m3u8');
  }

  static bool isYouTubeUrl(String url) {
    final host = Uri.tryParse(url)?.host.toLowerCase() ?? '';
    return host == 'youtu.be' ||
        host.endsWith('youtube.com') ||
        host.endsWith('youtube-nocookie.com');
  }

  static String detectExtractorName(String url) {
    final host = Uri.tryParse(url)?.host.toLowerCase() ?? '';
    if (host.contains('youtube') || host == 'youtu.be') return 'YouTube';
    if (host.contains('tiktok')) return 'TikTok';
    if (host.contains('instagram')) return 'Instagram';
    if (host.contains('twitter') || host == 'x.com' || host.endsWith('.x.com')) return 'X';
    if (host.contains('facebook') || host == 'fb.watch') return 'Facebook';
    if (host.contains('vimeo')) return 'Vimeo';
    if (host.contains('soundcloud')) return 'SoundCloud';
    if (host.contains('dailymotion')) return 'Dailymotion';
    if (host.contains('reddit')) return 'Reddit';
    if (host.contains('twitch')) return 'Twitch';
    if (url.toLowerCase().contains('.m3u8')) return 'HLS';
    return host.replaceFirst('www.', '').split('.').first.toUpperCase();
  }
}
