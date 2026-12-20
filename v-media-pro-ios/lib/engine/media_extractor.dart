import 'dart:convert';
import 'package:html/parser.dart' as html_parser;
import 'package:http/http.dart' as http;
import '../core/utils/url_normalizer.dart';
import 'models/media_models.dart';
import 'youtube_extractor.dart';

class HlsSegment {
  const HlsSegment({required this.url, required this.durationSeconds});
  final String url;
  final double durationSeconds;
}

class OnDeviceMediaExtractor {
  OnDeviceMediaExtractor({
    http.Client? client,
    YoutubeOnDeviceExtractor? youtubeExtractor,
  })  : _client = client ?? http.Client(),
        _youtube = youtubeExtractor ?? YoutubeOnDeviceExtractor();

  final http.Client _client;
  final YoutubeOnDeviceExtractor _youtube;

  static const String defaultUserAgent =
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1';

  Future<VideoMediaInfo> extractInfo(
    String rawUrl, {
    String cookieHeader = '',
  }) async {
    final normalized = SocialMediaUrlNormalizer.normalize(rawUrl);

    if (SocialMediaUrlNormalizer.isYouTubeUrl(normalized)) {
      return _youtube.extractVideo(normalized);
    }

    if (normalized.toLowerCase().contains('.m3u8')) {
      return _extractHlsMaster(normalized, cookieHeader: cookieHeader);
    }

    final headers = <String, String>{
      'User-Agent': defaultUserAgent,
      'Accept': '*/*',
      if (cookieHeader.trim().isNotEmpty) 'Cookie': cookieHeader.trim(),
    };

    // Probe direct media stream first with lightweight HEAD/Range request
    final lowerPath = Uri.tryParse(normalized)?.path.toLowerCase() ?? '';
    final looksDirect = RegExp(r'\.(mp4|m4v|mov|webm|mkv|mp3|m4a|aac|flac|wav|ogg)$').hasMatch(lowerPath);
    if (looksDirect) {
      int size = 0;
      try {
        final head = await _client.head(Uri.parse(normalized), headers: headers).timeout(const Duration(seconds: 6));
        size = int.tryParse(head.headers['content-length'] ?? '0') ?? 0;
      } catch (_) {}
      final ext = lowerPath.split('.').last;
      final isAudio = const {'mp3', 'm4a', 'aac', 'flac', 'wav', 'ogg'}.contains(ext);
      return VideoMediaInfo(
        id: normalized.hashCode.toRadixString(16),
        title: Uri.decodeComponent(lowerPath.split('/').last.split('.').first),
        webpageUrl: normalized,
        extractor: SocialMediaUrlNormalizer.detectExtractorName(normalized),
        formats: [
          StreamFormatInfo(
            formatId: 'direct',
            ext: ext,
            url: normalized,
            height: isAudio ? 0 : 1080,
            vcodec: isAudio ? 'none' : 'h264',
            acodec: 'aac',
            fileSizeBytes: size,
            headers: headers,
          ),
        ],
      );
    }

    final res = await _client.get(Uri.parse(normalized), headers: headers).timeout(const Duration(seconds: 12));
    final contentType = (res.headers['content-type'] ?? '').toLowerCase();
    if (contentType.startsWith('video/') || contentType.startsWith('audio/')) {
      final isAudio = contentType.startsWith('audio/');
      final ext = _extFromMime(contentType, fallback: isAudio ? 'm4a' : 'mp4');
      return VideoMediaInfo(
        id: normalized.hashCode.toRadixString(16),
        title: 'Direct ${SocialMediaUrlNormalizer.detectExtractorName(normalized)} Media',
        webpageUrl: normalized,
        extractor: SocialMediaUrlNormalizer.detectExtractorName(normalized),
        formats: [
          StreamFormatInfo(
            formatId: 'direct_mime',
            ext: ext,
            url: normalized,
            height: isAudio ? 0 : 1080,
            vcodec: isAudio ? 'none' : 'h264',
            acodec: 'aac',
            fileSizeBytes: int.tryParse(res.headers['content-length'] ?? '0') ?? 0,
            headers: headers,
          ),
        ],
      );
    }
    if (contentType.contains('mpegurl')) {
      return _extractHlsFromBody(normalized, utf8.decode(res.bodyBytes), headers);
    }

    return extractFromHtmlPage(
      url: normalized,
      htmlBody: utf8.decode(res.bodyBytes, allowMalformed: true),
      headers: headers,
    );
  }

