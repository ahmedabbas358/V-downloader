import 'dart:convert';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:sqflite/sqflite.dart';
import 'models/media_models.dart';

class StorageRepository {
  StorageRepository._();
  static final StorageRepository instance = StorageRepository._();

  Database? _db;

  Future<Database> _openDb() async {
    if (_db != null) return _db!;
    final supportDir = await getApplicationSupportDirectory();
    final dbPath = p.join(supportDir.path, 'vdl_ios_database.db');
    _db = await openDatabase(
      dbPath,
      version: 1,
      onCreate: (db, _) async {
        await db.execute('''
          CREATE TABLE library_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            uploader TEXT NOT NULL,
            videoUrl TEXT NOT NULL,
            thumbnailUrl TEXT NOT NULL,
            filePath TEXT NOT NULL,
            extractor TEXT NOT NULL,
            durationSeconds INTEGER NOT NULL DEFAULT 0,
            fileSizeBytes INTEGER NOT NULL DEFAULT 0,
            isAudio INTEGER NOT NULL DEFAULT 0,
            isSubtitle INTEGER NOT NULL DEFAULT 0,
            resolutionLabel TEXT NOT NULL DEFAULT '',
            createdAtMs INTEGER NOT NULL DEFAULT 0
          )
        ''');
        await db.execute('''
          CREATE TABLE command_templates (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            template TEXT NOT NULL
          )
        ''');
        await db.execute('''
          CREATE TABLE cookie_profiles (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            url TEXT NOT NULL,
            content TEXT NOT NULL,
            updatedAtMs INTEGER NOT NULL DEFAULT 0
          )
        ''');
        await db.execute('''
          CREATE TABLE playlist_manifests (
            playlistId TEXT PRIMARY KEY,
            playlistUrl TEXT NOT NULL,
            title TEXT NOT NULL,
            completedIdsJson TEXT NOT NULL,
            lastSyncedAtMs INTEGER NOT NULL DEFAULT 0
          )
        ''');

        // Pre-seed helpful Studio Command Templates matching Android presets
        await db.insert('command_templates', {
          'name': 'Studio MP3 Audio + Subtitles',
          'template': '-x --audio-format mp3 --write-subs --sub-langs ar,en',
        });
        await db.insert('command_templates', {
          'name': '720p Fast Archive + SRT',
          'template': '-S res:720 --write-subs --convert-subs srt',
        });
        await db.insert('command_templates', {
          'name': '30s Clip Extractor',
          'template': '--download-sections *00:00-00:30',
        });
      },
    );
    return _db!;
  }

  // ---- Library Items ----
  Future<int> insertLibraryItem(MediaLibraryItem item) async {
    final db = await _openDb();
    return db.insert('library_items', item.toDb(), conflictAlgorithm: ConflictAlgorithm.replace);
  }

  Future<List<MediaLibraryItem>> getLibraryItems() async {
    final db = await _openDb();
    final rows = await db.query('library_items', orderBy: 'createdAtMs DESC, id DESC');
    return rows.map(MediaLibraryItem.fromDb).toList();
  }

  Future<void> deleteLibraryItems(List<int> ids) async {
    if (ids.isEmpty) return;
    final db = await _openDb();
    final placeholders = List.filled(ids.length, '?').join(',');
    await db.delete('library_items', where: 'id IN ($placeholders)', whereArgs: ids);
  }

  Future<String> exportLibraryJson() async {
    final items = await getLibraryItems();
    return const JsonEncoder.withIndent('  ').convert({
      'app': 'V-Media Pro iOS',
      'version': 1,
      'exportedAtMs': DateTime.now().millisecondsSinceEpoch,
      'items': items.map((e) => e.toDb()).toList(),
    });
  }

