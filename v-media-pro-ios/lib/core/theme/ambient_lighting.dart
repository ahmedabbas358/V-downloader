import 'dart:math' as math;
import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:image/image.dart' as img;

class AmbientColorExtractor {
  AmbientColorExtractor._();

  static final Map<String, (Color, Color)> _cache = {};

  /// Extracts a harmonious primary + secondary glow pair from raw RGBA/image bytes.
  static (Color, Color) extractFromImageBytes(
    Uint8List bytes, {
    required bool isDarkTheme,
    required Color fallback,
  }) {
    final decoded = img.decodeImage(bytes);
    if (decoded == null) return (fallback, fallback);
    final scaled = decoded.width > 40 || decoded.height > 40
        ? img.copyResize(decoded, width: 32, height: 32)
        : decoded;

    final hueWeights = List<double>.filled(18, 0.0);
    final hueColors = List<Color?>.filled(18, null);
    final hueBestWeight = List<double>.filled(18, 0.0);
    var nonNeutral = 0;

    for (var y = 0; y < scaled.height; y++) {
      for (var x = 0; x < scaled.width; x++) {
        final px = scaled.getPixel(x, y);
        if (px.a < 128) continue;
        final c = Color.fromARGB(255, px.r.toInt(), px.g.toInt(), px.b.toInt());
        final hsl = HSLColor.fromColor(c);
        if (hsl.lightness < 0.10 || hsl.lightness > 0.90 || hsl.saturation < 0.14) continue;
        nonNeutral++;
        final bucket = (hsl.hue / 20.0).floor().clamp(0, 17);
        final weight = (hsl.saturation * 1.4) + 0.1;
        hueWeights[bucket] += weight;
        if (weight > hueBestWeight[bucket] || hueColors[bucket] == null) {
          hueBestWeight[bucket] = weight;
          hueColors[bucket] = c;
        }
      }
    }

    if (nonNeutral == 0) return (fallback, fallback);

    var top = 0;
    var second = -1;
    for (var b = 0; b < 18; b++) {
      if (hueWeights[b] > hueWeights[top]) {
        second = top;
        top = b;
      } else if (b != top && (second == -1 || hueWeights[b] > hueWeights[second])) {
        second = b;
      }
    }
    final primaryRaw = hueColors[top] ?? fallback;
    final secondaryRaw =
        (second != -1 && hueWeights[second] > 0 && hueColors[second] != null)
            ? hueColors[second]!
            : primaryRaw;

    return (
      _normalizeGlowColor(primaryRaw, isDarkTheme),
      _normalizeGlowColor(secondaryRaw, isDarkTheme),
    );
  }

  static Color _normalizeGlowColor(Color raw, bool isDarkTheme) {
    final hsl = HSLColor.fromColor(raw);
    return hsl
        .withLightness(isDarkTheme ? hsl.lightness.clamp(0.42, 0.60) : hsl.lightness.clamp(0.62, 0.80))
        .withSaturation(hsl.saturation.clamp(0.45, 0.82))
        .toColor();
  }

  static Future<(Color, Color)> resolveForUrl(
    String? imageUrl, {
    required bool isDarkTheme,
    required Color fallback,
  }) async {
    if (imageUrl == null || imageUrl.trim().isEmpty) return (fallback, fallback);
    final key = '$imageUrl|$isDarkTheme';
    final cached = _cache[key];
    if (cached != null) return cached;

    try {
      final uri = Uri.tryParse(imageUrl.trim());
      if (uri == null || !uri.hasScheme) return (fallback, fallback);
      final res = await http.get(uri).timeout(const Duration(seconds: 4));
      if (res.statusCode == 200 && res.bodyBytes.isNotEmpty) {
        final pair = extractFromImageBytes(
          res.bodyBytes,
          isDarkTheme: isDarkTheme,
          fallback: fallback,
        );
        if (_cache.length >= 64) _cache.remove(_cache.keys.first);
        _cache[key] = pair;
        return pair;
      }
    } catch (_) {}
    return (fallback, fallback);
  }
}

Color normalizeBackdropGlow(Color raw, bool isDark, Color fallbackDark, Color fallbackLight) {
  final hsl = HSLColor.fromColor(raw);
  if (hsl.saturation < 0.08) {
    return isDark ? fallbackDark : fallbackLight;
  }
  return hsl
      .withLightness(isDark ? 0.32 : 0.72)
      .withSaturation(isDark ? hsl.saturation.clamp(0.42, 0.72) : hsl.saturation.clamp(0.32, 0.56))
      .toColor();
}

