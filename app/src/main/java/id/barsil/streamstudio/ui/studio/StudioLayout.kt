package id.barsil.streamstudio.ui.studio

import id.barsil.streamstudio.data.tr
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Bagian layar Studio yang boleh dipindah atau disembunyikan. Pratinjau, START, dan status selalu tampil. */
enum class StudioPart(private val id: String, private val en: String) {
    SESSION("Sesi terakhir live", "Last live session"), WIDGETS("Status widget", "Widget status"),
    SCENE("Pilih scene", "Scene picker"), TRANSITION("Transisi", "Transition"), AUDIO("Saklar audio", "Audio switches");

    val label: String get() = tr(id, en)
}

enum class PreviewSize(private val id: String, private val en: String, val height: Int, val width: Int) {
    SMALL("Kecil", "Small", 220, 280), MEDIUM("Sedang", "Medium", 300, 360), LARGE("Besar", "Large", 420, 420);

    val label: String get() = tr(id, en)
}

data class StudioLayout(
    val order: List<StudioPart> = StudioPart.values().toList(),
    val hidden: Set<StudioPart> = emptySet(),
    val size: PreviewSize = PreviewSize.MEDIUM
) {
    fun move(p: StudioPart, step: Int): StudioLayout {
        val list = order.toMutableList()
        val from = list.indexOf(p); val to = from + step
        if (to !in list.indices) return this
        list.removeAt(from); list.add(to, p)
        return copy(order = list)
    }

    fun save(ctx: Context) = ctx.getSharedPreferences("studio_layout", Context.MODE_PRIVATE).edit()
        .putString("order", order.joinToString(",") { it.name })
        .putString("hidden", hidden.joinToString(",") { it.name })
        .putString("size", size.name).apply()

    companion object {
        fun load(ctx: Context): StudioLayout {
            val p = ctx.getSharedPreferences("studio_layout", Context.MODE_PRIVATE)
            fun parts(key: String) = p.getString(key, "").orEmpty().split(",")
                .mapNotNull { n -> StudioPart.values().firstOrNull { it.name == n } }
            // Bagian baru di versi mendatang otomatis ditambahkan di bawah.
            val saved = parts("order")
            // Rangkuman sesi yang baru ditambahkan tampil paling atas, bagian lain tetap sesuai urutan pengguna.
            val front = if (StudioPart.SESSION in saved) emptyList() else listOf(StudioPart.SESSION)
            val order = (front + saved + StudioPart.values()).distinct()
            val size = PreviewSize.values().firstOrNull { it.name == p.getString("size", "") } ?: PreviewSize.MEDIUM
            return StudioLayout(order, parts("hidden").toSet(), size)
        }
    }
}

@Composable
fun LayoutDialog(layout: StudioLayout, onChange: (StudioLayout) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Atur tampilan", "Customize layout")) },
        confirmButton = { TextButton(onClose) { Text(tr("Selesai", "Done")) } },
        dismissButton = { TextButton({ onChange(StudioLayout()) }) { Text(tr("Kembalikan awal", "Reset to default")) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr("Ukuran pratinjau", "Preview size"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreviewSize.values().forEach { s ->
                        FilterChip(layout.size == s, { onChange(layout.copy(size = s)) }, { Text(s.label) })
                    }
                }
                layout.order.forEachIndexed { i, part ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(part !in layout.hidden, { show ->
                            onChange(layout.copy(hidden = if (show) layout.hidden - part else layout.hidden + part)) })
                        Text(part.label, Modifier.weight(1f).padding(start = 8.dp))
                        IconButton({ onChange(layout.move(part, -1)) }, enabled = i > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, tr("Naikkan", "Move up")) }
                        IconButton({ onChange(layout.move(part, 1)) }, enabled = i < layout.order.lastIndex) {
                            Icon(Icons.Default.KeyboardArrowDown, tr("Turunkan", "Move down")) }
                    }
                }
            }
        })
}
