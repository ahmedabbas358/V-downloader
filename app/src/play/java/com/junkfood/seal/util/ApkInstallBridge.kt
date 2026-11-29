package com.junkfood.seal.util

import android.content.Context
import java.io.File

object ApkInstallBridge {
    fun installApk(context: Context, apkFile: File) {
        // In-app APK sideloading is omitted on Google Play builds per store policy.
    }
}
