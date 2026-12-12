package id.barsil.streamstudio.ui.scenes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.TransitionType
import id.barsil.streamstudio.ui.theme.BarsilColors

@Composable
fun TransitionPicker(selected: TransitionType, onSelect: (TransitionType) -> Unit) {
    Column {
        Text("Transisi", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransitionType.values().forEach { t ->
                FilterChip(t == selected, { onSelect(t) }, { Text(t.label) })
            }
        }
    }
}
