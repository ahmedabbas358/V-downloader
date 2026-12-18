package com.junkfood.seal.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.junkfood.seal.ui.common.LocalAmbientIntensity
import com.junkfood.seal.ui.common.LocalAmbientLighting
import com.junkfood.seal.ui.common.LocalDarkTheme
import io.material.hct.Hct
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * YouTube-style Ambient Mode (Cinematic Lighting) color extraction & radial bloom surface.
 * Works on all Android API levels (24+) by extracting dominant/vibrant hues via HCT
 * and painting smooth, theme-aware radial gradients behind media containers.
 */
object AmbientColorExtractor {

    private val colorCache = LruCache<String, Pair<Int, Int>>(64)

    /**
     * Pure JVM-testable pixel analyzer returning a (primaryGlowArgb, secondaryGlowArgb) pair
     * whose tone is clamped for readable contrast in both dark and light modes.
     */
    internal fun extractDominantAmbientPairFromPixels(
        pixels: IntArray,
        isDarkTheme: Boolean,
        fallbackColorArgb: Int,
    ): Pair<Int, Int> {
        if (pixels.isEmpty()) return fallbackColorArgb to fallbackColorArgb

        // 18 hue buckets (20 degrees each) scored by chromatic prominence
        val hueWeights = FloatArray(18)
        val hueWeightedArgbs = IntArray(18)
        val hueBestScore = FloatArray(18)
        var nonNeutralCount = 0

        val step = (pixels.size / 400).coerceAtLeast(1)
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            i += step
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue

            val hct = Hct.fromInt(argb)
            if (hct.tone < 10.0 || hct.tone > 92.0 || hct.chroma < 10.0) continue

            nonNeutralCount++
            val bucket = ((hct.hue / 20.0).toInt()).coerceIn(0, 17)
            val weight = (hct.chroma.toFloat() * 1.25f) + 6f
            hueWeights[bucket] += weight
            if (weight > hueBestScore[bucket] || hueWeightedArgbs[bucket] == 0) {
                hueBestScore[bucket] = weight
                hueWeightedArgbs[bucket] = argb
            }
        }

        if (nonNeutralCount == 0) {
            return fallbackColorArgb to fallbackColorArgb
        }

        var topBucket = 0
        var secondBucket = -1
        for (b in 0 until 18) {
            if (hueWeights[b] > hueWeights[topBucket]) {
                secondBucket = topBucket
                topBucket = b
            } else if (b != topBucket && (secondBucket == -1 || hueWeights[b] > hueWeights[secondBucket])) {
                secondBucket = b
            }
        }

        val primaryRaw = hueWeightedArgbs[topBucket].takeIf { it != 0 } ?: fallbackColorArgb
        val secondaryRaw =
            if (secondBucket != -1 && hueWeights[secondBucket] > 0f && hueWeightedArgbs[secondBucket] != 0) {
                hueWeightedArgbs[secondBucket]
            } else {
                primaryRaw
            }

