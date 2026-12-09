package com.example.ocr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure bounding-box representation of a recognized OCR word token.
 */
data class OcrWordBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(1f, right - left)
    val height: Float get() = max(1f, bottom - top)
    val centerY: Float get() = (top + bottom) * 0.5f
    val avgCharWidth: Float get() = width / max(1, text.length)
}

private data class VisualLine(
    val words: MutableList<OcrWordBox>
) {
    val top: Float get() = words.minOf { it.top }
    val bottom: Float get() = words.maxOf { it.bottom }
    val height: Float get() = max(1f, bottom - top)
    val avgHeight: Float get() = words.map { it.height }.average().toFloat().coerceAtLeast(1f)
    val centerY: Float get() = words.map { it.centerY }.average().toFloat()
}

/**
 * Reconstructs clean, layout-faithful text from OCR word bounding boxes,
 * modeled after Windows PowerToys Text Extractor:
 *  a. Sorts visual lines top-to-bottom and words left-to-right.
 *  b. Preserves line breaks strictly as they appear on screen.
 *  c. Inserts a paragraph break (blank line) when vertical gap > 1.5x normal line height.
 *  d. Preserves word spacing and wide column gaps based on horizontal gaps.
 *  e. Collapses redundant blank lines while preserving paragraph breaks.
 *  f. Never merges two distinct visual lines into a single line unless they share the same row.
 */
object PowerToysTextFormatter {

    private val NO_LEADING_SPACE_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '।')
    private val NO_TRAILING_SPACE_PUNCTUATION = setOf('(', '[', '{')

    fun format(rawWords: List<OcrWordBox>): String {
        val words = rawWords
            .mapNotNull { box ->
                val cleaned = box.text.trim()
                if (cleaned.isEmpty()) null else box.copy(text = cleaned)
            }
        if (words.isEmpty()) return ""

        // 1. Group words into visual horizontal lines without merging separate rows
        val sortedForGrouping = words.sortedWith(compareBy<OcrWordBox> { it.centerY }.thenBy { it.left })
        val lines = mutableListOf<VisualLine>()

        for (word in sortedForGrouping) {
            val matchingLine = lines.minByOrNull { line -> abs(line.centerY - word.centerY) }
                ?.takeIf { line -> belongsToSameVisualLine(line, word) }

            if (matchingLine != null) {
                matchingLine.words.add(word)
            } else {
                lines.add(VisualLine(mutableListOf(word)))
            }
        }

        // 2. Sort lines top-to-bottom and words within each line left-to-right
        lines.sortWith(compareBy<VisualLine> { it.top }.thenBy { it.centerY })
        lines.forEach { line ->
            line.words.sortWith(compareBy<OcrWordBox> { it.left }.thenBy { it.top })
        }

        // 3. Determine normal line height (median height across visual lines)
        val sortedHeights = lines.map { it.avgHeight }.sorted()
        val normalLineHeight = if (sortedHeights.size % 2 == 1) {
            sortedHeights[sortedHeights.size / 2]
        } else {
            val mid = sortedHeights.size / 2
            (sortedHeights[mid - 1] + sortedHeights[mid]) * 0.5f
        }.coerceAtLeast(1f)

        // 4. Rebuild lines and paragraphs
        val builder = StringBuilder()
        var previousLine: VisualLine? = null

        for (line in lines) {
            val lineText = buildLineText(line)
            if (lineText.isEmpty()) continue

            if (previousLine != null) {
                val verticalGap = line.top - previousLine.bottom
                if (verticalGap > normalLineHeight * 1.5f) {
                    builder.append("\n\n")
                } else {
                    builder.append('\n')
                }
            }
            builder.append(lineText)
            previousLine = line
        }

        // 5. Remove extra blank lines (>2 newlines) while preserving single paragraph breaks
        return builder
            .toString()
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /**
     * Flattens single line breaks into spaces for "Copy Without Line Breaks",
     * keeping text clean and readable.
     */
    fun flattenLineBreaks(text: String): String {
        return text
            .replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex(" {2,}"), " ")
            .trim()
    }

    private fun belongsToSameVisualLine(line: VisualLine, word: OcrWordBox): Boolean {
        val overlapTop = max(line.top, word.top)
        val overlapBottom = min(line.bottom, word.bottom)
        val verticalOverlap = max(0f, overlapBottom - overlapTop)
        val minHeight = min(line.avgHeight, word.height).coerceAtLeast(1f)
        val overlapRatio = verticalOverlap / minHeight
        val centerDistance = abs(line.centerY - word.centerY)
        return overlapRatio >= 0.45f && centerDistance <= minHeight * 0.65f
    }

    private fun buildLineText(line: VisualLine): String {
        val words = line.words
        if (words.isEmpty()) return ""
        if (words.size == 1) return words[0].text

        val charWidths = words.map { it.avgCharWidth }.sorted()
        val medianCharWidth = charWidths[charWidths.size / 2].coerceAtLeast(2f)

        val sb = StringBuilder()
        for (index in words.indices) {
            val current = words[index]
            if (index > 0) {
                val prev = words[index - 1]
                val gap = current.left - prev.right
                val currentFirst = current.text.firstOrNull()
                val prevLast = prev.text.lastOrNull()

                val tightlyAttachedPunctuation =
                    gap <= medianCharWidth * 0.25f &&
                        (currentFirst in NO_LEADING_SPACE_PUNCTUATION || prevLast in NO_TRAILING_SPACE_PUNCTUATION)

                if (!tightlyAttachedPunctuation) {
                    val spaceCount = when {
                        gap <= medianCharWidth * 2.2f -> 1
                        else -> (gap / medianCharWidth).roundToInt().coerceIn(2, 4)
                    }
                    repeat(spaceCount) { sb.append(' ') }
                }
            }
            sb.append(current.text)
        }
        return sb.toString().trimEnd()
    }
}
