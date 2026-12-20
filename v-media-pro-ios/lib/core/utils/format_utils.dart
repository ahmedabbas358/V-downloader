class FormatUtils {
  FormatUtils._();

  static String formatBytes(int bytes) {
    if (bytes <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB'];
    var val = bytes.toDouble();
    var idx = 0;
    while (val >= 1024 && idx < units.length - 1) {
      val /= 1024;
      idx++;
    }
    return '${val >= 100 ? val.toStringAsFixed(0) : val.toStringAsFixed(1)} ${units[idx]}';
  }

  static String formatSpeed(int bytesPerSec) => '${formatBytes(bytesPerSec)}/s';

  static String formatDuration(int totalSeconds) {
    if (totalSeconds <= 0) return '0:00';
    final d = Duration(seconds: totalSeconds);
    final h = d.inHours;
    final m = d.inMinutes.remainder(60);
    final s = d.inSeconds.remainder(60);
    if (h > 0) {
      return '$h:${m.toString().padLeft(2, '0')}:${s.toString().padLeft(2, '0')}';
    }
    return '$m:${s.toString().padLeft(2, '0')}';
  }

  static double? parseTimestampSeconds(String raw) {
    final cleaned = raw.trim();
    if (cleaned.isEmpty) return null;
    final plain = double.tryParse(cleaned);
    if (plain != null) return plain >= 0 ? plain : null;
    final parts = cleaned.split(':');
    if (parts.length < 2 || parts.length > 3) return null;
    final sec = double.tryParse(parts.last);
    final min = int.tryParse(parts[parts.length - 2]);
    final hr = parts.length == 3 ? int.tryParse(parts.first) : 0;
    if (sec == null || min == null || hr == null) return null;
    if (hr < 0 || min < 0 || min > 59 || sec < 0 || sec >= 60) return null;
    return hr * 3600.0 + min * 60.0 + sec;
  }

  static String sanitizeFilename(String name) {
    final cleaned = name
        .replaceAll(RegExp(r'[\\/:*?"<>|\r\n]+'), '_')
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();
    if (cleaned.isEmpty) return 'v_media_${DateTime.now().millisecondsSinceEpoch}';
    return cleaned.length > 140 ? cleaned.substring(0, 140).trim() : cleaned;
  }

  static String formatDateShort(int epochMs) {
    final dt = DateTime.fromMillisecondsSinceEpoch(epochMs);
    return '${dt.year}-${dt.month.toString().padLeft(2, '0')}-${dt.day.toString().padLeft(2, '0')}';
  }
}
