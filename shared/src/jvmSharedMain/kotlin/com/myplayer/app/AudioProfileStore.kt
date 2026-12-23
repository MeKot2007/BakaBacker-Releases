package com.myplayer.app

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Старый JSON остаётся снимком. Между снимками пишем только обработанные треки. */
class AudioProfileStore(directory: File) {
    private val snapshot = File(directory, "wave_audio_profiles.json")
    private val journal = File(directory, "wave_audio_profiles.jsonl")

    private companion object {
        val lock = Any()
    }

    private fun encode(p: TrackAudioProfile) = JSONObject().apply {
        put("da", p.dateAdded)
        if (!p.genre.isNullOrBlank()) put("g", p.genre)
        put("y", p.year)
        put("e", if (p.energy.isFinite()) p.energy.toDouble() else -1.0)
        put("b", p.bpm)
        if (p.retryAfterMs != 0L) put("retry", p.retryAfterMs)
    }

    private fun decode(id: Long, o: JSONObject) = TrackAudioProfile(
        trackId = id,
        dateAdded = o.optLong("da", 0L),
        genre = o.optString("g", "").takeIf { it.isNotBlank() },
        year = o.optInt("y", 0),
        energy = o.optDouble("e", -1.0).toFloat(),
        bpm = o.optInt("b", 0),
        retryAfterMs = o.optLong("retry", 0L)
    )

    fun load(): MutableMap<Long, TrackAudioProfile> = synchronized(lock) {
        val out = HashMap<Long, TrackAudioProfile>()
        if (snapshot.exists()) runCatching {
            val root = JSONObject(snapshot.readText())
            for (key in root.keys()) {
                val id = key.toLongOrNull() ?: continue
                out[id] = decode(id, root.optJSONObject(key) ?: continue)
            }
        }
        if (journal.exists()) runCatching {
            journal.forEachLine { line ->
                if (line.isNotBlank()) runCatching {
                    val obj = JSONObject(line)
                    val id = obj.getLong("id")
                    out[id] = decode(id, obj)
                }
            }
        }
        out
    }

    fun append(batch: Collection<TrackAudioProfile>): Boolean = synchronized(lock) {
        if (batch.isEmpty()) return true
        try {
            java.io.FileOutputStream(journal, true).bufferedWriter().use { writer ->
                // Отделяем оборванную запись после аварийного завершения приложения.
                writer.newLine()
                for (p in batch) {
                    writer.write(encode(p).put("id", p.trackId).toString())
                    writer.newLine()
                }
            }
            true
        } catch (_: IOException) {
            false
        }
    }

    fun compact(profiles: Map<Long, TrackAudioProfile>): Boolean = synchronized(lock) {
        val tmp = File(snapshot.parentFile, snapshot.name + ".tmp")
        try {
            tmp.bufferedWriter().use { writer ->
                writer.write("{")
                var first = true
                for ((id, p) in profiles) {
                    if (!first) writer.write(",")
                    first = false
                    writer.write("\"$id\":")
                    writer.write(encode(p).toString())
                }
                writer.write("}")
            }
            Files.move(tmp.toPath(), snapshot.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            journal.delete()
            true
        } catch (_: IOException) {
            false
        } finally {
            tmp.delete()
        }
    }

    fun clear() = synchronized(lock) {
        journal.delete()
        snapshot.delete()
    }
}
