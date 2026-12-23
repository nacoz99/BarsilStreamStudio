package com.barsil.studio.project

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Project(
    val id: String, val name: String, val uri: String, val isVideo: Boolean,
    val width: Int, val height: Int, val editedAt: Long,
    val clips: List<Clip> = emptyList()
) {
    val resolution get() = if (width > 0 && height > 0) "${width}×$height" else "Resolusi tidak diketahui"
}

class ProjectStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "projects.json"))

    private fun readClips(a: JSONArray?): List<Clip> = List(a?.length() ?: 0) { i ->
        a!!.getJSONObject(i).run { Clip(getString("uri"), getLong("source"), getLong("start"), getLong("end")) }
    }

    fun load(): List<Project> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching {
            val a = JSONArray(String(file.readFully()))
            List(a.length()) { i ->
                a.getJSONObject(i).run {
                    Project(getString("id"), getString("name"), getString("uri"), getBoolean("video"),
                        getInt("w"), getInt("h"), getLong("editedAt"), readClips(optJSONArray("clips")))
                }
            }
        }.getOrElse {
            // Simpan salinan file rusak supaya tidak tertimpa
            file.baseFile.copyTo(File(file.baseFile.path + ".rusak"), overwrite = true)
            emptyList()
        }
    }

    fun save(projects: List<Project>) {
        val a = JSONArray()
        projects.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("uri", it.uri)
                .put("video", it.isVideo).put("w", it.width).put("h", it.height).put("editedAt", it.editedAt)
                .put("clips", JSONArray(it.clips.map { c -> JSONObject().put("uri", c.uri)
                    .put("source", c.sourceMs).put("start", c.startMs).put("end", c.endMs) })))
        }
        val out = file.startWrite()
        try {
            out.write(a.toString().toByteArray()); file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out); throw e
        }
    }
}
