package fr.rgld.firenet.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.rgld.firenet.R
import kotlin.math.roundToInt

/** A titled group of rows. */
@Composable
fun Section(title: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(20.dp),
    Arrangement.spacedBy(14.dp),
) {
    title?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
    content()
}

@Composable
fun LinkRow(@DrawableRes icon: Int, title: String, detail: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.outline)
}

@Composable
fun SwitchRow(title: String, checked: Boolean, enabled: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Switch(checked, null, enabled = enabled)
}

/** The value is sent only when the finger is lifted. */
@Composable
fun SliderRow(
    title: String,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    step: Int = 1,
    format: (Int) -> String = Int::toString,
    onChange: (Int) -> Unit,
) = Column {
    var position by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
        Text(title)
        Text(format(position.roundToInt()), style = MaterialTheme.typography.titleMedium)
    }
    Slider(
        value = position,
        onValueChange = { position = (it / step).roundToInt() * step.toFloat() },
        onValueChangeFinished = { position.roundToInt().let { if (it != value) onChange(it) } },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = title },
    )
}

@Composable
fun ValueRow(title: String, value: String, alert: Boolean = false) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp),
) {
    Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        value, textAlign = TextAlign.End,
        color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}
