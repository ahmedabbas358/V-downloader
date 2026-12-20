import 'dart:async';
import 'dart:io';
import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import '../core/utils/format_utils.dart';
import '../core/utils/url_normalizer.dart';
import '../security_billing/daily_quota_engine.dart';
import '../security_billing/entitlement_controller.dart';
import '../security_billing/pro_models.dart';
import 'format_selector_engine.dart';
import 'media_extractor.dart';
import 'media_processor.dart';
import 'models/media_models.dart';
import 'storage_repository.dart';
import 'subtitle_engine.dart';

enum QueueTaskStatus {
  idle,
  fetchingInfo,
  ready,
  running,
  paused,
  completed,
  canceled,
  error,
}

class DownloadTaskEntry {
  DownloadTaskEntry({
    required this.id,
    required this.url,
    required this.preferences,
    this.title = '',
    this.uploader = '',
    this.thumbnailUrl = '',
    this.extractor = '',
    this.durationSeconds = 0,
    this.status = QueueTaskStatus.idle,
    this.progress = 0.0,
    this.speedBytesPerSec = 0,
    this.downloadedBytes = 0,
    this.totalBytes = 0,
    this.outputFilePath,
    this.subtitleFilePaths = const [],
    this.resolutionLabel = '',
    this.playlistId = '',
    this.playlistTitle = '',
    this.playlistIndex = 0,
    this.errorMessage = '',
    this.isSubtitleOnly = false,
  }) : createdAtMs = DateTime.now().millisecondsSinceEpoch;

  final String id;
  final String url;
  final DownloadPreferences preferences;
  final int createdAtMs;

  String title;
  String uploader;
  String thumbnailUrl;
  String extractor;
  int durationSeconds;
  QueueTaskStatus status;
  double progress;
  int speedBytesPerSec;
  int downloadedBytes;
  int totalBytes;
  String? outputFilePath;
  List<String> subtitleFilePaths;
  String resolutionLabel;
  String playlistId;
  String playlistTitle;
  int playlistIndex;
  String errorMessage;
  bool isSubtitleOnly;

  CancelToken? cancelToken;
}

class DownloadManager extends ChangeNotifier {
  DownloadManager({
    required this.entitlementController,
    OnDeviceMediaExtractor? extractor,
    SubtitleOrchestrator? subtitleOrchestrator,
    StorageRepository? storage,
  })  : _extractor = extractor ?? OnDeviceMediaExtractor(),
        _subtitles = subtitleOrchestrator ?? SubtitleOrchestrator(),
        _storage = storage ?? StorageRepository.instance;

  final EntitlementController entitlementController;
  final OnDeviceMediaExtractor _extractor;
  final SubtitleOrchestrator _subtitles;
  final StorageRepository _storage;
  final Dio _dio = Dio();

  final List<DownloadTaskEntry> _tasks = [];
  bool _allowCellularOnce = false;
  int _activeCount = 0;

  List<DownloadTaskEntry> get tasks => List.unmodifiable(_tasks);
  int get activeCount => _activeCount;

  Future<Directory> getDownloadsDirectory() async {
    // Documents directory is surfaced directly in iOS Files app (`UIFileSharingEnabled = true`)
    final docs = await getApplicationDocumentsDirectory();
    final dir = Directory(p.join(docs.path, 'Downloads'));
    await dir.create(recursive: true);
    return dir;
  }

  Future<bool> isOnMeteredCellular() async {
    try {
      final results = await Connectivity().checkConnectivity();
      return results.contains(ConnectivityResult.mobile) &&
          !results.contains(ConnectivityResult.wifi) &&
          !results.contains(ConnectivityResult.ethernet);
    } catch (_) {
      return false;
    }
  }

  void allowCellularOnceAndProcess() {
    _allowCellularOnce = true;
    _processQueue();
  }

