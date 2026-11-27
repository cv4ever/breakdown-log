package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A filter or choice chip: outlined, filled peach when selected. */
@Composable
fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) Palette.selected else Color.Transparent)
            .border(1.dp, if (selected) Palette.selected else Palette.outline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (selected) Palette.ink else Palette.inkVariant, maxLines = 1)
    }
}

/** Two-way choice with a check on the selected half, like the prototype's segmented control. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Row(modifier.fillMaxWidth().height(48.dp).clip(shape).border(1.dp, Palette.fieldOutline, shape)) {
        options.forEachIndexed { i, (value, label) ->
            val on = value == selected
            if (i > 0) Box(Modifier.width(1.dp).height(48.dp).background(Palette.fieldOutline))
            Row(
                Modifier.weight(1f).height(48.dp)
                    .background(if (on) Palette.selected else Color.White)
                    .selectable(on, role = Role.RadioButton) { onSelect(value) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (on) Icon(Icon.check, null, Modifier.size(18.dp).padding(end = 2.dp))
                Text(label, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
fun StatusChip(open: Boolean, whenMillis: Long) {
    val (bg, fg, text) = if (open) Triple(Palette.openContainer, Palette.open, stringResource(R.string.status_open_since, ago(whenMillis)))
    else Triple(Palette.doneContainer, Palette.done, stringResource(R.string.status_solved))
    Text(
        text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Small uppercase label above a block of text. */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, color = Palette.inkVariant)
}

/** The dark pill button used for the main action of a screen. */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    Button(
        onClick, modifier.height(52.dp), enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.ink, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp).padding(end = 4.dp))
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
fun OutlineAction(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick, modifier.height(48.dp),
        border = BorderStroke(1.dp, Palette.fieldOutline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.primary),
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(text, Modifier.padding(start = 8.dp), fontWeight = FontWeight.Medium)
    }
}

/** Asks before an entry is deleted. */
@Composable
fun ConfirmDelete(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismiss,
        title = { Text(stringResource(R.string.delete_title)) },
        text = { Text(stringResource(R.string.delete_text)) },
        confirmButton = { androidx.compose.material3.TextButton(onConfirm) { Text(stringResource(R.string.delete), color = Palette.open, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Palette.primary) } },
    )
}
