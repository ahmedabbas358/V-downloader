package com.junkfood.seal.util

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.text.isDigitsOnly
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.applicationScope
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import java.util.regex.Pattern
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Deprecated("Use extension functions of Context to show a toast")
object ToastUtil {
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block)
        } else {
            mainHandler.post { runCatching(block) }
        }
    }

    fun makeToast(text: String) {
        runOnMain {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    fun makeToastSuspend(text: String) {
        applicationScope.launch(Dispatchers.Main) { makeToast(text) }
    }

    fun makeToast(stringId: Int) {
        runOnMain {
            Toast.makeText(
                context.applicationContext,
                context.getString(stringId),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

@MainThread
fun Context.makeToast(stringId: Int) {
    ToastUtil.makeToast(getString(stringId))
}

@MainThread
fun Context.makeToast(message: String) {
    ToastUtil.makeToast(message)
}

private const val GIGA_BYTES = 1024f * 1024f * 1024f
private const val GIGA_BYTES_D = 1024.0 * 1024.0 * 1024.0
private const val MEGA_BYTES_D = 1024.0 * 1024.0
private const val KILO_BYTES_D = 1024.0

@Composable
fun Number?.toFileSizeText(): String {
    if (this == null || this.toDouble() <= 0.0) return stringResource(id = R.string.unknown)

    val bytes = this.toDouble()
    return when {
        bytes >= GIGA_BYTES_D -> String.format(java.util.Locale.US, "%.2f GB", bytes / GIGA_BYTES_D)
        bytes >= MEGA_BYTES_D -> String.format(java.util.Locale.US, "%.2f MB", bytes / MEGA_BYTES_D)
        else -> String.format(java.util.Locale.US, "%.1f KB", bytes / KILO_BYTES_D)
    }
}

/** Convert time in **seconds** to `hh:mm:ss` or `mm:ss` */
fun Int.toDurationText(): String =
    this.run {
        if (this <= 0) "--:--"
        else if (this > 3600) "%d:%02d:%02d".format(this / 3600, (this % 3600) / 60, this % 60)
        else "%02d:%02d".format(this / 60, this % 60)
    }

fun String.isNumberInRange(start: Int, end: Int): Boolean {
    return this.isNotEmpty() &&
        this.isDigitsOnly() &&
        this.length < 10 &&
        this.toInt() >= start &&
        this.toInt() <= end
}

private const val URL_REGEX_PATTERN =
    "(http|https)://[\\w\\-_]+(\\.[\\w\\-_]+)+([\\w\\-.,@?^=%&:/~+#]*[\\w\\-@?^=%&/~+#])?"

fun String.isNumberInRange(range: IntRange): Boolean = this.isNumberInRange(range.first, range.last)

fun ClosedFloatingPointRange<Float>.toIntRange() =
    IntRange(start.roundToInt(), endInclusive.roundToInt())

fun String?.toHttpsUrl(): String =
    this?.run { if (matches(Regex("^(http:).*"))) replaceFirst("http", "https") else this } ?: ""

fun matchUrlFromClipboard(
    string: String,
    isMatchingMultiLink: Boolean = false,
    showToastOnFailure: Boolean = false,
): String {
    findURLsFromString(string, !isMatchingMultiLink).joinToString(separator = "\n").run {
        if (isEmpty()) {
            if (showToastOnFailure) ToastUtil.makeToast(R.string.paste_fail_msg)
        } else {
            ToastUtil.makeToast(R.string.paste_msg)
        }
        return this
    }
}

fun matchUrlFromSharedText(s: String, showToastOnFailure: Boolean = false): String {
    findURLsFromString(s, false).joinToString(separator = "\n").run {
        if (isEmpty() && showToastOnFailure) ToastUtil.makeToast(R.string.share_fail_msg)
        return this
    }
}

fun Intent.isLaunchedFromHistory(): Boolean =
    (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

fun Intent.extractSharedUrlAndConsume(): String? {
    if (isLaunchedFromHistory()) {
        action = null
        data = null
        clipData = null
        removeExtra(Intent.EXTRA_TEXT)
        return null
    }
    return when (action) {
        Intent.ACTION_VIEW -> {
            dataString.also {
                data = null
                action = null
            }
        }

        Intent.ACTION_SEND -> {
            val sharedContent =
                getStringExtra(Intent.EXTRA_TEXT)
                    ?: clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.let { item ->
                        item.text?.toString() ?: item.uri?.toString()
                    }
                    ?: getStringExtra(Intent.EXTRA_SUBJECT)
            removeExtra(Intent.EXTRA_TEXT)
            removeExtra(Intent.EXTRA_SUBJECT)
            clipData = null
            action = null
            sharedContent?.let { matchUrlFromSharedText(it, showToastOnFailure = false) }
        }

        else -> null
    }
}

fun Number?.toBitrateText(): String {
    val br = this?.toFloat() ?: return ""
    return when {
        br <= 0f -> "" // i don't care
        br < 1024f -> String.format(java.util.Locale.US, "%.1f Kbps", br)

        else -> String.format(java.util.Locale.US, "%.2f Mbps", br / 1024f)
    }
}

fun getErrorReport(th: Throwable, url: String): String =
    App.getVersionReport() + "\nURL: ${url}\n${th.message}"

@Deprecated(
    "Use findURLsFromString instead",
    ReplaceWith("findURLsFromString(s, !isMatchingMultiLink).joinToString(separator = \"\\n\")"),
)
fun matchUrlFromString(s: String, isMatchingMultiLink: Boolean = false): String =
    findURLsFromString(s, !isMatchingMultiLink).joinToString(separator = "\n")

fun cleanTrackingQueryParams(url: String): String =
    SocialMediaUrlNormalizer.normalizeUrl(url)

fun findURLsFromString(input: String, firstMatchOnly: Boolean = false): List<String> =
    SocialMediaUrlNormalizer.extractAndNormalizeUrls(input, firstMatchOnly)


fun connectWithDelimiter(vararg strings: String?, delimiter: String): String =
    strings
        .toList()
        .filter { !it.isNullOrBlank() }
        .joinToString(separator = delimiter) { it.toString() }

fun connectWithBlank(s1: String, s2: String): String {
    val blank = if (s1.isEmpty() || s2.isEmpty()) "" else " "
    return s1 + blank + s2
}