  Future<QuotaDecision> enqueueSingleUrl(
    String url, {
    required DownloadPreferences preferences,
    String playlistId = '',
    String playlistTitle = '',
    int playlistIndex = 0,
    String preTitle = '',
  }) async {
    final resource =
        preferences.skipDownloadSubtitleOnly ? QuotaResource.subtitle : QuotaResource.download;
    final decision = await entitlementController.tryConsumeDailyQuota(resource);
    if (decision is QuotaExceeded) {
      return decision;
    }

    final cleanUrl = SocialMediaUrlNormalizer.normalize(url);
    final task = DownloadTaskEntry(
      id: '${DateTime.now().microsecondsSinceEpoch}_${_tasks.length}',
      url: cleanUrl,
      preferences: preferences,
      title: preTitle.isNotEmpty ? preTitle : cleanUrl,
      extractor: SocialMediaUrlNormalizer.detectExtractorName(cleanUrl),
      playlistId: playlistId,
      playlistTitle: playlistTitle,
      playlistIndex: playlistIndex,
      isSubtitleOnly: preferences.skipDownloadSubtitleOnly,
    );
    _tasks.insert(0, task);
    notifyListeners();
    unawaited(_processQueue());
    return decision;
  }

  Future<QuotaDecision> enqueuePlaylistItems({
    required PlaylistMetadata playlist,
    required List<PlaylistItemEntry> selectedItems,
    required DownloadPreferences preferences,
  }) async {
    if (selectedItems.isEmpty) {
      return const QuotaAllowed(usedAfter: 0, limit: 1);
    }
    final decision = await entitlementController.tryConsumeDailyQuota(
      QuotaResource.playlistItem,
      amount: selectedItems.length,
    );
    if (decision is QuotaExceeded) return decision;

    for (final item in selectedItems.reversed) {
      final task = DownloadTaskEntry(
        id: '${DateTime.now().microsecondsSinceEpoch}_${item.id}',
        url: item.url,
        preferences: preferences,
        title: item.title,
        uploader: item.uploader,
        thumbnailUrl: item.thumbnailUrl,
        extractor: 'YouTube',
        durationSeconds: item.durationSeconds,
        playlistId: playlist.id,
        playlistTitle: playlist.title,
        playlistIndex: item.index,
        isSubtitleOnly: preferences.skipDownloadSubtitleOnly,
      );
      _tasks.insert(0, task);
    }
    notifyListeners();
    unawaited(_processQueue());
    return decision;
  }

  /// Smart Differential Playlist Sync: only downloads missing videos not yet completed in manifest.
  Future<({int total, int added, QuotaDecision decision})> syncPlaylistSmart(
    String playlistUrl, {
    required DownloadPreferences preferences,
  }) async {
    final playlist = await _extractor.extractPlaylist(playlistUrl);
    final manifest = await _storage.getPlaylistManifest(playlist.id);
    final completedIds = manifest?.completedVideoIds ?? <String>{};

    final missing = playlist.items.where((it) => !completedIds.contains(it.id)).toList();
    if (missing.isEmpty) {
      await _storage.upsertPlaylistManifest(
        PlaylistSyncManifest(
          playlistId: playlist.id,
          playlistUrl: playlist.webpageUrl,
          title: playlist.title,
          completedVideoIds: completedIds,
          lastSyncedAtMs: DateTime.now().millisecondsSinceEpoch,
        ),
      );
      return (
        total: playlist.items.length,
        added: 0,
        decision: const QuotaAllowed(usedAfter: 0, limit: 1),
      );
    }

    final decision = await enqueuePlaylistItems(
      playlist: playlist,
      selectedItems: missing,
      preferences: preferences,
    );
    return (total: playlist.items.length, added: decision is QuotaAllowed ? missing.length : 0, decision: decision);
  }

  Future<void> _processQueue() async {
    final maxConcurrent = entitlementController.activeMaxConcurrentDownloads(2);
    while (_activeCount < maxConcurrent) {
      final nextIndex = _tasks.indexWhere((t) => t.status == QueueTaskStatus.idle);
      if (nextIndex < 0) break;
      final task = _tasks[nextIndex];

      if (!task.preferences.cellularAllowed && !_allowCellularOnce) {
        if (await isOnMeteredCellular()) {
          task.status = QueueTaskStatus.paused;
          task.errorMessage = 'Metered cellular connection';
          notifyListeners();
          break;
        }
      }

      _activeCount++;
      unawaited(_executeTask(task));
    }
  }