/// Full-screen seamless ambient backdrop with zero edge seams (`drawCircle` + `clipRect`).
class CinematicAmbientBackdrop extends StatefulWidget {
  const CinematicAmbientBackdrop({
    super.key,
    required this.enabled,
    required this.intensityScale,
    required this.isHighContrast,
    required this.child,
  });

  final bool enabled;
  final double intensityScale;
  final bool isHighContrast;
  final Widget child;

  @override
  State<CinematicAmbientBackdrop> createState() => _CinematicAmbientBackdropState();
}

class _CinematicAmbientBackdropState extends State<CinematicAmbientBackdrop>
    with TickerProviderStateMixin {
  late final AnimationController _driftCtrl;
  late final AnimationController _breathCtrl;

  @override
  void initState() {
    super.initState();
    _driftCtrl = AnimationController(vsync: this, duration: const Duration(seconds: 32));
    _breathCtrl = AnimationController(vsync: this, duration: const Duration(seconds: 22));
    if (widget.enabled) {
      _driftCtrl.repeat();
      _breathCtrl.repeat();
    }
  }

  @override
  void didUpdateWidget(covariant CinematicAmbientBackdrop oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.enabled != oldWidget.enabled) {
      if (widget.enabled) {
        _driftCtrl.repeat();
        _breathCtrl.repeat();
      } else {
        _driftCtrl.stop();
        _breathCtrl.stop();
      }
    }
  }

  @override
  void dispose() {
    _driftCtrl.dispose();
    _breathCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final oledScale = (isDark && widget.isHighContrast) ? 0.48 : 1.0;
    final effIntensity = widget.intensityScale * oledScale;

    final pGlow = normalizeBackdropGlow(scheme.primary, isDark, const Color(0xFF1D438A), const Color(0xFF8AA8FF));
    final sGlow = normalizeBackdropGlow(scheme.secondary, isDark, const Color(0xFF1A5268), const Color(0xFF74C2F8));
    final oGlow = Color.lerp(sGlow, pGlow, 0.38)!;

    return Stack(
      fit: StackFit.expand,
      children: [
        ColoredBox(color: scheme.surface),
        if (widget.enabled)
          Positioned.fill(
            child: RepaintBoundary(
              child: ClipRect(
                child: AnimatedBuilder(
                  animation: Listenable.merge([_driftCtrl, _breathCtrl]),
                  builder: (_, _) {
                    return CustomPaint(
                      painter: _SeamlessAmbientPainter(
                        driftAngle: _driftCtrl.value * math.pi * 2,
                        breathAngle: _breathCtrl.value * math.pi * 2,
                        isDark: isDark,
                        isHighContrast: widget.isHighContrast,
                        intensity: effIntensity,
                        primaryGlow: pGlow,
                        orbitGlow: oGlow,
                      ),
                    );
                  },
                ),
              ),
            ),
          ),
        widget.child,
      ],
    );
  }
}

class _SeamlessAmbientPainter extends CustomPainter {
  _SeamlessAmbientPainter({
    required this.driftAngle,
    required this.breathAngle,
    required this.isDark,
    required this.isHighContrast,
    required this.intensity,
    required this.primaryGlow,
    required this.orbitGlow,
  });

