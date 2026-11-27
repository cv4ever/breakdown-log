package ao.ceramica.ocorrencias.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ao.ceramica.ocorrencias.BuildConfig
import ao.ceramica.ocorrencias.R

/** A piece of software the app ships or downloads, with the licence its authors require us to credit. */
private data class Credit(val what: String, val licence: String, val url: String)

private val CREDITS = listOf(
    Credit("NVIDIA Parakeet TDT 0.6B v3", "CC BY 4.0", "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3"),
    Credit("sherpa-onnx", "Apache 2.0", "https://github.com/k2-fsa/sherpa-onnx"),
    Credit("Silero VAD", "MIT", "https://github.com/snakers4/silero-vad"),
    Credit("Google Gemma 4 E2B", "Apache 2.0", "https://ai.google.dev/gemma/docs/gemma_4_license"),
    Credit("LiteRT-LM", "Apache 2.0", "https://github.com/google-ai-edge/LiteRT-LM"),
    Credit("Jetpack Compose, Room, WorkManager", "Apache 2.0", "https://developer.android.com/jetpack"),
    Credit("OkHttp", "Apache 2.0", "https://square.github.io/okhttp/"),
    Credit("Coil", "Apache 2.0", "https://coil-kt.github.io/coil/"),
    Credit("Archivo (font)", "SIL OFL 1.1", "https://fonts.google.com/specimen/Archivo"),
)

/** Version, the privacy policy (public build) and the credits for the voice models and libraries. */
@Composable
fun AboutScreen(showPrivacy: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), color = Palette.inkVariant)
            if (showPrivacy) {
                Text(stringResource(R.string.about_offline), fontSize = 15.sp, lineHeight = 21.sp)
                val url = stringResource(R.string.privacy_url)
                Text(
                    stringResource(R.string.about_privacy), Modifier.clickable { open(url) }.padding(vertical = 6.dp),
                    color = Palette.primary, fontWeight = FontWeight.SemiBold,
                )
            }
            Overline(stringResource(R.string.about_credits), Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.about_credits_text), fontSize = 14.sp, color = Palette.inkVariant)
            CREDITS.forEach { c ->
                Column(Modifier.fillMaxWidth().clickable { open(c.url) }.padding(vertical = 4.dp)) {
                    Text(c.what, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("${c.licence} · ${c.url.removePrefix("https://")}", fontSize = 13.sp, color = Palette.primary)
                }
            }
        }
    }
}
