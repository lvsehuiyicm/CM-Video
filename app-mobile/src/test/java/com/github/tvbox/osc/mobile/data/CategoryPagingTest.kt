package com.github.tvbox.osc.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryPagingTest {

    @Test fun hugePageCountIsCapped() {
        assertEquals(9_999, pageCountOf(Int.MAX_VALUE, 1, false))
    }

    @Test fun emptyPageEndsPaging() {
        assertEquals(2, pageCountOf(Int.MAX_VALUE, 2, true))
    }

    @Test fun normalPageCountIsKept() {
        assertEquals(3, pageCountOf(3, 2, false))
    }

    @Test fun pageBeyondReportedCountStaysAtCurrentPage() {
        assertEquals(3, pageCountOf(1, 3, false))
    }

    @Test fun unknownCountAllowsOneMoreRequestAfterEachNonemptyPage() {
        assertEquals(2, pageCountOf(0, 1, false))
        assertEquals(3, pageCountOf(0, 2, false))
        assertEquals(3, pageCountOf(-1, 2, false))
        assertEquals(3, pageCountOf(0, 3, true))
    }

    @Test fun explicitLastPageIsRespected() {
        assertEquals(1, pageCountOf(1, 1, false))
        assertEquals(2, pageCountOf(2, 2, false))
    }

    @Test fun unknownCountStopsAtTheSafetyLimit() {
        assertEquals(9_999, pageCountOf(0, 9_999, false))
    }

    @Test fun echoedPageStuckAtFirstStillAdvances() {
        assertEquals(2, loadedPageOf(1, 2))
    }

    @Test fun echoedPageAheadIsTrusted() {
        assertEquals(3, loadedPageOf(3, 2))
    }
}
