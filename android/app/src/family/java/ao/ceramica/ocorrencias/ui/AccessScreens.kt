package ao.ceramica.ocorrencias.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ao.ceramica.ocorrencias.FamilyEdition
import ao.ceramica.ocorrencias.R
import ao.ceramica.ocorrencias.sync.ApiException
import ao.ceramica.ocorrencias.sync.DeviceInfo
import ao.ceramica.ocorrencias.sync.Session
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant

/** First screen on a new phone: trade the invite code for this phone's access. */
@Composable
fun InviteScreen(edition: FamilyEdition, revoked: Boolean) {
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().background(Palette.surface).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
        Text("Livro de Ocorrências", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
        Text(
            if (revoked) "Este telemóvel deixou de ter acesso ao livro. Peça um novo código ao Paulo ou ao Carlos."
            else "Escreva o código de convite que recebeu. Só é preciso uma vez.",
            Modifier.padding(top = 8.dp, bottom = 20.dp), color = Palette.inkVariant, fontSize = 16.sp,
        )
        OutlinedTextField(
            code, { code = it.uppercase().take(9); error = null }, Modifier.fillMaxWidth(),
            label = { Text("Código de convite") }, singleLine = true, isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        )
        InkButton(if (busy) "A entrar…" else "Entrar", {
            busy = true
            scope.launch {
                error = try {
                    val c = edition.api.claim(code, "${Build.MANUFACTURER} ${Build.MODEL}")
                    edition.sessions.save(Session(c.token, c.name, c.admin))
                    edition.requestNow()
                    null
                } catch (e: ApiException) {
                    when (e.code) {
                        403 -> "Código errado, já usado ou com mais de 7 dias."
                        429 -> "Demasiadas tentativas. Espere uma hora."
                        else -> "O servidor não respondeu (${e.code}). Tente mais tarde."
                    }
                } catch (e: IOException) {
                    "Sem ligação à internet. Precisa de rede só para este passo."
                }
                busy = false
            }
        }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !busy && code.count { it.isLetterOrDigit() } == 8)
    }
}

/** Admins: who has access, invite someone, take access away from a lost phone. */
@Composable
fun PeopleScreen(edition: FamilyEdition, onBack: () -> Unit) {
    var devices by remember { mutableStateOf<List<DeviceInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var inviting by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf<Pair<String, String>?>(null) }
    var revoking by remember { mutableStateOf<DeviceInfo?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    suspend fun load() {
        devices = try { edition.api.devices().also { error = null } } catch (e: IOException) { error = "Precisa de rede para ver as pessoas."; devices }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, "Voltar") }
            Text("Pessoas e convites", style = MaterialTheme.typography.titleLarge)
        }
        InkButton("Convidar pessoa", { inviting = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), icon = Icon.plus)
        error?.let { Text(it, Modifier.padding(16.dp), color = Palette.open) }
        LazyColumn(Modifier.fillMaxSize().padding(top = 12.dp)) {
            items(devices.orEmpty().filter { it.revokedAt == null }, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name + if (d.admin) " (gestor)" else "", fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(
                                d.deviceName.ifBlank { null },
                                d.app?.let(::appLabel),
                                d.lastSeenAt?.let { "visto ${ago(Instant.parse(it).toEpochMilli())}" },
                            ).joinToString(" · "),
                            fontSize = 14.sp, color = Palette.inkVariant,
                        )
                    }
                    if (d.self) Text("Este telemóvel", fontSize = 14.sp, color = Palette.inkVariant)
                    else TextButton({ revoking = d }) { Text("Tirar acesso", color = Palette.open) }
                }
                HorizontalDivider(color = Palette.outline)
            }
        }
    }

    if (inviting) {
        var name by remember { mutableStateOf("") }
        var admin by remember { mutableStateOf(false) }
        AlertDialog(
            { inviting = false },
            title = { Text("Convidar pessoa") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(admin, { admin = it })
                        Text("Pode convidar e tirar acesso")
                    }
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        try {
                            code = name.trim() to edition.api.invite(name.trim(), admin)
                            inviting = false
                        } catch (e: IOException) {
                            error = "Precisa de rede para criar um convite."
                            inviting = false
                        }
                    }
                }, enabled = name.isNotBlank()) { Text("Criar código") }
            },
            dismissButton = { TextButton({ inviting = false }) { Text("Cancelar") } },
        )
    }
    code?.let { (name, c) ->
        val pretty = "${c.take(4)}-${c.drop(4)}"
        AlertDialog(
            { code = null },
            title = { Text("Código para $name") },
            text = {
                Column {
                    Text(pretty, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp))
                    Text("Vale 7 dias e só uma vez. Envie-o por WhatsApp com a app.")
                }
            },
            confirmButton = {
                TextButton({
                    val text = "Livro de Ocorrências: abra a app e escreva o código $pretty (vale 7 dias)."
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Text("Partilhar") }
            },
            dismissButton = { TextButton({ code = null }) { Text("Fechar") } },
        )
    }
    revoking?.let { d ->
        AlertDialog(
            { revoking = null },
            title = { Text("Tirar acesso a ${d.name}?") },
            text = { Text("Este telemóvel (${d.deviceName}) deixa de ver e editar o livro. O que já registou fica.") },
            confirmButton = {
                TextButton({
                    scope.launch {
                        try { edition.api.revoke(d.id); load() } catch (e: IOException) { error = "Precisa de rede para tirar acesso." }
                        revoking = null
                    }
                }) { Text("Tirar acesso", color = Palette.open) }
            },
            dismissButton = { TextButton({ revoking = null }) { Text("Cancelar") } },
        )
    }
}

/** "0.4.1 (6) play" → "versão 0.4.1, da Play"; a phone outside Play needs updates sent by hand. */
private fun appLabel(app: String): String {
    val version = app.substringBefore(' ')
    return when (app.substringAfterLast(' ')) {
        "play" -> "versão $version, da Play"
        "sideload" -> "versão $version, fora da Play"
        else -> "versão $version"
    }
}
