package cc.sypianski.sfornatore.install

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import cc.sypianski.sfornatore.R
import cc.sypianski.sfornatore.data.SyncthingClient

/** Launching other apps: installed ones from the list, and Syncthing. */
object AppLauncher {

    /** Syncthing-Fork (Catfriend1), its debug variant and the original Syncthing-Android. */
    private val SYNCTHING_PACKAGES = listOf(
        "com.github.catfriend1.syncthingandroid",
        "com.github.catfriend1.syncthingandroid.debug",
        "com.github.catfriend1.syncthingfork",
        "com.nutomic.syncthingandroid",
    )

    fun open(context: Context, packageName: String): Boolean = launch(context, packageName)

    /**
     * The Syncthing app: known packages, then any app with a launcher icon whose package or
     * label contains "syncthing" (other forks, builds with their own applicationId). If it is missing
     * and the GUI is remote — the browser; otherwise a message.
     */
    fun openSyncthing(context: Context, guiUrl: String) {
        if (SYNCTHING_PACKAGES.any { launch(context, it) }) return
        if (findSyncthingPackages(context).any { launch(context, it) }) return
        val remote = SyncthingClient.baseCandidates(guiUrl).first()
        if (!SyncthingClient.isLoopback(Uri.parse(remote).host.orEmpty())) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(remote)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.toast_syncthing_not_found),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun findSyncthingPackages(context: Context): List<String> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .filter {
                it.activityInfo.packageName.contains("syncthing", ignoreCase = true) ||
                    it.loadLabel(pm).contains("syncthing", ignoreCase = true)
            }
            .map { it.activityInfo.packageName }
            .distinct()
    }

    private fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
