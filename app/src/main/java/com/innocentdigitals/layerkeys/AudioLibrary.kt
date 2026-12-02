package com.innocentdigitals.layerkeys

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** App-private copies of imported stems / loops. */
class AudioLibrary(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun list(): List<String> = dir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()
    fun file(name: String): File = File(dir, name)
    fun exists(name: String): Boolean = File(dir, name).exists()
    fun sizeMb(name: String): Long = File(dir, name).length() / (1024 * 1024)
    fun delete(name: String): Boolean = File(dir, name).delete()

    private fun queryName(uri: Uri): String? = try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }

    fun import(uri: Uri): String? {
        var name = queryName(uri) ?: "audio_${System.currentTimeMillis()}"
        name = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val dest = File(dir, name)
        val input = ctx.contentResolver.openInputStream(uri) ?: return null
        input.use { ins -> dest.outputStream().use { outs -> ins.copyTo(outs, 1 shl 16) } }
        return name
    }
}
