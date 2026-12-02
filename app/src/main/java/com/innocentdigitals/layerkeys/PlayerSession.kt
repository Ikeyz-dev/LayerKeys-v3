package com.innocentdigitals.layerkeys

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class PlayerTrack(
    val id: Int,          // native handle
    val file: String,
    val durationSec: Float,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val loop: Boolean = true
)

/** Process-wide player state: survives the Activity/ViewModel being destroyed while audio keeps running. */
object PlayerSession {
    val tracks = mutableStateListOf<PlayerTrack>()
    var playing by mutableStateOf(false)
    var position by mutableStateOf(0f)
    var restored = false
    var master by mutableStateOf(0.8f)

    val duration: Float
        get() = tracks.maxOfOrNull { it.durationSec } ?: 0f
}

/** Remembers which stems were loaded so they can be reloaded on the next launch. */
class PlayerStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun save(tracks: List<PlayerTrack>, master: Float) {
        val arr = JSONArray()
        for (t in tracks) {
            val o = JSONObject()
            o.put("file", t.file)
            o.put("volume", t.volume.toDouble())
            o.put("muted", t.muted)
            o.put("loop", t.loop)
            arr.put(o)
        }
        sp.edit().putString("tracks", arr.toString()).putFloat("master", master).apply()
    }

    fun master(): Float = sp.getFloat("master", 0.8f)

    fun load(): List<PlayerTrack> {
        val s = sp.getString("tracks", null) ?: return emptyList()
        return try {
            val arr = JSONArray(s)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                PlayerTrack(
                    id = -1, file = o.getString("file"), durationSec = 0f,
                    volume = o.optDouble("volume", 1.0).toFloat(),
                    muted = o.optBoolean("muted", false),
                    loop = o.optBoolean("loop", true)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
