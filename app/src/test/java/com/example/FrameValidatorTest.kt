package com.example

import com.example.capture.FrameValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameValidatorTest {

    @Test
    fun detectsCompletelyBlackUninitializedFrame() {
        val blackArgb = 0xFF000000.toInt()
        assertTrue(FrameValidator.isBlankOrBlackGrid(1080, 2400) { _, _ -> blackArgb })
    }

    @Test
    fun detectsCompletelyTransparentBuffer() {
        assertTrue(FrameValidator.isBlankOrBlackGrid(1080, 2400) { _, _ -> 0x00000000 })
    }

    @Test
    fun acceptsDarkModeScreenWithVisibleUiContent() {
        val obsidianDarkArgb = 0xFF0B0E14.toInt()
        assertFalse(FrameValidator.isBlankOrBlackGrid(1080, 2400) { _, _ -> obsidianDarkArgb })
    }

    @Test
    fun acceptsAmoledBlackBackgroundWithTextRegion() {
        val blackArgb = 0xFF000000.toInt()
        val whiteArgb = 0xFFFFFFFF.toInt()
        val isBlank = FrameValidator.isBlankOrBlackGrid(1080, 2400) { x, y ->
            if (x in 200..800 && y in 600..900) whiteArgb else blackArgb
        }
        assertFalse(isBlank)
    }
}