  final double driftAngle;
  final double breathAngle;
  final bool isDark;
  final bool isHighContrast;
  final double intensity;
  final Color primaryGlow;
  final Color orbitGlow;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.width <= 0 || size.height <= 0) return;
    final maxDim = math.max(size.width, size.height);
    final driftX = math.sin(driftAngle) * (size.width * 0.038);
    final driftY = math.cos(driftAngle) * (size.height * 0.028);
    final pulse = 0.90 + 0.20 * math.sin(breathAngle);

    final topAlpha = ((isDark ? 0.36 : 0.14) * intensity * pulse).clamp(0.0, 0.56);
    final orbitAlpha = ((isDark ? 0.26 : 0.11) * intensity * (1.84 - pulse)).clamp(0.0, 0.44);
    final bottomAlpha = ((isDark ? 0.24 : 0.10) * intensity * pulse).clamp(0.0, 0.42);
    final zenithAlpha = ((isDark ? 0.16 : 0.08) * intensity).clamp(0.0, 0.28);

    // Optional studio darkroom vignette (expanded radius prevents rectangular edge seams)
    if (isDark && !isHighContrast) {
      final vignetteRect = Rect.fromLTWH(0, 0, size.width, size.height);
      final vignettePaint = Paint()
        ..shader = RadialGradient(
          center: const Alignment(0.0, -0.04),
          radius: 0.85,
          colors: const [Color(0x5C000000), Colors.transparent],
        ).createShader(vignetteRect);
      canvas.drawRect(vignetteRect, vignettePaint);
    }

    // Zenith top wash
    final zenithRect = Rect.fromLTWH(0, 0, size.width, size.height * 0.32);
    canvas.drawRect(
      zenithRect,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [primaryGlow.withValues(alpha: zenithAlpha), Colors.transparent],
        ).createShader(zenithRect),
    );

    // Draw seamless radial circles directly centered at animated coordinates (zero edge seams!)
    _drawRadialCircle(
      canvas,
      Offset(size.width * 0.16 + driftX, size.height * 0.05 + driftY),
      maxDim * 0.62 * (0.98 + 0.03 * math.sin(breathAngle)),
      primaryGlow,
      topAlpha,
    );
    _drawRadialCircle(
      canvas,
      Offset(size.width * 0.92 - driftY * 0.65, size.height * 0.30 + driftX * 0.55),
      maxDim * 0.48 * (1.01 - 0.025 * math.sin(breathAngle)),
      orbitGlow,
      orbitAlpha,
    );
    _drawRadialCircle(
      canvas,
      Offset(size.width * 0.80 - driftX * 0.9, size.height * 0.93 - driftY * 0.8),
      maxDim * 0.58 * (0.98 + 0.03 * math.sin(breathAngle)),
      primaryGlow,
      bottomAlpha,
    );
  }

  void _drawRadialCircle(Canvas canvas, Offset center, double radius, Color color, double alpha) {
    final rect = Rect.fromCircle(center: center, radius: radius);
    final paint = Paint()
      ..shader = RadialGradient(
        colors: [
          color.withValues(alpha: alpha),
          color.withValues(alpha: alpha * 0.34),
          Colors.transparent,
        ],
      ).createShader(rect);
    canvas.drawCircle(center, radius, paint);
  }

  @override
  bool shouldRepaint(covariant _SeamlessAmbientPainter oldDelegate) =>
      driftAngle != oldDelegate.driftAngle ||
      breathAngle != oldDelegate.breathAngle ||
      intensity != oldDelegate.intensity ||
      primaryGlow != oldDelegate.primaryGlow;
}

/// Thumbnail-reactive cinematic glow container matching Android AmbientGlowBox.
class AmbientGlowBox extends StatefulWidget {
  const AmbientGlowBox({
    super.key,
    required this.enabled,
    required this.intensity,
    required this.imageUrl,
    required this.child,
    this.borderRadius = 22,
  });

  final bool enabled;
  final double intensity;
  final String? imageUrl;
  final Widget child;
  final double borderRadius;

  @override
  State<AmbientGlowBox> createState() => _AmbientGlowBoxState();
}

class _AmbientGlowBoxState extends State<AmbientGlowBox> {
  Color? _primary;
  Color? _secondary;

  @override
  void initState() {
    super.initState();
    _loadColors();
  }

  @override
  void didUpdateWidget(covariant AmbientGlowBox oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.imageUrl != widget.imageUrl || oldWidget.enabled != widget.enabled) {
      _loadColors();
    }
  }

  Future<void> _loadColors() async {
    if (!widget.enabled || (widget.imageUrl ?? '').isEmpty) return;
    final isDark = mounted ? Theme.of(context).brightness == Brightness.dark : true;
    final fallback = mounted ? Theme.of(context).colorScheme.primary : const Color(0xFF93C5FD);
    final (p, s) = await AmbientColorExtractor.resolveForUrl(
      widget.imageUrl,
      isDarkTheme: isDark,
      fallback: fallback,
    );
    if (!mounted) return;
    setState(() {
      _primary = p;
      _secondary = s;
    });
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final p = _primary ?? scheme.primary;
    final s = _secondary ?? scheme.tertiary;
    final pAlpha = ((isDark ? 0.36 : 0.14) * widget.intensity).clamp(0.0, 0.65);
    final sAlpha = ((isDark ? 0.24 : 0.09) * widget.intensity).clamp(0.0, 0.48);

    return ClipRRect(
      borderRadius: BorderRadius.circular(widget.borderRadius),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 650),
        decoration: widget.enabled
            ? BoxDecoration(
                gradient: RadialGradient(
                  center: const Alignment(-0.35, -0.5),
                  radius: 1.35,
                  colors: [
                    p.withValues(alpha: pAlpha),
                    s.withValues(alpha: sAlpha),
                    scheme.surfaceContainerLow.withValues(alpha: 0.35),
                  ],
                ),
              )
            : null,
        child: widget.child,
      ),
    );
  }
}
