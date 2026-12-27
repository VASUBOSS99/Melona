package org.fossify.musicplayer.helpers

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.json.JSONObject
import java.util.UUID
import kotlin.math.ln

data class CustomEqPreset(
    val id: String,
    val name: String,
    val bandsHzToDb: Map<Int, Float>,
    val bassStrength: Int = 0,
    val trebleTilt: Int = 0
)

/**
 * Parses, interpolates, persists, and exports custom equalizer presets.
 * Supports Melona JSON, AutoEQ GraphicEQ (.txt), and simple freq/dB CSV lines.
 */
object EqualizerPresetHelper {
    private const val MAX_DB = 15f
    private const val MIN_DB = -15f
    private const val KHZ_MULTIPLIER = 1000f
    private const val MAX_BASS = 1000
    private const val MAX_TREBLE = 100
    private const val MIN_TREBLE = -100
    private const val GROUP_DB = 3
    private const val GRAPHIC_EQ_PREFIX = "graphiceq:"

    private val gson = Gson()
    private val freqLineRegex = Regex(
        """^\s*([0-9]+(?:\.[0-9]+)?)\s*(khz|hz)?\s*[,:=;\s]\s*([+-]?[0-9]+(?:\.[0-9]+)?)\s*(?:db)?\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun loadCustomPresets(config: Config): MutableList<CustomEqPreset> {
        return try {
            val type = object : TypeToken<MutableList<CustomEqPreset>>() {}.type
            gson.fromJson<MutableList<CustomEqPreset>>(config.equalizerCustomPresetsJson, type) ?: mutableListOf()
        } catch (ignored: Exception) {
            mutableListOf()
        }
    }

    fun saveCustomPresets(config: Config, presets: List<CustomEqPreset>) {
        config.equalizerCustomPresetsJson = gson.toJson(presets)
    }

    fun toJson(preset: CustomEqPreset): String {
        val obj = JSONObject()
        obj.put("name", preset.name)
        obj.put("bass", preset.bassStrength)
        obj.put("treble", preset.trebleTilt)
        val bandsObj = JSONObject()
        preset.bandsHzToDb.toSortedMap().forEach { (freq, db) ->
            bandsObj.put(freq.toString(), db.toDouble())
        }
        obj.put("bands", bandsObj)
        return obj.toString(2)
    }

    fun parsePresetFile(fallbackName: String, rawContent: String): CustomEqPreset? {
        val content = rawContent.trim()
        if (content.isEmpty()) return null
        return parseJson(fallbackName, content)
            ?: parseGraphicEq(fallbackName, content)
            ?: parseKeyValueLines(fallbackName, content)
    }

    private fun parseJson(fallbackName: String, content: String): CustomEqPreset? {
        if (!content.startsWith("{")) return null
        return try {
            val obj = JSONObject(content)
            val name = obj.optString("name", fallbackName).ifBlank { fallbackName }
            val bass = obj.optInt("bass", 0).coerceIn(0, MAX_BASS)
            val treble = obj.optInt("treble", 0).coerceIn(MIN_TREBLE, MAX_TREBLE)
            val bandsObj = obj.optJSONObject("bands") ?: return null
            val map = LinkedHashMap<Int, Float>()
            val keys = bandsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val freq = key.replace("Hz", "", ignoreCase = true).trim().toIntOrNull() ?: continue
                val db = bandsObj.optDouble(key, Double.NaN)
                if (!db.isNaN()) {
                    map[freq] = db.toFloat().coerceIn(MIN_DB, MAX_DB)
                }
            }
            if (map.isEmpty()) null else CustomEqPreset(UUID.randomUUID().toString(), name, map, bass, treble)
        } catch (ignored: Exception) {
            null
        }
    }

    private fun parseGraphicEq(fallbackName: String, content: String): CustomEqPreset? {
        val line = content.lineSequence().firstOrNull { it.trim().lowercase().startsWith(GRAPHIC_EQ_PREFIX) }
            ?: return null
        val payload = line.substringAfter(":")
        val map = LinkedHashMap<Int, Float>()
        payload.split(";").forEach { token ->
            val parts = token.trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                val freq = parts[0].toFloatOrNull()?.toInt()
                val db = parts[1].toFloatOrNull()
                if (freq != null && freq > 0 && db != null) {
                    map[freq] = db.coerceIn(MIN_DB, MAX_DB)
                }
            }
        }
        return if (map.isEmpty()) null else CustomEqPreset(UUID.randomUUID().toString(), fallbackName, map)
    }

    private fun parseKeyValueLines(fallbackName: String, content: String): CustomEqPreset? {
        val map = LinkedHashMap<Int, Float>()
        content.lineSequence().forEach { line ->
            val match = freqLineRegex.matchEntire(line) ?: return@forEach
            val rawFreq = match.groupValues[1].toFloatOrNull() ?: return@forEach
            val unit = match.groupValues[2].lowercase()
            val freqHz = (if (unit == "khz") rawFreq * KHZ_MULTIPLIER else rawFreq).toInt()
            val db = match.groupValues[GROUP_DB].toFloatOrNull() ?: return@forEach
            if (freqHz > 0) {
                map[freqHz] = db.coerceIn(MIN_DB, MAX_DB)
            }
        }
        return if (map.isEmpty()) null else CustomEqPreset(UUID.randomUUID().toString(), fallbackName, map)
    }

    fun interpolateBandDb(preset: CustomEqPreset, targetFreqHz: Int): Float {
        if (preset.bandsHzToDb.isEmpty()) return 0f
        val sorted = preset.bandsHzToDb.entries.sortedBy { it.key }
        if (targetFreqHz <= sorted.first().key) return sorted.first().value
        if (targetFreqHz >= sorted.last().key) return sorted.last().value

        for (i in 0 until sorted.lastIndex) {
            val low = sorted[i]
            val high = sorted[i + 1]
            if (targetFreqHz in low.key..high.key) {
                val span = ln(high.key.toDouble()) - ln(low.key.toDouble())
                val t = if (span > 0.0) {
                    ((ln(targetFreqHz.toDouble()) - ln(low.key.toDouble())) / span).toFloat()
                } else {
                    0f
                }
                return (low.value + (high.value - low.value) * t).coerceIn(MIN_DB, MAX_DB)
            }
        }
        return 0f
    }
}
