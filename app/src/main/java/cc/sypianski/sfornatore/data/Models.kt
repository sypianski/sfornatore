package cc.sypianski.sfornatore.data

import android.graphics.Bitmap
import java.io.File
import java.time.Instant

/** One APK in an app folder. */
data class Build(
    val file: File,
    val versionName: String,
    val versionCode: Long,
    val modifiedAt: Instant,
    val isInstalled: Boolean,
)

/** A subfolder of the chosen tree — one "app" and its builds. */
data class AppEntry(
    val folderName: String,
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val builds: List<Build>,   // descending by versionCode
    val installedVersionCode: Long?,
    /** Installed and has a launcher activity — it can be opened from the list. */
    val canOpen: Boolean = false,
)

/** Builds newer than the installed one (when nothing is installed — all of them). */
val AppEntry.newerBuilds: List<Build>
    get() = installedVersionCode?.let { code -> builds.filter { it.versionCode > code } } ?: builds

/** There is something to install: a newer build, or the app is not installed at all. */
val AppEntry.hasNewer: Boolean
    get() = newerBuilds.isNotEmpty()
