import 'dart:async';
import 'package:flutter/foundation.dart';
import 'download_manager.dart';
import 'models/media_models.dart';

enum CustomTaskRunState { running, completed, canceled, error }

class CustomCommandTaskRecord {
  CustomCommandTaskRecord({
    required this.id,
    required this.url,
    required this.templateName,
    required this.templateArgs,
  }) : startedAtMs = DateTime.now().millisecondsSinceEpoch;

  final int id;
  final String url;
  final String templateName;
  final String templateArgs;
  final int startedAtMs;
  final List<String> logs = [];
  CustomTaskRunState state = CustomTaskRunState.running;
  String? linkedDownloadTaskId;
}

/// Executes custom `yt-dlp` style command templates using our on-device extractor,
/// subtitle orchestrator, and FFmpeg/AVFoundation media processor while streaming live logs.
class CustomCommandEngine extends ChangeNotifier {
  CustomCommandEngine({required this.downloadManager});

  final DownloadManager downloadManager;
  final List<CustomCommandTaskRecord> _tasks = [];
  int _nextId = 1;

  List<CustomCommandTaskRecord> get tasks => List.unmodifiable(_tasks);
  int get runningCount => _tasks.where((t) => t.state == CustomTaskRunState.running).length;

  /// Parses CLI-like arguments cleanly into [DownloadPreferences].
  static DownloadPreferences parseArgsToPreferences(String args, DownloadPreferences base) {
    final extractAudio = RegExp(r'(^|\s)(-x|--extract-audio)(\s|$)').hasMatch(args);
    var audioFmt = base.audioFormat;
    final audMatch = RegExp(r'--audio-format\s+(mp3|m4a)', caseSensitive: false).firstMatch(args);
    if (audMatch != null) {
      audioFmt = audMatch.group(1)!.toLowerCase() == 'mp3'
          ? AudioTargetFormat.mp3
          : AudioTargetFormat.m4a;
    }

    var resolution = base.videoResolution;
    final resMatch = RegExp(r'res:(\d+)|height<=(\d+)').firstMatch(args);
    if (resMatch != null) {
      final h = int.tryParse(resMatch.group(1) ?? resMatch.group(2) ?? '720') ?? 720;
      resolution = switch (h) {
        >= 2160 => 1,
        >= 1440 => 2,
        >= 1080 => 3,
        >= 720 => 4,
        >= 480 => 5,
        _ => 6,
      };
    }

    final writeSubs = RegExp(r'--write-subs?|--write-auto-subs?').hasMatch(args);
    final autoSubs = args.contains('--write-auto-subs') || base.autoSubtitle;
    var subLangs = base.subtitleLanguage;
    final langMatch = RegExp(r'--sub-langs?\s+([^\s]+)').firstMatch(args);
    if (langMatch != null) subLangs = langMatch.group(1)!;

    var subFmt = base.subtitleTargetFormat;
    final convMatch = RegExp(r'--convert-subs?\s+(srt|vtt|ass|lrc)', caseSensitive: false).firstMatch(args);
    if (convMatch != null) {
      subFmt = SubtitleTargetFormat.values.firstWhere(
        (e) => e.ext == convMatch.group(1)!.toLowerCase(),
        orElse: () => SubtitleTargetFormat.srt,
      );
    }

    var clipEnabled = base.videoClip;
    var clipStart = base.clipStart;
    var clipEnd = base.clipEnd;
    final clipMatch = RegExp(r'--download-sections\s+"?\*?([0-9:.]+)-([0-9:.]+)"?').firstMatch(args);
    if (clipMatch != null) {
      clipEnabled = true;
      clipStart = clipMatch.group(1)!;
      clipEnd = clipMatch.group(2)!;
    }

    return base.copyWith(
      extractAudio: extractAudio,
      audioFormat: audioFmt,
      videoResolution: resolution,
      downloadSubtitle: writeSubs || base.downloadSubtitle,
      autoSubtitle: autoSubs,
      subtitleLanguage: subLangs,
      subtitleTargetFormat: subFmt,
      embedSubtitle: args.contains('--embed-subs'),
      videoClip: clipEnabled,
      clipStart: clipStart,
      clipEnd: clipEnd,
    );
  }

  Future<CustomCommandTaskRecord> runTask({
    required String url,
    required CommandTemplate template,
    DownloadPreferences basePreferences = const DownloadPreferences(),
  }) async {
    final record = CustomCommandTaskRecord(
      id: _nextId++,
      url: url.trim(),
      templateName: template.name,
      templateArgs: template.template,
    );
    record.logs.add('[v-media-pro] Starting on-device task: ${template.name}');
    record.logs.add('[args] ${template.template}');
    record.logs.add('[target] ${record.url}');
    _tasks.insert(0, record);
    notifyListeners();

    final prefs = parseArgsToPreferences(template.template, basePreferences);
    unawaited(_driveTaskExecution(record, prefs));
    return record;
  }

  Future<void> _driveTaskExecution(
    CustomCommandTaskRecord record,
    DownloadPreferences prefs,
  ) async {
    record.logs.add(
      '[pipeline] Parsed -> resolution=${VideoResolutionPreset.fromCode(prefs.videoResolution).label}, extractAudio=${prefs.extractAudio}, subs=${prefs.downloadSubtitle} (${prefs.subtitleLanguage}), clip=${prefs.videoClip}',
    );
    notifyListeners();

    await downloadManager.enqueueSingleUrl(record.url, preferences: prefs);
    final linked = downloadManager.tasks.where((t) => t.url.contains(record.url) || record.url.contains(t.url)).firstOrNull;
    record.linkedDownloadTaskId = linked?.id;

    if (linked == null) {
      record.state = CustomTaskRunState.error;
      record.logs.add('[quota] Daily limit reached or unable to enqueue task.');
      notifyListeners();
      return;
    }

    var lastStatus = linked.status;
    var lastProgressBucket = -1;
    while (record.state == CustomTaskRunState.running) {
      await Future<void>.delayed(const Duration(milliseconds: 350));
      if (linked.status != lastStatus) {
        lastStatus = linked.status;
        record.logs.add('[state] ${linked.status.name} — ${linked.title}');
      }
      final bucket = (linked.progress * 10).floor();
      if (linked.status == QueueTaskStatus.running && bucket > lastProgressBucket) {
        lastProgressBucket = bucket;
        record.logs.add('[download] ${(linked.progress * 100).toStringAsFixed(0)}% complete');
      }
      if (linked.status == QueueTaskStatus.completed) {
        record.state = CustomTaskRunState.completed;
        record.logs.add('[done] Saved -> ${linked.outputFilePath ?? "library"}');
        notifyListeners();
        break;
      }
      if (linked.status == QueueTaskStatus.canceled) {
        record.state = CustomTaskRunState.canceled;
        record.logs.add('[canceled] Stopped by user');
        notifyListeners();
        break;
      }
      if (linked.status == QueueTaskStatus.error) {
        record.state = CustomTaskRunState.error;
        record.logs.add('[error] ${linked.errorMessage}');
        notifyListeners();
        break;
      }
      notifyListeners();
    }
  }

  void cancelTask(int id) {
    final rec = _tasks.where((t) => t.id == id).firstOrNull;
    if (rec == null) return;
    rec.state = CustomTaskRunState.canceled;
    rec.logs.add('[canceled] Cancellation requested');
    if (rec.linkedDownloadTaskId != null) {
      downloadManager.cancelTask(rec.linkedDownloadTaskId!);
    }
    notifyListeners();
  }
}
