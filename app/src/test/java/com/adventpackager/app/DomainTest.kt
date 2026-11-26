package com.adventpackager.app

import com.adventpackager.app.domain.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DomainTest {
    private fun tile(day: Int) = CalendarTile("c", day, TilePayload.TextLetter("t", "b"), null, 1, null)
    private fun st(d: Int, open: Boolean) = TileUserState("c", d, if (open) 5L else null)

    @Test fun beforeDecemberIsLocked() =
        assertEquals(TileSlotStatus.LOCKED, UnlockEvaluator.status(2026, 1, tile(1), null, LocalDate.of(2026, 11, 30)))
    @Test fun dec1Unlockable() =
        assertEquals(TileSlotStatus.UNLOCKABLE_TODAY, UnlockEvaluator.status(2026, 1, tile(1), null, LocalDate.of(2026, 12, 1)))
    @Test fun dec24vs25() {
        assertEquals(TileSlotStatus.LOCKED, UnlockEvaluator.status(2026, 24, tile(24), null, LocalDate.of(2026, 12, 23)))
        assertEquals(TileSlotStatus.UNLOCKABLE_TODAY, UnlockEvaluator.status(2026, 24, tile(24), null, LocalDate.of(2026, 12, 25)))
    }
    @Test fun catchUpAllowsOldDays() =
        assertEquals(TileSlotStatus.UNLOCKABLE_TODAY, UnlockEvaluator.status(2026, 3, tile(3), null, LocalDate.of(2026, 12, 20)))
    @Test fun openedAndComingSoon() {
        assertEquals(TileSlotStatus.OPENED, UnlockEvaluator.status(2026, 3, tile(3), st(3, true), LocalDate.of(2026, 12, 20)))
        assertEquals(TileSlotStatus.COMING_SOON, UnlockEvaluator.status(2026, 4, null, null, LocalDate.of(2026, 12, 20)))
    }
    @Test fun previewClockWorks() {
        val clock = FixedClockProvider(LocalDate.of(2026, 12, 12))
        assertEquals(TileSlotStatus.UNLOCKABLE_TODAY, UnlockEvaluator.status(2026, 12, tile(12), null, clock.today()))
    }
    @Test fun answerNormalisation() {
        val h = AnswerHasher.hash("s", "snow man")
        assertTrue(AnswerHasher.matches("s", "  SNOW   Man ", h))
        assertFalse(AnswerHasher.matches("s", "sleigh", h))
        assertFalse(AnswerHasher.matches("other", "snow man", h))
    }
    @Test fun deltaPolicy() {
        assertTrue(DeltaMergePolicy.shouldUpdateMetadata(2, 2)); assertFalse(DeltaMergePolicy.shouldUpdateMetadata(1, 2))
        assertTrue(DeltaMergePolicy.shouldUpsertTile(5, null)); assertTrue(DeltaMergePolicy.shouldUpsertTile(5, 5))
        assertFalse(DeltaMergePolicy.shouldUpsertTile(4, 5))
    }
}
