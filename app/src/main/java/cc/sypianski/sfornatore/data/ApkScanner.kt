package cc.sypianski.sfornatore.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans the folder at the path from Settings. Model: root/<slug>/APK files.
 * Each subfolder = one app; the icon / label / packageName come
 * from the APK with the highest versionCode. Requires MANAGE_EXTERNAL_STORAGE.
 */
class ApkScanner(private val context: Context) {

    suspend fun scan(rootPath: String): List<AppEntry> = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.isDirectory || !root.canRead()) return@withContext emptyList()
        root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty()
            .mapNotNull { scanAppFolder(it) }
            .sortedBy { it.label.lowercase() }
    }

    private fun scanAppFolder(folder: File): AppEntry? {
        val apks = folder.listFiles { f -> f.isFile && f.name.endsWith(".apk", ignoreCase = true) }
            .orEmpty()
            .toList()
        if (apks.isEmpty()) return null

        val pm = context.packageManager
        val parsed = apks.mapNotNull { f -> readMetadata(pm, f) }
        if (parsed.isEmpty()) return null

        // Dedupe by versionCode — prefer a named file over -latest.apk.
        val byCode = parsed
            .groupBy { it.info.versionCode }
            .mapValues { (_, group) ->
                group.minByOrNull { p ->
                    if (p.file.name.contains("latest", ignoreCase = true)) 1 else 0
                }!!
            }
            .values
            .sortedByDescending { it.info.versionCode }

        val newest = byCode.first()

        val installedCode: Long? = try {
            val pi = if (VERSION.SDK_INT >= VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(newest.info.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(newest.info.packageName, 0)
            }
            if (VERSION.SDK_INT >= VERSION_CODES.P) pi.longVersionCode
            else @Suppress("DEPRECATION") pi.versionCode.toLong()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        val builds = byCode.map { p ->
            Build(
                file = p.file,
                versionName = p.info.versionName.orEmpty(),
                versionCode = p.info.versionCode,
                modifiedAt = Instant.ofEpochMilli(p.file.lastModified()),
                isInstalled = installedCode != null && installedCode == p.info.versionCode,
            )
        }

        return AppEntry(
            folderName = folder.name,
            packageName = newest.info.packageName,
            label = newest.info.label,
            icon = newest.info.icon,
            builds = builds,
            installedVersionCode = installedCode,
            canOpen = installedCode != null &&
                pm.getLaunchIntentForPackage(newest.info.packageName) != null,
        )
    }

    private data class Parsed(val file: File, val info: ArchiveInfo)
    private data class ArchiveInfo(
        val packageName: String,
        val label: String,
        val icon: Bitmap?,
        val versionName: String?,
        val versionCode: Long,
    )

    private fun readMetadata(pm: PackageManager, file: File): Parsed? {
        return try {
            val pkg = if (VERSION.SDK_INT >= VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_META_DATA)
            } ?: return null

            pkg.applicationInfo?.let {
                it.sourceDir = file.absolutePath
                it.publicSourceDir = file.absolutePath
            }

            val label = pkg.applicationInfo?.loadLabel(pm)?.toString().orEmpty()
                .ifBlank { pkg.packageName.orEmpty() }
            val icon = try {
                pkg.applicationInfo?.loadIcon(pm)?.toBitmap()
            } catch (_: Throwable) {
                null
            }
            val versionCode = if (VERSION.SDK_INT >= VERSION_CODES.P) pkg.longVersionCode
            else @Suppress("DEPRECATION") pkg.versionCode.toLong()

            Parsed(
                file = file,
                info = ArchiveInfo(
                    packageName = pkg.packageName.orEmpty(),
                    label = label,
                    icon = icon,
                    versionName = pkg.versionName,
                    versionCode = versionCode,
                ),
            )
        } catch (_: Throwable) {
            null
        }
    }
}