        return normalizeGlowArgb(primaryRaw, isDarkTheme) to normalizeGlowArgb(secondaryRaw, isDarkTheme)
    }

    private fun normalizeGlowArgb(rawArgb: Int, isDarkTheme: Boolean): Int {
        val hct = Hct.fromInt(rawArgb)
        val targetTone = if (isDarkTheme) hct.tone.coerceIn(46.0, 62.0) else hct.tone.coerceIn(68.0, 84.0)
        val targetChroma = if (isDarkTheme) hct.chroma.coerceIn(32.0, 56.0) else hct.chroma.coerceIn(28.0, 58.0)
        return Hct.from(hct.hue, targetChroma, targetTone).toInt()
    }

    internal suspend fun resolveAmbientPair(
        context: Context,
        model: Any?,
        isDarkTheme: Boolean,
        fallbackArgb: Int,
        videoPositionMs: Long? = null,
    ): Pair<Int, Int> {
        if (model == null) return fallbackArgb to fallbackArgb
        val modelKey = model.toString()
        if (modelKey.isBlank()) return fallbackArgb to fallbackArgb
        val posBucket = videoPositionMs?.div(3000L)?.coerceAtLeast(0L)
        val cacheKey = "$modelKey|$isDarkTheme|${posBucket ?: "static"}"
        colorCache.get(cacheKey)?.let { return it }

        val (bitmap, isOwned) = withContext(Dispatchers.IO) {
            loadSampleBitmap(context, model, videoPositionMs)
        } ?: return fallbackArgb to fallbackArgb

        val pair = withContext(Dispatchers.Default) {
            try {
                runCatching {
                    val scaled =
                        if (bitmap.width > 40 || bitmap.height > 40) {
                            Bitmap.createScaledBitmap(bitmap, 32, 32, true)
                        } else {
                            bitmap
                        }
                    val pixels = IntArray(scaled.width * scaled.height)
                    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                    if (scaled !== bitmap) scaled.recycle()
                    extractDominantAmbientPairFromPixels(pixels, isDarkTheme, fallbackArgb)
                }.getOrDefault(fallbackArgb to fallbackArgb)
            } finally {
                if (isOwned && !bitmap.isRecycled) {
                    runCatching { bitmap.recycle() }
                }
            }
        }

        colorCache.put(cacheKey, pair)
        return pair
    }

    private suspend fun loadSampleBitmap(
        context: Context,
        model: Any,
        videoPositionMs: Long?,
    ): Pair<Bitmap, Boolean>? {
        if (model is String && (model.startsWith("/") || model.startsWith("content://") || model.startsWith("file://"))) {
            extractLocalMediaBitmap(context, model, videoPositionMs)?.let { return it to true }
        }
        return runCatching {
            val request = ImageRequest.Builder(context)
                .data(model)
                .size(48)
                .scale(Scale.FILL)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult
            (result?.drawable as? BitmapDrawable)?.bitmap?.let { it to false }
        }.getOrNull()
    }

    private fun extractLocalMediaBitmap(
        context: Context,
        pathOrUri: String,
        videoPositionMs: Long?,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (pathOrUri.startsWith("content://")) {
                retriever.setDataSource(context, Uri.parse(pathOrUri))
            } else {
                val path = pathOrUri.removePrefix("file://")
                if (!File(path).exists()) return null
                retriever.setDataSource(path)
            }
            val embedded = retriever.embeddedPicture
            if (embedded != null) {
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                android.graphics.BitmapFactory.decodeByteArray(embedded, 0, embedded.size, opts)
            } else {
                val timeUs = (videoPositionMs ?: 1500L).coerceAtLeast(0L) * 1000L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        64,
                        64,
                    )
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}

@Composable
fun rememberAmbientGlowColors(
    model: Any?,
    enabled: Boolean = LocalAmbientLighting.current,
    videoPositionMs: Long? = null,
    fallbackColor: Color = MaterialTheme.colorScheme.primary,
): Pair<Color, Color> {
    val context = LocalContext.current
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val fallbackArgb = fallbackColor.toArgb()

    var targetColors by remember(fallbackColor) {
        mutableStateOf(fallbackColor to fallbackColor)
    }

    LaunchedEffect(model, enabled, isDark, videoPositionMs?.div(3000L), fallbackArgb) {
        if (!enabled || model == null || model.toString().isBlank()) {
            targetColors = fallbackColor to fallbackColor
        } else {
            val (p1, p2) = AmbientColorExtractor.resolveAmbientPair(
                context = context,
                model = model,
                isDarkTheme = isDark,
                fallbackArgb = fallbackArgb,
                videoPositionMs = videoPositionMs,
            )
            targetColors = Color(p1) to Color(p2)
        }
    }

    val animatedPrimary by animateColorAsState(
        targetValue = targetColors.first,
        animationSpec = tween(durationMillis = 700),
        label = "ambientPrimary",
    )
    val animatedSecondary by animateColorAsState(
        targetValue = targetColors.second,
        animationSpec = tween(durationMillis = 850),
        label = "ambientSecondary",
    )
    return animatedPrimary to animatedSecondary
}

/**
 * YouTube Ambient Mode container painting subtle crossfading radial blooms extracted from [model].
 */
