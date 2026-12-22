package cc.sypianski.sfornatore.permission

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import android.os.Environment
import android.provider.Settings

/**
 * MANAGE_EXTERNAL_STORAGE — a "special" permission. We check it through
 * `Environment.isExternalStorageManager()` (API 30+); below that the regular
 * `READ_EXTERNAL_STORAGE`, granted at install time, is enough.
 */
object StoragePermission {

    fun isGranted(): Boolean {
        return if (VERSION.SDK_INT >= VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    /** Opens the system screen with the toggle for our app. */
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