  Future<void> _executeTask(DownloadTaskEntry task) async {
    try {
      task.status = QueueTaskStatus.fetchingInfo;
      task.errorMessage = '';
      task.cancelToken = CancelToken();
      notifyListeners();

      final cookieHeader = await _storage.resolveCookieHeaderForUrl(task.url);
      final info = await _extractor.extractInfo(task.url, cookieHeader: cookieHeader);
      task.title = info.title;
      task.uploader = info.uploader;
      task.thumbnailUrl = info.thumbnailUrl;
      task.extractor = info.extractor;
      task.durationSeconds = info.durationSeconds;
      task.status = QueueTaskStatus.running;
      notifyListeners();

      final destDir = await getDownloadsDirectory();
      final prefix = (task.preferences.playlistNumbering && task.playlistIndex > 0)
          ? '${task.playlistIndex.toString().padLeft(2, "0")} - '
          : '';
      final safeBase = FormatUtils.sanitizeFilename('$prefix${info.title}');

      // Subtitles fast-path
      List<File> downloadedSubs = const [];
      if (task.preferences.downloadSubtitle || task.preferences.skipDownloadSubtitleOnly) {
        downloadedSubs = await _subtitles.downloadTracks(
          info: info,
          prefs: task.preferences,
          destinationDir: destDir,
          baseFilename: safeBase,
        );
        task.subtitleFilePaths = downloadedSubs.map((f) => f.path).toList();
      }

      if (task.preferences.skipDownloadSubtitleOnly) {
        task.progress = 1.0;
        task.status = QueueTaskStatus.completed;
        if (downloadedSubs.isNotEmpty) {
          task.outputFilePath = downloadedSubs.first.path;
          await _storage.insertLibraryItem(
            MediaLibraryItem(
              title: info.title,
              uploader: info.uploader,
              videoUrl: task.url,
              thumbnailUrl: info.thumbnailUrl,
              filePath: downloadedSubs.first.path,
              extractor: info.extractor,
              fileSizeBytes: await downloadedSubs.first.length(),
              isSubtitle: true,
              resolutionLabel: 'Subtitles (${downloadedSubs.length})',
              createdAtMs: DateTime.now().millisecondsSinceEpoch,
            ),
          );
        }
        notifyListeners();
        return;
      }

      final selection = FormatSelectorEngine.selectBestMatch(
        info: info,
        prefs: task.preferences,
        maxHeightCap: entitlementController.activeMaxVideoHeight(),
      );

      final tmpDir = await getTemporaryDirectory();
      File finalOutFile;

      if (selection.videoStream != null && selection.videoStream!.isHls) {
        // On-device HLS segment download & remux
        final hlsStream = selection.videoStream!;
        final segs = await _extractor.parseMediaPlaylistSegments(hlsStream.url, headers: hlsStream.headers);
        final segFiles = <File>[];
        for (var i = 0; i < segs.length; i++) {
          if (task.cancelToken?.isCancelled == true) {
            throw DioException.requestCancelled(requestOptions: RequestOptions(path: task.url), reason: 'Canceled');
          }
          final segFile = File(p.join(tmpDir.path, '${task.id}_seg_$i.ts'));
          await _dio.download(
            segs[i].url,
            segFile.path,
            cancelToken: task.cancelToken,
            options: Options(headers: hlsStream.headers),
          );
          segFiles.add(segFile);
          task.progress = (i + 1) / segs.length * 0.92;
          notifyListeners();
        }
        final target = File(p.join(destDir.path, '$safeBase.mp4'));
        finalOutFile = await MediaProcessor.remuxHlsSegments(segments: segFiles, outputFile: target);
        for (final f in segFiles) {
          if (await f.exists()) await f.delete();
        }
        task.resolutionLabel = '${hlsStream.height}p HLS';
      } else if (task.preferences.extractAudio) {
        final aud = selection.audioStream ?? selection.videoStream;
        if (aud == null) throw StateError('No audio stream found');
        final tmpAudio = File(p.join(tmpDir.path, '${task.id}_aud.${aud.ext}'));
        await _downloadWithResume(aud.url, tmpAudio, task, headers: aud.headers);

        final targetExt = task.preferences.audioFormat.ext;
        final desired = File(p.join(destDir.path, '$safeBase.$targetExt'));
        finalOutFile = await MediaProcessor.convertAudio(
          inputFile: tmpAudio,
          targetExt: targetExt,
          outputFile: desired,
        );
        if (await tmpAudio.exists()) await tmpAudio.delete();
        task.resolutionLabel = targetExt.toUpperCase();
      } else if (selection.requiresMux && selection.videoStream != null && selection.audioStream != null) {
        final vid = selection.videoStream!;
        final aud = selection.audioStream!;
        final tmpVid = File(p.join(tmpDir.path, '${task.id}_v.${vid.ext}'));
        final tmpAud = File(p.join(tmpDir.path, '${task.id}_a.${aud.ext}'));
        await _downloadWithResume(vid.url, tmpVid, task, headers: vid.headers, scaleStart: 0.0, scaleSpan: 0.72);
        await _downloadWithResume(aud.url, tmpAud, task, headers: aud.headers, scaleStart: 0.72, scaleSpan: 0.20);
        task.progress = 0.94;
        notifyListeners();

        final desired = File(p.join(destDir.path, '$safeBase.mp4'));
        finalOutFile = await MediaProcessor.muxVideoAndAudio(
          videoFile: tmpVid,
          audioFile: tmpAud,
          outputFile: desired,
        );
        if (await tmpVid.exists()) await tmpVid.delete();
        if (await tmpAud.exists()) await tmpAud.delete();
        task.resolutionLabel = '${vid.height}p';
      } else {
        final vid = selection.videoStream ?? selection.audioStream;
        if (vid == null) throw StateError('No downloadable stream resolved');
        final desired = await MediaProcessor.resolveUniqueFile(
          File(p.join(destDir.path, '$safeBase.${vid.ext}')),
        );
        await _downloadWithResume(vid.url, desired, task, headers: vid.headers);
        finalOutFile = desired;
        task.resolutionLabel = vid.height > 0 ? '${vid.height}p' : vid.ext.toUpperCase();
      }

      // Optional subtitle embedding
      if (task.preferences.embedSubtitle && downloadedSubs.isNotEmpty && !task.preferences.extractAudio) {
        final embeddedOut = File(p.join(destDir.path, '${safeBase}_sub.mp4'));
        finalOutFile = await MediaProcessor.embedSubtitles(
          videoFile: finalOutFile,
          subtitleFiles: downloadedSubs,
          outputFile: embeddedOut,
        );
        if (!task.preferences.keepSubtitleFiles) {
          for (final sf in downloadedSubs) {
            if (await sf.exists()) await sf.delete();
          }
        }
      }

      // Optional clip trimming
      if (task.preferences.videoClip) {
        final clipExt = p.extension(finalOutFile.path).replaceFirst('.', '');
        final clipTarget = File(p.join(destDir.path, '${safeBase}_clip.$clipExt'));
        finalOutFile = await MediaProcessor.trimMediaLossless(
          inputFile: finalOutFile,
          startTimestamp: task.preferences.clipStart,
          endTimestamp: task.preferences.clipEnd,
          outputFile: clipTarget,
        );
      }

      if (task.preferences.saveToPhotos && !task.preferences.extractAudio) {
        await VdlIosNative.saveToPhotos(finalOutFile.path, isVideo: true);
      }

      task.outputFilePath = finalOutFile.path;
      task.totalBytes = await finalOutFile.length();
      task.progress = 1.0;
      task.status = QueueTaskStatus.completed;

      await _storage.insertLibraryItem(
        MediaLibraryItem(
          title: info.title,
          uploader: info.uploader,
          videoUrl: task.url,
          thumbnailUrl: info.thumbnailUrl,
          filePath: finalOutFile.path,
          extractor: info.extractor,
          durationSeconds: info.durationSeconds,
          fileSizeBytes: task.totalBytes,
          isAudio: task.preferences.extractAudio,
          resolutionLabel: task.resolutionLabel,
          createdAtMs: DateTime.now().millisecondsSinceEpoch,
        ),
      );

      if (task.playlistId.isNotEmpty) {
        final prev = await _storage.getPlaylistManifest(task.playlistId);
        final updatedSet = {...(prev?.completedVideoIds ?? <String>{}), info.id};
        await _storage.upsertPlaylistManifest(
          PlaylistSyncManifest(
            playlistId: task.playlistId,
            playlistUrl: prev?.playlistUrl ?? '',
            title: prev?.title ?? task.playlistTitle,
            completedVideoIds: updatedSet,
            lastSyncedAtMs: DateTime.now().millisecondsSinceEpoch,
          ),
        );
      }
      notifyListeners();
    } on DioException catch (e) {
      if (CancelToken.isCancel(e)) {
        if (task.status != QueueTaskStatus.paused) {
          task.status = QueueTaskStatus.canceled;
        }
      } else {
        task.status = QueueTaskStatus.error;
        task.errorMessage = 'Download failed cleanly. Retry to resume.';
      }
      notifyListeners();
    } catch (_) {
      task.status = QueueTaskStatus.error;
      task.errorMessage = 'Unable to extract or process this link right now.';
      notifyListeners();
    } finally {
      _activeCount = (_activeCount - 1).clamp(0, 999);
      unawaited(_processQueue());
    }
  }

