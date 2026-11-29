package com.junkfood.seal.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.junkfood.seal.R
import com.junkfood.seal.util.FileUtil.getFileProvider
import java.io.File

object ApkInstallBridge {
    fun installApk(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToastUtil.makeToast(R.string.app_update_failed)
            return
        }
        if (!apkFile.exists()) {
            ToastUtil.makeToast(R.string.app_update_failed)
            return
        }
        val contentUri =
            FileProvider.getUriForFile(context, context.getFileProvider(), apkFile)
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setDataAndType(contentUri, "application/vnd.android.package-archive")
            }
        context.startActivity(intent)
    }
}
