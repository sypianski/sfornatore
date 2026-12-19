package cc.sypianski.sfornatore.permission

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import android.os.Environment
import android.provider.Settings

/**
 * MANAGE_EXTERNAL_STORAGE — uprawnienie „specjalne". Sprawdzamy przez
 * `Environment.isExternalStorageManager()` (API 30+); niżej starczy zwykły
 * `READ_EXTERNAL_STORAGE`, który dostajemy przy instalacji.
 */
object StoragePermission {

    fun isGranted(): Boolean {
        return if (VERSION.SDK_INT >= VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    /** Otwiera ekran systemowy z suwakiem dla naszej apki. */
    fun requestIntent(context: Context): Intent {
        return if (VERSION.SDK_INT >= VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