  Future<void> _downloadWithResume(
    String url,
    File targetFile,
    DownloadTaskEntry task, {
    Map<String, String> headers = const {},
    double scaleStart = 0.0,
    double scaleSpan = 1.0,
  }) async {
    await targetFile.parent.create(recursive: true);
    final existingLen = await targetFile.exists() ? await targetFile.length() : 0;
    var lastTime = DateTime.now().millisecondsSinceEpoch;
    var lastBytes = existingLen;

    await _dio.download(
      url,
      targetFile.path,
      cancelToken: task.cancelToken,
      deleteOnError: false,
      options: Options(
        headers: {
          'User-Agent': OnDeviceMediaExtractor.defaultUserAgent,
          ...headers,
          if (existingLen > 0) 'Range': 'bytes=$existingLen-',
        },
      ),
      onReceiveProgress: (received, total) {
        final effectiveTotal = total > 0 ? existingLen + total : 0;
        final effectiveDone = existingLen + received;
        task.downloadedBytes = effectiveDone;
        if (effectiveTotal > 0) {
          task.totalBytes = effectiveTotal;
          task.progress = (scaleStart + (effectiveDone / effectiveTotal) * scaleSpan).clamp(0.0, 0.99);
        }
        final now = DateTime.now().millisecondsSinceEpoch;
        final dt = now - lastTime;
        if (dt >= 400) {
          task.speedBytesPerSec = (((effectiveDone - lastBytes) * 1000) ~/ dt).clamp(0, 1 << 30);
          lastTime = now;
          lastBytes = effectiveDone;
          notifyListeners();
        }
      },
    );
  }

