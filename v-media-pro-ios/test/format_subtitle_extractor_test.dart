import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:v_media_pro/core/utils/url_normalizer.dart';
import 'package:v_media_pro/engine/custom_command_engine.dart';
import 'package:v_media_pro/engine/format_selector_engine.dart';
import 'package:v_media_pro/engine/media_extractor.dart';
import 'package:v_media_pro/engine/models/media_models.dart';
import 'package:v_media_pro/engine/subtitle_engine.dart';

void main() {
  group('FormatSelectorEngine strict preset & tier cap enforcement', () {
    const sampleFormats = [
      StreamFormatInfo(formatId: 'v_2160', ext: 'mp4', url: 'https://ex.com/2160', height: 2160, bitrateBps: 8000000, vcodec: 'vp9', acodec: 'none'),
      StreamFormatInfo(formatId: 'v_1080', ext: 'mp4', url: 'https://ex.com/1080', height: 1080, bitrateBps: 4000000, vcodec: 'avc1', acodec: 'none'),
      StreamFormatInfo(formatId: 'v_720', ext: 'mp4', url: 'https://ex.com/720', height: 720, bitrateBps: 2000000, vcodec: 'avc1', acodec: 'none'),
      StreamFormatInfo(formatId: 'v_480', ext: 'mp4', url: 'https://ex.com/480', height: 480, bitrateBps: 900000, vcodec: 'avc1', acodec: 'aac'),
      StreamFormatInfo(formatId: 'a_m4a', ext: 'm4a', url: 'https://ex.com/a', height: 0, bitrateBps: 192000, vcodec: 'none', acodec: 'aac'),
    ];

    const info = VideoMediaInfo(
      id: 'vid1',
      title: 'Test Video',
      uploader: 'Creator',
      thumbnailUrl: '',
      webpageUrl: 'https://youtube.com/watch?v=dQw4w9WgXcQ',
      extractor: 'youtube',
      formats: sampleFormats,
    );

    test('Preset 720p MUST pick 720p (NOT 4K!) and auto-pair AAC audio for muxing', () {
      const prefs = DownloadPreferences(videoResolution: 4); // 720p
      final sel = FormatSelectorEngine.selectBestMatch(info: info, prefs: prefs, maxHeightCap: 4320);
      expect(sel.videoStream?.formatId, 'v_720');
      expect(sel.audioStream?.formatId, 'a_m4a');
      expect(sel.requiresMux, isTrue);
    });

    test('Free tier 720p cap clamps 2160p request safely to <= 720p', () {
      const prefs = DownloadPreferences(videoResolution: 1); // 2160p requested
      final sel = FormatSelectorEngine.selectBestMatch(info: info, prefs: prefs, maxHeightCap: 720);
      expect(sel.videoStream?.height, lessThanOrEqualTo(720));
      expect(sel.videoStream?.formatId, 'v_720');
    });

    test('Audio extraction picks pure highest-bitrate audio format', () {
      const prefs = DownloadPreferences(extractAudio: true, audioFormat: AudioTargetFormat.mp3);
      final sel = FormatSelectorEngine.selectBestMatch(info: info, prefs: prefs, maxHeightCap: 720);
      expect(sel.videoStream, isNull);
      expect(sel.audioStream?.formatId, 'a_m4a');
      expect(sel.requiresMux, isFalse);
    });
  });

  group('SubtitleConverter VTT/SRT/ASS/LRC & timing shift', () {
    const sampleVtt = '''WEBVTT
Kind: captions
Language: en

00:01.500 --> 00:03.250
Hello cinema world

00:05.000 --> 00:07.100
Second line here
''';

    test('Converts VTT to valid SRT, ASS, and LRC', () {
      final srt = SubtitleConverter.convert(rawContent: sampleVtt, sourceExt: 'vtt', targetExt: 'srt');
      expect(srt, contains('1\n00:00:01,500 --> 00:00:03,250\nHello cinema world'));
      expect(srt, contains('2\n00:00:05,000 --> 00:00:07,100'));

      final ass = SubtitleConverter.convert(rawContent: srt, sourceExt: 'srt', targetExt: 'ass');
      expect(ass, contains('[Script Info]'));
      expect(ass, contains('Dialogue: 0,'));

      final lrc = SubtitleConverter.convert(rawContent: srt, sourceExt: 'srt', targetExt: 'lrc');
      expect(lrc, contains('[00:01.50]Hello cinema world'));
    });

    test('shiftTimestamps adjusts cues accurately without negative underflow', () {
      final srt = SubtitleConverter.convert(rawContent: sampleVtt, sourceExt: 'vtt', targetExt: 'srt');
      final shiftedPlus = SubtitleConverter.shiftTimestamps(srt, 2500);
      expect(shiftedPlus, contains('00:00:04,000 --> 00:00:05,750'));

      final shiftedMinus = SubtitleConverter.shiftTimestamps(srt, -5000);
      expect(shiftedMinus, contains('00:00:00,000 --> 00:00:00,001'));
    });
  });

  group('OnDeviceMediaExtractor HLS & Social HTML + CustomCommandEngine', () {
    test('Parses HLS #EXT-X-STREAM-INF master playlist into multi-quality streams', () async {
      const m3u8 = '''#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
low/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720
hd/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=5500000,RESOLUTION=1920x1080
fhd/index.m3u8
''';
      final ext = OnDeviceMediaExtractor(
        client: MockClient((_) async => http.Response(m3u8, 200)),
      );
      final info = await ext.extractInfo('https://cdn.example.com/live/master.m3u8');
      expect(info.formats.length, 3);
      expect(
        info.formats.any((f) => f.height == 1080 && f.url == 'https://cdn.example.com/live/fhd/index.m3u8'),
        isTrue,
      );
    });

    test('Parses social OpenGraph HTML page cleanly', () {
      const html = '''
      <html><head>
        <meta property="og:title" content="Sunset Timelapse Reel" />
        <meta property="og:image" content="https://cdn.example.com/thumb.jpg" />
        <meta property="og:video" content="https://cdn.example.com/reel_1080.mp4" />
      </head><body></body></html>
      ''';
      final ext = OnDeviceMediaExtractor();
      final info = ext.extractFromHtmlPage(
        url: 'https://www.instagram.com/reel/abc/',
        htmlBody: html,
      );
      expect(info.title, 'Sunset Timelapse Reel');
      expect(info.thumbnailUrl, 'https://cdn.example.com/thumb.jpg');
      expect(info.formats.first.url, 'https://cdn.example.com/reel_1080.mp4');
      expect(info.extractor, 'Instagram');
    });

    test('CustomCommandEngine parses CLI flags into DownloadPreferences accurately', () {
      final parsed = CustomCommandEngine.parseArgsToPreferences(
        '-x --audio-format mp3 -S res:1080 --write-auto-subs --sub-langs ar,en --convert-subs srt --embed-subs --download-sections *00:10-00:45',
        const DownloadPreferences(),
      );
      expect(parsed.extractAudio, isTrue);
      expect(parsed.audioFormat, AudioTargetFormat.mp3);
      expect(parsed.videoResolution, 3); // 1080p
      expect(parsed.downloadSubtitle, isTrue);
      expect(parsed.autoSubtitle, isTrue);
      expect(parsed.subtitleLanguage, 'ar,en');
      expect(parsed.subtitleTargetFormat, SubtitleTargetFormat.srt);
      expect(parsed.embedSubtitle, isTrue);
      expect(parsed.videoClip, isTrue);
      expect(parsed.clipStart, '00:10');
      expect(parsed.clipEnd, '00:45');
    });

    test('SocialMediaUrlNormalizer identifies URLs & strips mobile tracking noise cleanly', () {
      final normalized = SocialMediaUrlNormalizer.normalize(
        'Check this out! https://m.youtube.com/watch?v=abc123&si=trackingTrash!',
      );
      expect(normalized, 'https://m.youtube.com/watch?v=abc123');
      expect(SocialMediaUrlNormalizer.isPlaylistUrl('https://www.youtube.com/playlist?list=PLxyz'), isTrue);
    });
  });
}
