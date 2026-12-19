package cc.sypianski.sfornatore.install

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import cc.sypianski.sfornatore.data.SyncthingClient

/** Uruchamianie innych aplikacji: zainstalowanych z listy oraz Syncthinga. */
object AppLauncher {

    /** Syncthing-Fork (Catfriend1), jego wariant debug i oryginalny Syncthing-Android. */
    private val SYNCTHING_PACKAGES = listOf(
        "com.github.catfriend1.syncthingandroid",
        "com.github.catfriend1.syncthingandroid.debug",
        "com.github.catfriend1.syncthingfork",
        "com.nutomic.syncthingandroid",
    )

    fun open(context: Context, packageName: String): Boolean = launch(context, packageName)

    /**
     * Aplikacja Syncthing: znane pakiety, potem każda aplikacja z ikoną launchera, której pakiet lub
     * etykieta zawiera „syncthing" (inne forki, buildy z własnym applicationId). Gdy jej nie ma,
     * a GUI jest zdalne — przeglądarka; inaczej komunikat.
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
                "Nie znaleziono aplikacji Syncthing (szukam pakietu lub nazwy zawierającej syncthing).",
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
