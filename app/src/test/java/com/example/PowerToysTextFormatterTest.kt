package com.example

import com.example.ocr.OcrWordBox
import com.example.ocr.PowerToysTextFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class PowerToysTextFormatterTest {

    @Test
    fun sortsLinesTopToBottomAndWordsLeftToRight() {
        val words = listOf(
            OcrWordBox("world", left = 110f, top = 10f, right = 180f, bottom = 30f),
            OcrWordBox("line", left = 95f, top = 40f, right = 145f, bottom = 60f),
            OcrWordBox("Hello", left = 20f, top = 10f, right = 90f, bottom = 30f),
            OcrWordBox("Second", left = 20f, top = 40f, right = 85f, bottom = 60f)
        )

        val formatted = PowerToysTextFormatter.format(words)
        assertEquals("Hello world\nSecond line", formatted)
    }

    @Test
    fun detectsParagraphBreakWhenVerticalGapExceedsOnePointFiveLineHeight() {
        // Line height = 20px. Gap between line 1 (bottom=30) and line 2 (top=38) is 8px (<= 30px) -> single newline
        // Gap between line 2 (bottom=58) and line 3 (top=96) is 38px (> 1.5 * 20 = 30px) -> paragraph break (\n\n)
        val words = listOf(
            OcrWordBox("First", 10f, 10f, 60f, 30f),
            OcrWordBox("line", 70f, 10f, 110f, 30f),
            OcrWordBox("Second", 10f, 38f, 75f, 58f),
            OcrWordBox("line", 85f, 38f, 125f, 58f),
            OcrWordBox("New", 10f, 96f, 50f, 116f),
            OcrWordBox("paragraph", 60f, 96f, 150f, 116f)
        )

        val formatted = PowerToysTextFormatter.format(words)
        assertEquals("First line\nSecond line\n\nNew paragraph", formatted)
    }

    @Test
    fun keepsDistinctVisualLinesSeparateWithoutJoining() {
        val words = listOf(
            OcrWordBox("Item A", 10f, 10f, 80f, 30f),
            OcrWordBox("Item B", 10f, 34f, 80f, 54f),
            OcrWordBox("Item C", 10f, 58f, 80f, 78f)
        )

        val formatted = PowerToysTextFormatter.format(words)
        assertEquals("Item A\nItem B\nItem C", formatted)
    }

    @Test
    fun preservesColumnSpacingBasedOnHorizontalGap() {
        // avgCharWidth ~ 10px; gap = 45px (> 2.2x) -> preserves extra visual spacing
        val words = listOf(
            OcrWordBox("Key", 10f, 10f, 40f, 30f),
            OcrWordBox("Value", 85f, 10f, 135f, 30f)
        )

        val formatted = PowerToysTextFormatter.format(words)
        assertEquals("Key    Value", formatted)
    }

    @Test
    fun flattensLineBreaksForFlatCopy() {
        val multi = "Line one\nLine two\n\nParagraph two"
        assertEquals("Line one Line two Paragraph two", PowerToysTextFormatter.flattenLineBreaks(multi))
    }
}