@Composable
fun AmbientGlowBox(
    model: Any?,
    modifier: Modifier = Modifier,
    enabled: Boolean = LocalAmbientLighting.current,
    intensity: Float = 1f,
    topBias: Float = 0.25f,
    videoPositionMs: Long? = null,
    fallbackColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val (glowPrimary, glowSecondary) = rememberAmbientGlowColors(
        model = model,
        enabled = enabled,
        videoPositionMs = videoPositionMs,
        fallbackColor = fallbackColor,
    )

    val effectiveIntensity = intensity * LocalAmbientIntensity.current
    val primaryAlpha = ((if (isDark) 0.42f else 0.16f) * effectiveIntensity).coerceIn(0f, 0.72f)
    val secondaryAlpha = ((if (isDark) 0.26f else 0.11f) * effectiveIntensity).coerceIn(0f, 0.54f)
    val rimAlpha = ((if (isDark) 0.14f else 0.06f) * effectiveIntensity).coerceIn(0f, 0.34f)

    Box(
        modifier = modifier.drawBehind {
            if (!enabled || size.width <= 0f || size.height <= 0f) return@drawBehind
            val maxDim = size.maxDimension
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowPrimary.copy(alpha = primaryAlpha),
                        glowPrimary.copy(alpha = primaryAlpha * 0.42f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.30f, size.height * topBias),
                    radius = maxDim * 0.92f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowSecondary.copy(alpha = secondaryAlpha),
                        glowSecondary.copy(alpha = secondaryAlpha * 0.38f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.76f, size.height * (topBias + 0.18f).coerceAtMost(0.86f)),
                    radius = maxDim * 0.84f,
                )
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        glowPrimary.copy(alpha = rimAlpha),
                        Color.Transparent,
                    ),
                    endY = size.height * 0.45f,
                )
            )
        },
        content = content,
    )
}

/**
 * Remaps theme palette poles for full-screen animated ambient backdrop duty:
 * Material 3 dark mode `primary`/`tertiary` use pastel tone ~80, which washes out dark surfaces into
 * pale grey haze if layered across the screen. Normalizing dark poles to deep cinema velvet (tone 34)
 * produces rich, restful darkroom illumination, while neutral themes receive curated chroma anchors.
 */
internal fun normalizeBackdropGlowArgb(
    rawArgb: Int,
    isDarkTheme: Boolean,
    fallbackDarkArgb: Int,
    fallbackLightArgb: Int,
): Int {
    val hct = Hct.fromInt(rawArgb)
    return when {
        hct.chroma < 8.0 -> if (isDarkTheme) fallbackDarkArgb else fallbackLightArgb
        isDarkTheme -> Hct.from(hct.hue, hct.chroma.coerceIn(40.0, 56.0), 34.0).toInt()
        else -> Hct.from(hct.hue, hct.chroma.coerceIn(26.0, 42.0), 74.0).toInt()
    }
}

/**
 * Full-screen atmospheric cinema backdrop providing subtle theme-synced ambient light blooms
 * behind translucent glass surfaces and navigation chrome without compromising readability.
 */
