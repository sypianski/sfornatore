package cc.sypianski.sfornatore.install

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import android.widget.Toast
import cc.sypianski.sfornatore.R
import kotlinx.coroutines.flow.MutableSharedFlow

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (VERSION.SDK_INT >= VERSION_CODES.TIRAMISU)
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else
                    @Suppress("DEPRECATION") intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirm != null) context.startActivity(confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, context.getString(R.string.toast_installed), Toast.LENGTH_SHORT).show()
                lastResult = Result.Success
                results.tryEmit(Result.Success)
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: context.getString(R.string.toast_install_code, status)
                Toast.makeText(context, context.getString(R.string.toast_install_failed, msg), Toast.LENGTH_LONG).show()
                lastResult = Result.Failure(msg)
                results.tryEmit(Result.Failure(msg))
            }
        }
    }

    sealed interface Result {
        data object Success : Result
        data class Failure(val message: String) : Result
    }

    companion object {
        const val ACTION = "cc.sypianski.sfornatore.INSTALL_RESULT"
        @Volatile var lastResult: Result? = null

        /** Wyniki instalacji dla żywego ekranu — po sukcesie lista skanuje się ponownie. */
        val results = MutableSharedFlow<Result>(extraBufferCapacity = 4)
    }
}