  Future<PlaylistMetadata> extractPlaylist(String rawUrl) async {
    final normalized = SocialMediaUrlNormalizer.normalize(rawUrl);
    if (SocialMediaUrlNormalizer.isYouTubeUrl(normalized)) {
      return _youtube.extractPlaylist(normalized);
    }
    throw UnsupportedError('Playlist extraction requires a YouTube playlist URL');
  }

  VideoMediaInfo extractFromHtmlPage({
    required String url,
    required String htmlBody,
    Map<String, String> headers = const {},
  }) {
    final doc = html_parser.parse(htmlBody);
    String meta(String prop) =>
        doc.querySelector('meta[property="$prop"]')?.attributes['content'] ??
        doc.querySelector('meta[name="$prop"]')?.attributes['content'] ??
        '';

    final title = meta('og:title').ifEmpty(() => doc.querySelector('title')?.text.trim() ?? 'Media');
    final uploader = meta('og:site_name').ifEmpty(() => SocialMediaUrlNormalizer.detectExtractorName(url));
    final thumb = meta('og:image');

    final discoveredUrls = <String>{};
    for (final m in [
      meta('og:video:secure_url'),
      meta('og:video:url'),
      meta('og:video'),
      meta('twitter:player:stream'),
      meta('og:audio'),
    ]) {
      if (m.startsWith('http')) discoveredUrls.add(m);
    }

    for (final el in doc.querySelectorAll('video, video source, audio, audio source')) {
      final src = el.attributes['src'] ?? '';
      if (src.startsWith('http')) discoveredUrls.add(src);
    }

    // Embedded JSON/script media URL discovery
    final mediaRegex = RegExp(
      r'https?:\\?/\\?/[^"\x27\s<>]+\.(?:mp4|m3u8|m4a|mp3)(?:\?[^"\x27\s<>]*)?',
      caseSensitive: false,
    );
    for (final match in mediaRegex.allMatches(htmlBody)) {
      final raw = match.group(0)!.replaceAll(r'\/', '/').replaceAll(r'\u0026', '&');
      if (!raw.contains('.mp4.jpg') && raw.length < 700) {
        discoveredUrls.add(raw);
      }
      if (discoveredUrls.length >= 12) break;
    }

    final formats = <StreamFormatInfo>[];
    var idx = 0;
    for (final streamUrl in discoveredUrls) {
      idx++;
      final isHls = streamUrl.toLowerCase().contains('.m3u8');
      final isAudio = RegExp(r'\.(m4a|mp3|aac)(?:\?|$)', caseSensitive: false).hasMatch(streamUrl);
      formats.add(
        StreamFormatInfo(
          formatId: 'web_$idx',
          ext: isHls ? 'mp4' : (isAudio ? 'm4a' : 'mp4'),
          url: streamUrl,
          height: isAudio ? 0 : (isHls ? 720 : 1080),
          vcodec: isAudio ? 'none' : 'h264',
          acodec: 'aac',
          isHls: isHls,
          qualityLabel: isHls ? 'HLS Stream #$idx' : (isAudio ? 'Audio #$idx' : 'MP4 #$idx'),
          headers: headers,
        ),
      );
    }

    if (formats.isEmpty) {
      throw StateError('No downloadable video or audio stream found on this page');
    }

    return VideoMediaInfo(
      id: url.hashCode.toRadixString(16),
      title: title,
      uploader: uploader,
      thumbnailUrl: thumb,
      webpageUrl: url,
      extractor: SocialMediaUrlNormalizer.detectExtractorName(url),
      formats: formats,
    );
  }