@Composable
fun CinematicAmbientBackdrop(
    modifier: Modifier = Modifier,
    enabled: Boolean = LocalAmbientLighting.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val darkTheme = LocalDarkTheme.current
    val isDark = darkTheme.isDarkTheme()
    val isHighContrast = darkTheme.isHighContrastModeEnabled
    val oledScale = if (isDark && isHighContrast) 0.48f else 1f
    val intensityScale = LocalAmbientIntensity.current * oledScale
    val colorScheme = MaterialTheme.colorScheme

    val primaryGlow =
        remember(colorScheme.primary, isDark) {
            Color(normalizeBackdropGlowArgb(colorScheme.primary.toArgb(), isDark, 0xFF1D438A.toInt(), 0xFF8AA8FF.toInt()))
        }
    val secondaryGlow =
        remember(colorScheme.secondary, isDark) {
            Color(normalizeBackdropGlowArgb(colorScheme.secondary.toArgb(), isDark, 0xFF1A5268.toInt(), 0xFF74C2F8.toInt()))
        }
    val tertiaryGlow =
        remember(colorScheme.tertiary, isDark) {
            Color(normalizeBackdropGlowArgb(colorScheme.tertiary.toArgb(), isDark, 0xFF6B1E46.toInt(), 0xFFFF8F8A.toInt()))
        }
    val orbitGlow = lerp(secondaryGlow, primaryGlow, 0.38f)

    // Slow, restful dual-cycle organic breathing motion (32s azimuth drift + 22s lumen breath)
    val driftPhaseState: androidx.compose.runtime.State<Float>
    val breathPhaseState: androidx.compose.runtime.State<Float>
    if (enabled) {
        val transition = rememberInfiniteTransition(label = "cinemaBackdropOrbit")
        driftPhaseState =
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 6.2831855f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 32_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "cinemaDriftPhase",
            )
        breathPhaseState =
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 6.2831855f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 22_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "cinemaBreathPhase",
            )
    } else {
        driftPhaseState = remember { mutableStateOf(0f) }
        breathPhaseState = remember { mutableStateOf(0f) }
    }

    val topAuraAlpha = ((if (isDark) 0.25f else 0.12f) * intensityScale).coerceIn(0f, 0.34f)
    val orbitAuraAlpha = ((if (isDark) 0.145f else 0.075f) * intensityScale).coerceIn(0f, 0.22f)
    val bottomAuraAlpha = ((if (isDark) 0.20f else 0.095f) * intensityScale).coerceIn(0f, 0.28f)
    val zenithWashAlpha = ((if (isDark) 0.11f else 0.055f) * intensityScale).coerceIn(0f, 0.16f)
    val roomDeepeningAlpha = if (isDark && !isHighContrast) 0.36f else 0f

    Box(
        modifier = modifier.clipToBounds().drawWithCache {
            val maxDim = size.maxDimension.coerceAtLeast(1f)
            val topCenter = Offset(size.width * 0.16f, size.height * 0.05f)
            val topRadius = maxDim * 0.62f
            val orbitCenter = Offset(size.width * 0.92f, size.height * 0.30f)
            val orbitRadius = maxDim * 0.48f
            val bottomCenter = Offset(size.width * 0.80f, size.height * 0.93f)
            val bottomRadius = maxDim * 0.58f

            val zenithBrush =
                Brush.verticalGradient(
                    colors = listOf(primaryGlow.copy(alpha = zenithWashAlpha), Color.Transparent),
                    endY = size.height * 0.22f,
                )
            val topAuraBrush =
                Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = topAuraAlpha),
                        primaryGlow.copy(alpha = topAuraAlpha * 0.34f),
                        Color.Transparent,
                    ),
                    center = topCenter,
                    radius = topRadius,
                )
            val orbitAuraBrush =
                Brush.radialGradient(
                    colors = listOf(
                        orbitGlow.copy(alpha = orbitAuraAlpha),
                        secondaryGlow.copy(alpha = orbitAuraAlpha * 0.30f),
                        Color.Transparent,
                    ),
                    center = orbitCenter,
                    radius = orbitRadius,
                )
            val bottomAuraBrush =
                Brush.radialGradient(
                    colors = listOf(
                        tertiaryGlow.copy(alpha = bottomAuraAlpha),
                        primaryGlow.copy(alpha = bottomAuraAlpha * 0.28f),
                        Color.Transparent,
                    ),
                    center = bottomCenter,
                    radius = bottomRadius,
                )
            val studioRoomVignette =
                if (roomDeepeningAlpha > 0f) {
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF070910).copy(alpha = roomDeepeningAlpha),
                            Color(0xFF070910).copy(alpha = roomDeepeningAlpha * 0.45f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.50f, size.height * 0.48f),
                        radius = maxDim * 0.85f,
                    )
                } else {
                    null
                }

            onDrawBehind {
                if (!enabled || size.width <= 0f || size.height <= 0f) return@onDrawBehind
                val driftPhase = driftPhaseState.value.toDouble()
                val breathPhase = breathPhaseState.value.toDouble()
                val driftPxX = (sin(driftPhase) * 0.038 * size.width).toFloat()
                val driftPxY = (cos(driftPhase) * 0.024 * size.height).toFloat()
                val breathScale = (1.0 + 0.075 * sin(breathPhase)).toFloat()
                val counterScale = (1.0 - 0.065 * sin(breathPhase)).toFloat()

                // Deep restful reading center behind translucent smoked-glass cards
                if (studioRoomVignette != null) {
                    drawRect(brush = studioRoomVignette)
                }
                drawRect(brush = zenithBrush)
                // Draw radial circles instead of translated rects to guarantee zero edge seams on any side
                withTransform({
                    translate(left = driftPxX, top = driftPxY)
                    scale(scaleX = breathScale, scaleY = breathScale, pivot = topCenter)
                }) {
                    drawCircle(brush = topAuraBrush, radius = topRadius, center = topCenter)
                }
                withTransform({
                    translate(left = -driftPxY * 0.65f, top = driftPxX * 0.55f)
                    scale(scaleX = counterScale, scaleY = counterScale, pivot = orbitCenter)
                }) {
                    drawCircle(brush = orbitAuraBrush, radius = orbitRadius, center = orbitCenter)
                }
                withTransform({
                    translate(left = -driftPxX * 0.9f, top = -driftPxY * 0.8f)
                    scale(scaleX = breathScale, scaleY = breathScale, pivot = bottomCenter)
                }) {
                    drawCircle(brush = bottomAuraBrush, radius = bottomRadius, center = bottomCenter)
                }
            }
        },
        content = content,
    )
}
