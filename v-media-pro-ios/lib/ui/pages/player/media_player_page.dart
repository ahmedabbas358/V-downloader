import 'dart:async';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:just_audio/just_audio.dart';
import 'package:path/path.dart' as p;
import 'package:video_player/video_player.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/ambient_lighting.dart';
import '../../../core/utils/format_utils.dart';
import '../../../engine/subtitle_engine.dart';

class MediaPlayerPage extends StatefulWidget {
  const MediaPlayerPage({
    super.key,
    required this.filePath,
    required this.title,
    this.thumbnailUrl = '',
    this.isAudio = false,
  });

  final String filePath;
  final String title;
  final String thumbnailUrl;
  final bool isAudio;

  @override
  State<MediaPlayerPage> createState() => _MediaPlayerPageState();
}

class _MediaPlayerPageState extends State<MediaPlayerPage> {
  VideoPlayerController? _videoCtrl;
  AudioPlayer? _audioCtrl;
  bool _ready = false;
  bool _error = false;
  bool _controlsLocked = false;
  bool _showOverlay = true;
  bool _aspectCover = false;
  double _speed = 1.0;

  Duration _position = Duration.zero;
  Duration _duration = Duration.zero;
  bool _playing = false;

  List<File> _subtitleFiles = const [];
  int _selectedSubIndex = -1;
  List<SubtitleCue> _cues = const [];
  Timer? _tickTimer;

  @override
  void initState() {
    super.initState();
    _initMedia();
  }

  Future<void> _initMedia() async {
    try {
      final file = File(widget.filePath);
      await _discoverSiblingSubtitles(file);

      if (widget.isAudio) {
        final player = AudioPlayer();
        await player.setFilePath(widget.filePath);
        _audioCtrl = player;
        _duration = player.duration ?? Duration.zero;
        player.positionStream.listen((pos) {
          if (mounted) setState(() => _position = pos);
        });
        player.playerStateStream.listen((st) {
          if (mounted) setState(() => _playing = st.playing);
        });
        await player.play();
      } else {
        final ctrl = VideoPlayerController.file(file);
        await ctrl.initialize();
        _videoCtrl = ctrl;
        _duration = ctrl.value.duration;
        ctrl.addListener(() {
          if (!mounted) return;
          setState(() {
            _position = ctrl.value.position;
            _duration = ctrl.value.duration;
            _playing = ctrl.value.isPlaying;
          });
        });
        await ctrl.play();
      }

      if (mounted) setState(() => _ready = true);
    } catch (_) {
      if (mounted) setState(() => _error = true);
    }
  }

  Future<void> _discoverSiblingSubtitles(File mediaFile) async {
    try {
      final dir = mediaFile.parent;
      final base = p.basenameWithoutExtension(mediaFile.path);
      final found = <File>[];
      await for (final ent in dir.list()) {
        if (ent is File) {
          final ext = p.extension(ent.path).toLowerCase();
          if (const {'.srt', '.vtt', '.ass'}.contains(ext) &&
              p.basenameWithoutExtension(ent.path).startsWith(base)) {
            found.add(ent);
          }
        }
      }
      if (found.isNotEmpty) {
        final cues = SubtitleConverter.parseCues(await found.first.readAsString());
        if (mounted) {
          setState(() {
            _subtitleFiles = found;
            _selectedSubIndex = 0;
            _cues = cues;
          });
        }
      }
    } catch (_) {}
  }

  String _currentSubtitleText() {
    if (_selectedSubIndex < 0 || _cues.isEmpty) return '';
    final ms = _position.inMilliseconds;
    for (final c in _cues) {
      if (ms >= c.startMs && ms <= c.endMs) return c.text;
    }
    return '';
  }

  Future<void> _togglePlay() async {
    if (widget.isAudio) {
      if (_playing) {
        await _audioCtrl?.pause();
      } else {
        await _audioCtrl?.play();
      }
    } else {
      if (_playing) {
        await _videoCtrl?.pause();
      } else {
        await _videoCtrl?.play();
      }
    }
  }

