package com.larpsmp.moneyevent.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class RegionCornersTest {

    @Test
    void parsesWholeDecimalAndRelativeCoordinates() {
        assertEquals(OptionalInt.of(120), RegionCorners.parse("120", null));
        assertEquals(OptionalInt.of(-35), RegionCorners.parse("-35", null));
        assertEquals(OptionalInt.of(-36), RegionCorners.parse("-35.5", null));
        assertEquals(OptionalInt.of(70), RegionCorners.parse("~", 70));
        assertEquals(OptionalInt.of(67), RegionCorners.parse("~-3", 70));
    }

    @Test
    void rejectsJunkAndRelativeWithoutAPlayer() {
        assertTrue(RegionCorners.parse("abc", 5).isEmpty());
        assertTrue(RegionCorners.parse("", 5).isEmpty());
        assertTrue(RegionCorners.parse("NaN", 5).isEmpty());
        assertTrue(RegionCorners.parse("99999999", 5).isEmpty());
        assertTrue(RegionCorners.parse("~", null).isEmpty());
    }
}
