package cc.sypianski.sfornatore.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cc.sypianski.sfornatore.data.ApkScanner
import cc.sypianski.sfornatore.data.SeenBuilds
import cc.sypianski.sfornatore.data.Settings
import cc.sypianski.sfornatore.permission.StoragePermission
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Periodic scan of the APK folder. Runs every ~15 min (the lower limit of
 * WorkManager). A new build = a `(folder, versionCode)` pair not present
 * in `SeenBuilds`.
 */
class NewApkWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!StoragePermission.isGranted()) return Result.success()

        val settings = Settings(ctx)
        val path = settings.folderPath.first()

        val apps = try {
            ApkScanner(ctx).scan(path)
        } catch (t: Throwable) {
            return Result.retry()
        }

        // TASK-20: apps that are "not tracked" on this device give no notifications (we still mark their builds as seen).
        val ignored = settings.ignoredPackages.first()

        val seenStore = SeenBuilds(ctx)
        val alreadySeen = seenStore.snapshot()

        val fresh = mutableListOf<FreshBuild>()
        val toMark = mutableListOf<String>()
        for (app in apps) {
            for (build in app.builds) {
                val key = SeenBuilds.key(app.folderName, build.versionCode)
                toMark += key
                if (key !in alreadySeen && app.packageName !in ignored) {
                    fresh += FreshBuild(
                        label = app.label,
                        folderName = app.folderName,
                        versionName = build.versionName,
                        versionCode = build.versionCode,
                    )
                }
            }
        }

        seenStore.mark(toMark)
        if (alreadySeen.isEmpty()) return Result.success()

        Notifications.notifyFreshBuilds(ctx, fresh)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "sfornatore-new-apk-check"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .build()
            val work = PeriodicWorkRequestBuilder<NewApkWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                work,
            )
        }
    }
}
