package com.barsil.studio.project

const val MIN_CLIP_MS = 100L

data class Clip(val uri: String, val sourceMs: Long, val startMs: Long = 0, val endMs: Long = sourceMs) {
    val lengthMs get() = endMs - startMs
}

fun List<Clip>.startOf(index: Int) = take(index).sumOf { it.lengthMs }

/** Posisi timeline menjadi (indeks klip, posisi di dalam klip). */
fun List<Clip>.locate(positionMs: Long): Pair<Int, Long> {
    var rest = positionMs.coerceAtLeast(0)
    forEachIndexed { i, c ->
        if (rest < c.lengthMs || i == lastIndex) return i to rest.coerceAtMost(c.lengthMs)
        rest -= c.lengthMs
    }
    return 0 to 0L
}

private fun List<Clip>.replace(index: Int, vararg new: Clip) = take(index) + new + drop(index + 1)

fun List<Clip>.split(positionMs: Long): List<Clip> {
    val (i, at) = locate(positionMs)
    val c = getOrNull(i) ?: return this
    if (at < MIN_CLIP_MS || c.lengthMs - at < MIN_CLIP_MS) return this
    return replace(i, c.copy(endMs = c.startMs + at), c.copy(startMs = c.startMs + at))
}

fun List<Clip>.trimStart(positionMs: Long): List<Clip> {
    val (i, at) = locate(positionMs)
    val c = getOrNull(i) ?: return this
    if (at <= 0 || c.lengthMs - at < MIN_CLIP_MS) return this
    return replace(i, c.copy(startMs = c.startMs + at))
}

fun List<Clip>.trimEnd(positionMs: Long): List<Clip> {
    val (i, at) = locate(positionMs)
    val c = getOrNull(i) ?: return this
    if (at < MIN_CLIP_MS || at >= c.lengthMs) return this
    return replace(i, c.copy(endMs = c.startMs + at))
}