  Future<int> importLibraryJson(String rawJson) async {
    final decoded = jsonDecode(rawJson) as Map<String, dynamic>;
    final list = (decoded['items'] as List? ?? const []).whereType<Map<String, dynamic>>();
    var count = 0;
    for (final raw in list) {
      final item = MediaLibraryItem.fromDb(raw.map((k, v) => MapEntry(k, v as Object?)));
      await insertLibraryItem(
        MediaLibraryItem(
          title: item.title,
          uploader: item.uploader,
          videoUrl: item.videoUrl,
          thumbnailUrl: item.thumbnailUrl,
          filePath: item.filePath,
          extractor: item.extractor,
          durationSeconds: item.durationSeconds,
          fileSizeBytes: item.fileSizeBytes,
          isAudio: item.isAudio,
          isSubtitle: item.isSubtitle,
          resolutionLabel: item.resolutionLabel,
          createdAtMs: item.createdAtMs,
        ),
      );
      count++;
    }
    return count;
  }

  // ---- Command Templates ----
  Future<List<CommandTemplate>> getTemplates() async {
    final db = await _openDb();
    final rows = await db.query('command_templates', orderBy: 'id DESC');
    return rows.map(CommandTemplate.fromDb).toList();
  }

  Future<int> saveTemplate(CommandTemplate tpl) async {
    final db = await _openDb();
    if (tpl.id != null) {
      await db.update('command_templates', tpl.toDb(), where: 'id = ?', whereArgs: [tpl.id]);
      return tpl.id!;
    }
    return db.insert('command_templates', tpl.toDb());
  }

  Future<void> deleteTemplate(int id) async {
    final db = await _openDb();
    await db.delete('command_templates', where: 'id = ?', whereArgs: [id]);
  }

  // ---- Cookie Profiles ----
  Future<List<CookieProfile>> getCookieProfiles() async {
    final db = await _openDb();
    final rows = await db.query('cookie_profiles', orderBy: 'updatedAtMs DESC');
    return rows.map(CookieProfile.fromDb).toList();
  }

  Future<int> saveCookieProfile(CookieProfile profile) async {
    final db = await _openDb();
    if (profile.id != null) {
      await db.update('cookie_profiles', profile.toDb(), where: 'id = ?', whereArgs: [profile.id]);
      return profile.id!;
    }
    return db.insert('cookie_profiles', profile.toDb());
  }

  Future<void> deleteCookieProfile(int id) async {
    final db = await _openDb();
    await db.delete('cookie_profiles', where: 'id = ?', whereArgs: [id]);
  }

  Future<String> resolveCookieHeaderForUrl(String url) async {
    final host = Uri.tryParse(url)?.host.toLowerCase().replaceFirst('www.', '') ?? '';
    if (host.isEmpty) return '';
    final profiles = await getCookieProfiles();
    for (final pItem in profiles) {
      final pHost = Uri.tryParse(pItem.url)?.host.toLowerCase().replaceFirst('www.', '') ?? '';
      if (pHost.isNotEmpty && (host.contains(pHost) || pHost.contains(host))) {
        return _netscapeOrRawToCookieHeader(pItem.content);
      }
    }
    return '';
  }

  static String _netscapeOrRawToCookieHeader(String raw) {
    final lines = const LineSplitter().convert(raw);
    final pairs = <String>[];
    for (final l in lines) {
      final line = l.trim();
      if (line.isEmpty || line.startsWith('#')) continue;
      final cols = line.split('\t');
      if (cols.length >= 7) {
        pairs.add('${cols[5]}=${cols[6]}');
      } else if (line.contains('=')) {
        pairs.add(line);
      }
    }
    return pairs.join('; ');
  }

  // ---- Playlist Smart Sync Manifests ----
  Future<PlaylistSyncManifest?> getPlaylistManifest(String playlistId) async {
    final db = await _openDb();
    final rows = await db.query(
      'playlist_manifests',
      where: 'playlistId = ?',
      whereArgs: [playlistId],
      limit: 1,
    );
    if (rows.isEmpty) return null;
    return PlaylistSyncManifest.fromDb(rows.first);
  }

  Future<void> upsertPlaylistManifest(PlaylistSyncManifest manifest) async {
    final db = await _openDb();
    await db.insert(
      'playlist_manifests',
      manifest.toDb(),
      conflictAlgorithm: ConflictAlgorithm.replace,
    );
  }

  Future<List<PlaylistSyncManifest>> listPlaylistManifests() async {
    final db = await _openDb();
    final rows = await db.query('playlist_manifests', orderBy: 'lastSyncedAtMs DESC');
    return rows.map(PlaylistSyncManifest.fromDb).toList();
  }
}
