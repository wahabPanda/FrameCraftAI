package com.framecraft.ai.pipeline

import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.ScriptType
import com.framecraft.ai.domain.model.TimedCaptionCue
import com.framecraft.ai.domain.model.TimedWord
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max

object CaptionTimingEngine {

    fun buildSceneCues(
        narration: String,
        captionPhrases: List<String>,
        language: LanguageConfig,
        sceneStartMs: Long,
        sceneEndMs: Long,
        speechStartOffsetMs: Long,
        speechEndOffsetMs: Long
    ): List<TimedCaptionCue> {
        val rawPhrases = captionPhrases
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { splitIntoReadablePhrases(narration, language) }

        if (rawPhrases.isEmpty()) return emptyList()

        val sceneDuration = max(400L, sceneEndMs - sceneStartMs)
        val speechStart = sceneStartMs + speechStartOffsetMs.coerceIn(0L, sceneDuration - 200L)
        val speechEnd = sceneStartMs + speechEndOffsetMs.coerceIn(speechStart - sceneStartMs + 200L, sceneDuration)
        val spokenDuration = max(250L, speechEnd - speechStart)

        val phraseWeights = rawPhrases.map { phraseWeight(it) }
        val totalWeight = phraseWeights.sum().coerceAtLeast(1.0)

        var cursorMs = speechStart
        return rawPhrases.mapIndexed { idx, phrase ->
            val cueStart = if (idx == 0) sceneStartMs else cursorMs
            val fraction = phraseWeights[idx] / totalWeight
            val allocated = (spokenDuration * fraction).toLong().coerceAtLeast(150L)
            val cueEnd = if (idx == rawPhrases.lastIndex) {
                sceneEndMs
            } else {
                (cursorMs + allocated).coerceAtMost(speechEnd)
            }
            cursorMs = cueEnd

            val wordSpans = tokenizeWordSpans(phrase, language)
            val wordTimed = distributeWordTimings(
                wordSpans = wordSpans,
                startMs = if (idx == 0) speechStart else cueStart,
                endMs = if (idx == rawPhrases.lastIndex) speechEnd else cueEnd
            )
            TimedCaptionCue(
                text = phrase,
                startMs = cueStart,
                endMs = max(cueStart + 120L, cueEnd),
                wordTimings = wordTimed
            )
        }
    }

    fun tokenizeWordSpans(text: String, language: LanguageConfig): List<WordSpan> {
        if (text.isBlank()) return emptyList()
        return if (language.scriptType == ScriptType.CJK) {
            tokenizeWithBreakIterator(text, Locale.forLanguageTag(language.code))
        } else {
            tokenizeWhitespaceRuns(text)
        }
    }

    private fun tokenizeWhitespaceRuns(text: String): List<WordSpan> {
        val result = mutableListOf<WordSpan>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length) break
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            val end = i
            val token = text.substring(start, end)
            if (token.any { !isPunctuationOnly(it) }) {
                result += WordSpan(token, start, end)
            }
        }
        return if (result.isEmpty()) listOf(WordSpan(text.trim(), 0, text.length)) else result
    }

    private fun tokenizeWithBreakIterator(text: String, locale: Locale): List<WordSpan> {
        val iterator = BreakIterator.getWordInstance(locale)
        iterator.setText(text)
        val spans = mutableListOf<WordSpan>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val token = text.substring(start, end)
            if (token.isNotBlank() && token.any { !isPunctuationOnly(it) }) {
                spans += WordSpan(token, start, end)
            }
            start = end
            end = iterator.next()
        }
        return if (spans.isEmpty()) listOf(WordSpan(text.trim(), 0, text.length)) else spans
    }

    private fun distributeWordTimings(
        wordSpans: List<WordSpan>,
        startMs: Long,
        endMs: Long
    ): List<TimedWord> {
        if (wordSpans.isEmpty()) return emptyList()
        val totalSpanMs = max(120L, endMs - startMs)
        val weights = wordSpans.map { span ->
            val baseChars = span.word.count { ch ->
                !ch.isWhitespace() && Character.getType(ch) != Character.NON_SPACING_MARK.toInt()
            }.coerceAtLeast(1)
            val pauseBonus = if (span.word.lastOrNull() in setOf('.', '۔', '!', '?', '،', ',')) 1.8 else 0.0
            baseChars.toDouble() + pauseBonus
        }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var cursor = startMs
        return wordSpans.mapIndexed { index, span ->
            val wStart = cursor
            val wEnd = if (index == wordSpans.lastIndex) {
                endMs
            } else {
                val slice = (totalSpanMs * (weights[index] / totalWeight)).toLong().coerceAtLeast(60L)
                (cursor + slice).coerceAtMost(endMs)
            }
            cursor = wEnd
            TimedWord(
                word = span.word,
                startCharIndex = span.start,
                endCharIndex = span.end,
                startMs = wStart,
                endMs = max(wStart + 50L, wEnd)
            )
        }
    }

    private fun splitIntoReadablePhrases(narration: String, language: LanguageConfig): List<String> {
        val clean = narration.trim()
        if (clean.isEmpty()) return emptyList()
        return if (language.scriptType == ScriptType.CJK) {
            clean.chunked(12)
        } else {
            val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
            words.chunked(4).map { it.joinToString(" ") }
        }
    }

    private fun phraseWeight(phrase: String): Double {
        val chars = phrase.count { !it.isWhitespace() }.coerceAtLeast(1)
        val pauseCount = phrase.count { it in setOf('.', '۔', '!', '?', '،', ',', ';', '؛') }
        return chars.toDouble() + pauseCount * 2.5
    }

    private fun isPunctuationOnly(ch: Char): Boolean =
        Character.getType(ch) in setOf(
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt()
        )

    data class WordSpan(val word: String, val start: Int, val end: Int)
}