  Future<VideoMediaInfo> _extractHlsMaster(String url, {String cookieHeader = ''}) async {
    final headers = <String, String>{
      'User-Agent': defaultUserAgent,
      if (cookieHeader.trim().isNotEmpty) 'Cookie': cookieHeader.trim(),
    };
    final res = await _client.get(Uri.parse(url), headers: headers).timeout(const Duration(seconds: 10));
    if (res.statusCode != 200) throw StateError('Unable to load HLS manifest');
    return _extractHlsFromBody(url, utf8.decode(res.bodyBytes, allowMalformed: true), headers);
  }

  VideoMediaInfo _extractHlsFromBody(String baseUrl, String body, Map<String, String> headers) {
    final baseUri = Uri.parse(baseUrl);
    final lines = const LineSplitter().convert(body);
    final formats = <StreamFormatInfo>[];

    for (var i = 0; i < lines.length; i++) {
      final line = lines[i].trim();
      if (line.startsWith('#EXT-X-STREAM-INF:')) {
        final bw = int.tryParse(RegExp(r'BANDWIDTH=(\d+)').firstMatch(line)?.group(1) ?? '0') ?? 0;
        final resMatch = RegExp(r'RESOLUTION=(\d+)x(\d+)').firstMatch(line);
        final width = int.tryParse(resMatch?.group(1) ?? '0') ?? 0;
        final height = int.tryParse(resMatch?.group(2) ?? '720') ?? 720;
        final nextLine = i + 1 < lines.length ? lines[i + 1].trim() : '';
        if (nextLine.isNotEmpty && !nextLine.startsWith('#')) {
          final resolvedUrl = baseUri.resolve(nextLine).toString();
          formats.add(
            StreamFormatInfo(
              formatId: 'hls_${height}p_${formats.length + 1}',
              ext: 'mp4',
              url: resolvedUrl,
              height: height,
              width: width,
              bitrateBps: bw,
              vcodec: 'h264',
              acodec: 'aac',
              isHls: true,
              qualityLabel: '${height}p HLS',
              headers: headers,
            ),
          );
        }
      }
    }

    if (formats.isEmpty) {
      formats.add(
        StreamFormatInfo(
          formatId: 'hls_default',
          ext: 'mp4',
          url: baseUrl,
          height: 720,
          vcodec: 'h264',
          acodec: 'aac',
          isHls: true,
          qualityLabel: 'HLS Default',
          headers: headers,
        ),
      );
    }

    return VideoMediaInfo(
      id: baseUrl.hashCode.toRadixString(16),
      title: Uri.decodeComponent(baseUri.pathSegments.lastOrNull?.split('.').first ?? 'HLS Video'),
      webpageUrl: baseUrl,
      extractor: 'HLS',
      formats: formats,
    );
  }

  Future<List<HlsSegment>> parseMediaPlaylistSegments(
    String playlistUrl, {
    Map<String, String> headers = const {},
  }) async {
    final res = await _client.get(Uri.parse(playlistUrl), headers: headers).timeout(const Duration(seconds: 12));
    if (res.statusCode != 200) throw StateError('Unable to fetch HLS media segments');
    final body = utf8.decode(res.bodyBytes, allowMalformed: true);
    final baseUri = Uri.parse(playlistUrl);
    final lines = const LineSplitter().convert(body);
    final segments = <HlsSegment>[];
    var pendingDuration = 0.0;

    for (final raw in lines) {
      final line = raw.trim();
      if (line.isEmpty) continue;
      if (line.startsWith('#EXTINF:')) {
        pendingDuration = double.tryParse(line.substring(8).split(',').first) ?? 0.0;
      } else if (!line.startsWith('#')) {
        segments.add(
          HlsSegment(
            url: baseUri.resolve(line).toString(),
            durationSeconds: pendingDuration,
          ),
        );
        pendingDuration = 0.0;
      }
    }
    return segments;
  }

  static String _extFromMime(String mime, {required String fallback}) {
    if (mime.contains('mp4') || mime.contains('m4v')) return 'mp4';
    if (mime.contains('webm')) return 'webm';
    if (mime.contains('mpeg')) return 'mp3';
    if (mime.contains('aac') || mime.contains('m4a')) return 'm4a';
    if (mime.contains('quicktime')) return 'mov';
    return fallback;
  }
}

extension _StringFallback on String {
  String ifEmpty(String Function() fallback) => trim().isEmpty ? fallback() : trim();
}
