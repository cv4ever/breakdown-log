package ao.ceramica.ocorrencias.ui

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import ao.ceramica.ocorrencias.PlayUpdates
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The package that installed the app: the Play Store, another store, or null when sideloaded. */
fun installer(context: Context): String? = runCatching {
    val pm = context.packageManager
    if (android.os.Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
    else @Suppress("DEPRECATION") pm.getInstallerPackageName(context.packageName)
}.getOrNull()

const val PLAY_STORE = "com.android.vending"

/** Play's in-app update; only the family build carries the Play library, so the public one stays FOSS. */
class PlayStoreUpdates(context: Context) : PlayUpdates {
    private val manager = AppUpdateManagerFactory.create(context)
    private val fromPlay = installer(context) == PLAY_STORE
    private var info: AppUpdateInfo? = null

    private val availableState = MutableStateFlow(false)
    override val available: StateFlow<Boolean> = availableState.asStateFlow()

    override fun check() {
        if (!fromPlay) return
        manager.appUpdateInfo.addOnSuccessListener { i ->
            val ready = i.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                i.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
            info = i.takeIf { ready && it.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) }
            availableState.value = info != null
        }
    }

    override fun start(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val i = info ?: return
        manager.startUpdateFlowForResult(i, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE))
    }
}