  void pauseTask(String id) {
    final task = _tasks.where((t) => t.id == id).firstOrNull;
    if (task == null) return;
    task.status = QueueTaskStatus.paused;
    task.cancelToken?.cancel('Paused');
    notifyListeners();
  }

  void cancelTask(String id) {
    final task = _tasks.where((t) => t.id == id).firstOrNull;
    if (task == null) return;
    task.status = QueueTaskStatus.canceled;
    task.cancelToken?.cancel('Canceled');
    notifyListeners();
  }

  void resumeOrRetryTask(String id) {
    final task = _tasks.where((t) => t.id == id).firstOrNull;
    if (task == null) return;
    task.status = QueueTaskStatus.idle;
    task.errorMessage = '';
    notifyListeners();
    unawaited(_processQueue());
  }

  void pauseAll() {
    for (final t in _tasks) {
      if (t.status == QueueTaskStatus.running ||
          t.status == QueueTaskStatus.fetchingInfo ||
          t.status == QueueTaskStatus.idle) {
        t.status = QueueTaskStatus.paused;
        t.cancelToken?.cancel('PauseAll');
      }
    }
    notifyListeners();
  }

  void resumeAll() {
    for (final t in _tasks) {
      if (t.status == QueueTaskStatus.paused) {
        t.status = QueueTaskStatus.idle;
      }
    }
    notifyListeners();
    unawaited(_processQueue());
  }

  Future<void> deleteTask(String id, {bool removeFile = false}) async {
    final idx = _tasks.indexWhere((t) => t.id == id);
    if (idx < 0) return;
    final task = _tasks[idx];
    task.cancelToken?.cancel('Deleted');
    if (removeFile && task.outputFilePath != null) {
      final f = File(task.outputFilePath!);
      if (await f.exists()) await f.delete();
    }
    _tasks.removeAt(idx);
    notifyListeners();
  }
}
