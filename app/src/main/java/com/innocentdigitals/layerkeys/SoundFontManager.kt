package com.innocentdigitals.layerkeys

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

class SoundFontManager(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "soundfonts").apply { mkdirs() }

    fun list(): List<String> =
        dir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    fun path(name: String): String = File(dir, name).absolutePath
    fun exists(name: String): Boolean = name.isNotEmpty() && File(dir, name).isFile
    fun sizeMb(name: String): Long = File(dir, name).length() / (1024 * 1024)
    fun delete(name: String): Boolean = File(dir, name).delete()

    private fun queryName(uri: Uri): String? {
        return try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Copies the picked file into app storage. Returns the stored name, or null if it is not a valid SF2. */
    fun import(uri: Uri): String? {
        var name = queryName(uri) ?: "soundfont_${System.currentTimeMillis()}.sf2"
        name = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val dest = File(dir, name)
        val input = ctx.contentResolver.openInputStream(uri) ?: return null
        input.use { ins ->
            dest.outputStream().use { outs -> ins.copyTo(outs, 1 shl 16) }
        }
        if (!isSf2(dest)) {
            dest.delete()
            return null
        }
        return name
    }

    private fun isSf2(f: File): Boolean {
        return try {
            f.inputStream().use { s ->
                val h = ByteArray(12)
                if (s.read(h) != 12) return false
                String(h, 0, 4, Charsets.US_ASCII) == "RIFF" && String(h, 8, 4, Charsets.US_ASCII) == "sfbk"
            }
        } catch (e: Exception) {
            false
        }
    }
}
