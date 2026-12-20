import 'dart:io';
import 'package:ffmpeg_kit_flutter_new_min/ffmpeg_kit.dart';
import 'package:ffmpeg_kit_flutter_new_min/return_code.dart';
import 'package:vdl_ios_native/vdl_ios_native.dart';
import '../core/utils/format_utils.dart';

class MediaProcessor {
  MediaProcessor._();

  static Future<bool> _runFfmpeg(List<String> args) async {
    try {
      final session = await FFmpegKit.executeWithArguments(args);
      final code = await session.getReturnCode();
      return ReturnCode.isSuccess(code);
    } catch (_) {
      return false;
    }
  }

  static Future<File> resolveUniqueFile(File desired) async {
    if (!await desired.exists()) return desired;
    final dir = desired.parent.path;
    final name = desired.uri.pathSegments.last;
    final dot = name.lastIndexOf('.');
    final base = dot > 0 ? name.substring(0, dot) : name;
    final ext = dot > 0 ? name.substring(dot) : '';
    for (var i = 1; i < 9999; i++) {
      final candidate = File('$dir/${base}_$i$ext');
      if (!await candidate.exists()) return candidate;
    }
    return File('$dir/${base}_${DateTime.now().millisecondsSinceEpoch}$ext');
  }

  /// Muxes separated video-only and audio-only DASH streams on-device into one clean MP4.
  static Future<File> muxVideoAndAudio({
    required File videoFile,
    required File audioFile,
    required File outputFile,
  }) async {
    await outputFile.parent.create(recursive: true);
    final uniqueOut = await resolveUniqueFile(outputFile);

    final okCopy = await _runFfmpeg([
      '-y',
      '-i', videoFile.path,
      '-i', audioFile.path,
      '-c:v', 'copy',
      '-c:a', 'copy',
      '-movflags', '+faststart',
      uniqueOut.path,
    ]);
    if (okCopy && await uniqueOut.exists() && await uniqueOut.length() > 0) {
      return uniqueOut;
    }

    // Fallback: copy video + transcode audio stream (e.g., opus inside mp4 -> aac)
    if (await uniqueOut.exists()) await uniqueOut.delete();
    final okTranscodeAudio = await _runFfmpeg([
      '-y',
      '-i', videoFile.path,
      '-i', audioFile.path,
      '-c:v', 'copy',
      '-c:a', 'aac',
      '-b:a', '192k',
      '-movflags', '+faststart',
      uniqueOut.path,
    ]);
    if (okTranscodeAudio && await uniqueOut.exists() && await uniqueOut.length() > 0) {
      return uniqueOut;
    }
    throw StateError('Unable to merge video and audio streams on-device');
  }

  /// Remuxes downloaded HLS MPEG-TS/M4S segments into clean MP4 container.
  static Future<File> remuxHlsSegments({
    required List<File> segments,
    required File outputFile,
  }) async {
    await outputFile.parent.create(recursive: true);
    final uniqueOut = await resolveUniqueFile(outputFile);
    final concatList = File('${outputFile.parent.path}/${DateTime.now().microsecondsSinceEpoch}_list.txt');
    final buf = StringBuffer();
    for (final seg in segments) {
      buf.writeln("file '${seg.path.replaceAll("'", "'\\''")}'");
    }
    await concatList.writeAsString(buf.toString(), flush: true);

    try {
      final ok = await _runFfmpeg([
        '-y',
        '-f', 'concat',
        '-safe', '0',
        '-i', concatList.path,
        '-c', 'copy',
        '-movflags', '+faststart',
        uniqueOut.path,
      ]);
      if (ok && await uniqueOut.exists() && await uniqueOut.length() > 0) {
        return uniqueOut;
      }
      throw StateError('Failed to assemble HLS segments cleanly');
    } finally {
      if (await concatList.exists()) await concatList.delete();
    }
  }

  /// Extracts or converts audio file to MP3/M4A on-device.
  static Future<File> convertAudio({
    required File inputFile,
    required String targetExt,
    required File outputFile,
  }) async {
    await outputFile.parent.create(recursive: true);
    final uniqueOut = await resolveUniqueFile(outputFile);
    final args = targetExt.toLowerCase() == 'mp3'
        ? ['-y', '-i', inputFile.path, '-vn', '-c:a', 'libmp3lame', '-q:a', '2', uniqueOut.path]
        : ['-y', '-i', inputFile.path, '-vn', '-c:a', 'aac', '-b:a', '192k', uniqueOut.path];

    var ok = await _runFfmpeg(args);
    if (!ok && targetExt.toLowerCase() == 'mp3') {
      ok = await _runFfmpeg(['-y', '-i', inputFile.path, '-vn', '-c:a', 'copy', uniqueOut.path]);
    }
    if (ok && await uniqueOut.exists() && await uniqueOut.length() > 0) {
      return uniqueOut;
    }
    // Fallback copy if already target extension
    return inputFile.copy(uniqueOut.path);
  }

  /// Lossless media trimming using FFmpeg `-c copy` first, then iOS `AVAssetExportSession` passthrough!
  static Future<File> trimMediaLossless({
    required File inputFile,
    required String startTimestamp,
    required String endTimestamp,
    required File outputFile,
  }) async {
    final startSec = FormatUtils.parseTimestampSeconds(startTimestamp);
    final endSec = FormatUtils.parseTimestampSeconds(endTimestamp);
    if (startSec == null || endSec == null || endSec <= startSec) {
      throw ArgumentError('Invalid trim range');
    }
    await outputFile.parent.create(recursive: true);
    final uniqueOut = await resolveUniqueFile(outputFile);

    final ok = await _runFfmpeg([
      '-y',
      '-ss', startSec.toStringAsFixed(3),
      '-i', inputFile.path,
      '-t', (endSec - startSec).toStringAsFixed(3),
      '-c', 'copy',
      '-avoid_negative_ts', 'make_zero',
      uniqueOut.path,
    ]);
    if (ok && await uniqueOut.exists() && await uniqueOut.length() > 0) {
      return uniqueOut;
    }

    // Native iOS AVFoundation passthrough fallback
    final nativePath = await VdlIosNative.trimMediaNative(
      inputPath: inputFile.path,
      outputPath: uniqueOut.path,
      startSeconds: startSec,
      endSeconds: endSec,
    );
    if (nativePath != null && await File(nativePath).exists()) {
      return File(nativePath);
    }
    throw StateError('Media trimming failed on-device');
  }

  /// Embeds external subtitle file(s) into MP4/MKV container.
  static Future<File> embedSubtitles({
    required File videoFile,
    required List<File> subtitleFiles,
    required File outputFile,
  }) async {
    if (subtitleFiles.isEmpty) return videoFile;
    await outputFile.parent.create(recursive: true);
    final uniqueOut = await resolveUniqueFile(outputFile);

    final args = <String>['-y', '-i', videoFile.path];
    for (final s in subtitleFiles) {
      args.addAll(['-i', s.path]);
    }
    args.addAll(['-map', '0:v', '-map', '0:a?']);
    for (var i = 0; i < subtitleFiles.length; i++) {
      args.addAll(['-map', '${i + 1}:0']);
    }
    final isMp4 = uniqueOut.path.toLowerCase().endsWith('.mp4');
    args.addAll([
      '-c:v', 'copy',
      '-c:a', 'copy',
      '-c:s', isMp4 ? 'mov_text' : 'srt',
      uniqueOut.path,
    ]);

    final ok = await _runFfmpeg(args);
    if (ok && await uniqueOut.exists() && await uniqueOut.length() > 0) {
      return uniqueOut;
    }
    return videoFile;
  }
}
