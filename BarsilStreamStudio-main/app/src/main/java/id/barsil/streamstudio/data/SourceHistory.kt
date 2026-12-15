package id.barsil.streamstudio.data

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Riwayat Undo/Redo untuk daftar source di tiap scene. Disimpan di sini (bukan di layar) supaya
 * tidak hilang saat pindah tab. Riwayat hanya hidup selama aplikasi terbuka. Dipanggil dari thread utama.
 */
object SourceHistory {
    private const val MAX_STEPS = 50
    private const val MERGE_MS = 700L
    private val undo = HashMap<String, ArrayDeque<List<Source>>>()
    private val redo = HashMap<String, ArrayDeque<List<Source>>>()
    private var lastKey: String? = null
    private var lastAt = 0L

    /** Berubah setiap riwayat berubah, supaya tombol Undo/Redo ikut menyala atau mati. */
    val tick = MutableStateFlow(0)

    /**
     * Catat keadaan SEBELUM perubahan. Perubahan beruntun dengan [key] sama yang berjarak rapat
     * (misalnya menyeret kotak di pratinjau) dihitung satu langkah saja.
     */
    fun record(scene: String, before: List<Source>, key: String? = null) {
        val now = System.currentTimeMillis()
        if (key != null && key == lastKey && now - lastAt < MERGE_MS) { lastAt = now; return }
        lastKey = key; lastAt = now
        val u = undo.getOrPut(scene) { ArrayDeque() }
        u.addLast(before)
        while (u.size > MAX_STEPS) u.removeFirst()
        redo[scene]?.clear()
        tick.value++
    }

    fun canUndo(scene: String) = undo[scene]?.isNotEmpty() == true
    fun canRedo(scene: String) = redo[scene]?.isNotEmpty() == true

    /** Ambil keadaan sebelumnya; keadaan [current] disimpan supaya bisa di-redo. */
    fun popUndo(scene: String, current: List<Source>): List<Source>? {
        val prev = undo[scene]?.removeLastOrNull() ?: return null
        redo.getOrPut(scene) { ArrayDeque() }.addLast(current)
        lastKey = null; tick.value++
        return prev
    }

    fun popRedo(scene: String, current: List<Source>): List<Source>? {
        val next = redo[scene]?.removeLastOrNull() ?: return null
        undo.getOrPut(scene) { ArrayDeque() }.addLast(current)
        lastKey = null; tick.value++
        return next
    }
}
