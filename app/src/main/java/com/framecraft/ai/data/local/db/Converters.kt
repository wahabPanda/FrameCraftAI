package com.framecraft.ai.data.local.db

import androidx.room.TypeConverter
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.TimedCaptionCue
import com.framecraft.ai.domain.model.WatermarkConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @TypeConverter
    fun fromStringList(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromTimedCueList(value: List<TimedCaptionCue>): String = json.encodeToString(value)

    @TypeConverter
    fun toTimedCueList(value: String): List<TimedCaptionCue> =
        runCatching { json.decodeFromString<List<TimedCaptionCue>>(value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromLanguageConfig(value: LanguageConfig): String = json.encodeToString(value)

    @TypeConverter
    fun toLanguageConfig(value: String): LanguageConfig =
        json.decodeFromString(value)

    @TypeConverter
    fun fromCaptionStyleConfig(value: CaptionStyleConfig): String = json.encodeToString(value)

    @TypeConverter
    fun toCaptionStyleConfig(value: String): CaptionStyleConfig =
        runCatching { json.decodeFromString<CaptionStyleConfig>(value) }
            .getOrDefault(CaptionStyleConfig())

    @TypeConverter
    fun fromWatermarkConfig(value: WatermarkConfig): String = json.encodeToString(value)

    @TypeConverter
    fun toWatermarkConfig(value: String): WatermarkConfig =
        runCatching { json.decodeFromString<WatermarkConfig>(value) }
            .getOrDefault(WatermarkConfig())
}
