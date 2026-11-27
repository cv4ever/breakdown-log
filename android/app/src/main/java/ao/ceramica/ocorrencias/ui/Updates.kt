package ao.ceramica.ocorrencias.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ao.ceramica.ocorrencias.BuildConfig
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What changed in a release, in words the users use. Shown once on the list after the update. */
data class Release(val code: Int, val name: String, val lines: List<String>)

/** Release notes not yet seen. */
class AppUpdates(private val context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    private val unseenState = MutableStateFlow(unseen())
    val unseen: StateFlow<List<Release>> = unseenState.asStateFlow()

    private fun unseen(): List<Release> {
        if (!prefs.contains(SEEN)) {
            // A fresh install has nothing to catch up on; an update from a version without notes shows them all.
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (info.firstInstallTime == info.lastUpdateTime) prefs.edit().putInt(SEEN, BuildConfig.VERSION_CODE).apply()
        }
        val seen = prefs.getInt(SEEN, 0)
        return RELEASES.filter { it.code in (seen + 1)..BuildConfig.VERSION_CODE }
    }

    fun markSeen() {
        prefs.edit().putInt(SEEN, BuildConfig.VERSION_CODE).apply()
        unseenState.value = emptyList()
    }

    private companion object {
        const val SEEN = "notesSeen"
    }
}

/** Top of the list: the server refuses this version, a Play update, or what is new since the last version. */
@Composable
fun UpdateCards(graph: Graph) {
    val updates = graph.updates
    val play = graph.edition.playUpdates
    // Only the family build talks to a server that can refuse an old version.
    val required = graph.edition.sync?.updateRequired?.collectAsStateWithLifecycle()?.value == true
    val update = play?.available?.collectAsStateWithLifecycle()?.value == true
    val unseen by updates.unseen.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { play?.check() }
    LifecycleResumeEffect(Unit) {
        play?.check()
        onPauseOrDispose { }
    }
    when {
        required -> Card(
            stringResource(R.string.update_required_title),
            listOf(stringResource(if (update) R.string.update_required_play else R.string.update_required_ask)),
            warning = true,
        ) { if (update) TextButton({ play?.start(launcher) }) { Text(stringResource(R.string.update), color = Palette.primary, fontWeight = FontWeight.SemiBold) } }
        update -> Card(stringResource(R.string.update_available_title), listOf(stringResource(R.string.update_available_text))) {
            TextButton({ play?.start(launcher) }) { Text(stringResource(R.string.update), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
        }
        // Newest first and short: a phone that skipped versions still gets one small card.
        unseen.isNotEmpty() -> Card(stringResource(R.string.whats_new), unseen.flatMap { it.lines }.take(4)) {
            TextButton(updates::markSeen) { Text(stringResource(R.string.close), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun Card(title: String, lines: List<String>, warning: Boolean = false, action: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).clip(shape)
            .background(if (warning) Palette.openContainer else Palette.selected)
            .border(1.dp, if (warning) Palette.openBorder else Palette.outline, shape)
            .padding(start = 14.dp, end = 4.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (warning) Palette.open else Palette.ink)
        lines.forEach { Text("• $it", Modifier.padding(end = 10.dp), fontSize = 15.sp, lineHeight = 21.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { action() }
    }
}
