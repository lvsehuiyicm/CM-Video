package com.github.tvbox.osc.mobile.ui.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

class PosterGridTest {
    @Test fun columnBreakpoints() {
        listOf(480, 600, 800, 1000, 1200).forEachIndexed { index, width ->
            assertEquals(index + 3, standardPosterColumns(width - 1))
            assertEquals(index + 4, standardPosterColumns(width))
        }
    }

    @Test fun tabletContentWidths() {
        assertEquals(5, standardPosterColumns(800 - 24))
        assertEquals(8, standardPosterColumns(1280 - 24))
        assertEquals(6, standardPosterColumns(1280 - 280 - 24))
    }
}