  Future<void> _seekBy(Duration delta) async {
    final target = Duration(
      milliseconds: (_position.inMilliseconds + delta.inMilliseconds).clamp(0, _duration.inMilliseconds),
    );
    if (widget.isAudio) {
      await _audioCtrl?.seek(target);
    } else {
      await _videoCtrl?.seekTo(target);
    }
  }

  Future<void> _setSpeed(double s) async {
    _speed = s;
    if (widget.isAudio) {
      await _audioCtrl?.setSpeed(s);
    } else {
      await _videoCtrl?.setPlaybackSpeed(s);
    }
    setState(() {});
  }

  @override
  void dispose() {
    _tickTimer?.cancel();
    _videoCtrl?.dispose();
    _audioCtrl?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final prefs = AppServicesScope.of(context).prefs;
    final subText = _currentSubtitleText();

    return Scaffold(
      backgroundColor: Colors.black,
      body: GestureDetector(
        onTap: () {
          if (!_controlsLocked) setState(() => _showOverlay = !_showOverlay);
        },
        child: AmbientGlowBox(
          enabled: prefs.ambientLighting,
          intensity: prefs.ambientIntensity * 1.25,
          imageUrl: widget.thumbnailUrl,
          borderRadius: 0,
          child: Stack(
            fit: StackFit.expand,
            children: [
              Center(
                child: _error
                    ? Text(s.t('player_error'), style: const TextStyle(color: Colors.white))
                    : !_ready
                        ? const CircularProgressIndicator(color: Colors.white)
                        : widget.isAudio
                            ? Column(
                                mainAxisAlignment: MainAxisAlignment.center,
                                children: [
                                  ClipRRect(
                                    borderRadius: BorderRadius.circular(24),
                                    child: widget.thumbnailUrl.isNotEmpty
                                        ? Image.network(widget.thumbnailUrl, width: 220, height: 220, fit: BoxFit.cover)
                                        : Container(
                                            width: 200,
                                            height: 200,
                                            color: Colors.white12,
                                            child: const Icon(Icons.music_note_rounded, size: 72, color: Colors.white),
                                          ),
                                  ),
                                  const SizedBox(height: 18),
                                  Padding(
                                    padding: const EdgeInsets.symmetric(horizontal: 24),
                                    child: Text(
                                      widget.title,
                                      textAlign: TextAlign.center,
                                      style: const TextStyle(color: Colors.white, fontSize: 18, fontWeight: FontWeight.bold),
                                    ),
                                  ),
                                ],
                              )
                            : FittedBox(
                                fit: _aspectCover ? BoxFit.cover : BoxFit.contain,
                                child: SizedBox(
                                  width: _videoCtrl!.value.size.width,
                                  height: _videoCtrl!.value.size.height,
                                  child: VideoPlayer(_videoCtrl!),
                                ),
                              ),
              ),

              // Live rendered subtitle caption overlay
              if (subText.isNotEmpty)
                Positioned(
                  left: 24,
                  right: 24,
                  bottom: _showOverlay ? 140 : 40,
                  child: Center(
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                      decoration: BoxDecoration(
                        color: Colors.black.withValues(alpha: 0.72),
                        borderRadius: BorderRadius.circular(8),
                      ),
                      child: Text(
                        subText,
                        textAlign: TextAlign.center,
                        style: const TextStyle(color: Colors.white, fontSize: 15, fontWeight: FontWeight.w500),
                      ),
                    ),
                  ),
                ),

              // Lock pill when controls locked
              if (_controlsLocked)
                Positioned(
                  top: MediaQuery.viewPaddingOf(context).top + 12,
                  right: 16,
                  child: FilledButton.tonalIcon(
                    onPressed: () => setState(() {
                      _controlsLocked = false;
                      _showOverlay = true;
                    }),
                    icon: const Icon(Icons.lock_open_rounded),
                    label: Text(s.t('player_unlock')),
                  ),
                ),

              if (_showOverlay && !_controlsLocked)
                Positioned.fill(
                  child: Container(
                    decoration: const BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment.topCenter,
                        end: Alignment.bottomCenter,
                        colors: [Colors.black54, Colors.transparent, Colors.black87],
                      ),
                    ),
                    child: SafeArea(
                      child: Column(
                        children: [
                          Row(
                            children: [
                              IconButton(
                                icon: const Icon(Icons.arrow_back_rounded, color: Colors.white),
                                onPressed: () => Navigator.pop(context),
                              ),
                              Expanded(
                                child: Text(
                                  widget.title,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold),
                                ),
                              ),
                              if (_subtitleFiles.isNotEmpty)
                                PopupMenuButton<int>(
                                  icon: const Icon(Icons.subtitles_outlined, color: Colors.white),
                                  onSelected: (idx) async {
                                    if (idx < 0) {
                                      setState(() {
                                        _selectedSubIndex = -1;
                                        _cues = const [];
                                      });
                                    } else {
                                      final cues = SubtitleConverter.parseCues(
                                        await _subtitleFiles[idx].readAsString(),
                                      );
                                      setState(() {
                                        _selectedSubIndex = idx;
                                        _cues = cues;
                                      });
                                    }
                                  },
                                  itemBuilder: (_) => [
                                    PopupMenuItem(value: -1, child: Text(s.t('no_subtitles'))),
                                    for (var i = 0; i < _subtitleFiles.length; i++)
                                      PopupMenuItem(value: i, child: Text(p.basename(_subtitleFiles[i].path))),
                                  ],
                                ),
                              PopupMenuButton<double>(
                                icon: const Icon(Icons.speed_rounded, color: Colors.white),
                                onSelected: _setSpeed,
                                itemBuilder: (_) => [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
                                    .map((sp) => PopupMenuItem(value: sp, child: Text('${sp}x')))
                                    .toList(),
                              ),
                              if (!widget.isAudio)
                                IconButton(
                                  icon: const Icon(Icons.aspect_ratio_rounded, color: Colors.white),
                                  onPressed: () => setState(() => _aspectCover = !_aspectCover),
                                ),
                              IconButton(
                                icon: const Icon(Icons.lock_outline_rounded, color: Colors.white),
                                onPressed: () => setState(() {
                                  _controlsLocked = true;
                                  _showOverlay = false;
                                }),
                              ),
                            ],
                          ),
                          const Spacer(),
                          Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              IconButton(
                                iconSize: 36,
                                color: Colors.white,
                                icon: const Icon(Icons.replay_10_rounded),
                                onPressed: () => _seekBy(const Duration(seconds: -10)),
                              ),
                              const SizedBox(width: 24),
                              IconButton.filled(
                                iconSize: 44,
                                onPressed: _togglePlay,
                                icon: Icon(_playing ? Icons.pause_rounded : Icons.play_arrow_rounded),
                              ),
                              const SizedBox(width: 24),
                              IconButton(
                                iconSize: 36,
                                color: Colors.white,
                                icon: const Icon(Icons.forward_10_rounded),
                                onPressed: () => _seekBy(const Duration(seconds: 10)),
                              ),
                            ],
                          ),
                          const Spacer(),
                          Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                            child: Row(
                              children: [
                                Text(
                                  FormatUtils.formatDuration(_position.inSeconds),
                                  style: const TextStyle(color: Colors.white, fontSize: 12),
                                ),
                                Expanded(
                                  child: Slider(
                                    value: _duration.inMilliseconds > 0
                                        ? (_position.inMilliseconds / _duration.inMilliseconds).clamp(0.0, 1.0)
                                        : 0.0,
                                    onChanged: (v) {
                                      final ms = (_duration.inMilliseconds * v).round();
                                      if (widget.isAudio) {
                                        _audioCtrl?.seek(Duration(milliseconds: ms));
                                      } else {
                                        _videoCtrl?.seekTo(Duration(milliseconds: ms));
                                      }
                                    },
                                  ),
                                ),
                                Text(
                                  '${FormatUtils.formatDuration(_duration.inSeconds)} · ${_speed}x',
                                  style: const TextStyle(color: Colors.white, fontSize: 12),
                                ),
                              ],
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
