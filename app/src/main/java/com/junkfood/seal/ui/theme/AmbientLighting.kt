package com.junkfood.seal.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
        val targetTone = if (isDarkTheme) hct.tone.coerceIn(48.0, 68.0) else hct.tone.coerceIn(72.0, 86.0)
        val targetChroma = hct.chroma.coerceIn(22.0, 56.0)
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

        val bitmap = withContext(Dispatchers.IO) {
            loadSampleBitmap(context, model, videoPositionMs)
        } ?: return fallbackArgb to fallbackArgb

        val pair = withContext(Dispatchers.Default) {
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
        }

        colorCache.put(cacheKey, pair)
        return pair
    }

    private suspend fun loadSampleBitmap(
        context: Context,
        model: Any,
        videoPositionMs: Long?,
    ): Bitmap? {
        if (model is String && (model.startsWith("/") || model.startsWith("content://") || model.startsWith("file://"))) {
            extractLocalMediaBitmap(context, model, videoPositionMs)?.let { return it }
        }
        return runCatching {
            val request = ImageRequest.Builder(context)
                .data(model)
                .size(48)
                .scale(Scale.FILL)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult
            (result?.drawable as? BitmapDrawable)?.bitmap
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
                android.graphics.BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
            } else {
                val timeUs = (videoPositionMs ?: 1500L).coerceAtLeast(0L) * 1000L
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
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
 * Full-screen atmospheric cinema backdrop providing subtle theme-synced ambient light blooms
 * behind translucent glass surfaces and navigation chrome without compromising readability.
 */
@Composable
fun CinematicAmbientBackdrop(
    modifier: Modifier = Modifier,
    enabled: Boolean = LocalAmbientLighting.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = LocalDarkTheme.current.isDarkTheme()
    val intensityScale = LocalAmbientIntensity.current
    val colorScheme = MaterialTheme.colorScheme
    val primaryGlow = colorScheme.primary
    val tertiaryGlow = colorScheme.tertiary
    val secondaryGlow = colorScheme.secondary

    val driftPhaseState =
        if (enabled) {
            val transition = rememberInfiniteTransition(label = "cinemaBackdropDrift")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 6.2831855f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 16_000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "cinemaPhase",
            )
        } else {
            remember { mutableStateOf(0f) }
        }

    val topAuraAlpha = ((if (isDark) 0.19f else 0.095f) * intensityScale).coerceIn(0f, 0.34f)
    val bottomAuraAlpha = ((if (isDark) 0.145f else 0.072f) * intensityScale).coerceIn(0f, 0.28f)
    val midWashAlpha = ((if (isDark) 0.085f else 0.05f) * intensityScale).coerceIn(0f, 0.18f)
    val zenithWashAlpha = ((if (isDark) 0.10f else 0.055f) * intensityScale).coerceIn(0f, 0.20f)

    Box(
        modifier = modifier.drawBehind {
            if (!enabled || size.width <= 0f || size.height <= 0f) return@drawBehind
            val phase = driftPhaseState.value.toDouble()
            val driftX = (sin(phase) * 0.055).toFloat()
            val driftY = (cos(phase) * 0.035).toFloat()
            val maxDim = size.maxDimension
            // Subtle cinema spotlight wash along top navigation chrome
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = zenithWashAlpha),
                        Color.Transparent,
                    ),
                    endY = size.height * 0.28f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = topAuraAlpha),
                        primaryGlow.copy(alpha = topAuraAlpha * 0.36f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * (0.16f + driftX), size.height * (0.07f + driftY)),
                    radius = maxDim * 0.78f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tertiaryGlow.copy(alpha = bottomAuraAlpha),
                        tertiaryGlow.copy(alpha = bottomAuraAlpha * 0.32f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * (0.86f - driftX), size.height * (0.86f - driftY)),
                    radius = maxDim * 0.72f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryGlow.copy(alpha = midWashAlpha),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * (0.80f + driftY), size.height * (0.24f - driftX)),
                    radius = maxDim * 0.58f,
                )
            )
        },
        content = content,
    )
}
