package cc.sypianski.sfornatore.data

import android.graphics.Bitmap
import java.io.File
import java.time.Instant

/** Jeden APK w folderze aplikacji. */
data class Build(
    val file: File,
    val versionName: String,
    val versionCode: Long,
    val modifiedAt: Instant,
    val isInstalled: Boolean,
)

/** Podfolder w wybranym drzewie — jedna „aplikacja" i jej buildy. */
data class AppEntry(
    val folderName: String,
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val builds: List<Build>,   // desc po versionCode
    val installedVersionCode: Long?,
    /** Zainstalowana i ma aktywność startową — można ją otworzyć z listy. */
    val canOpen: Boolean = false,
)

/** Buildy nowsze od zainstalowanego (gdy nic nie zainstalowane — wszystkie). */
val AppEntry.newerBuilds: List<Build>
    get() = installedVersionCode?.let { code -> builds.filter { it.versionCode > code } } ?: builds

/** Jest co instalować: nowszy build albo aplikacja w ogóle niezainstalowana. */
val AppEntry.hasNewer: Boolean
    get() = newerBuilds.isNotEmpty()
