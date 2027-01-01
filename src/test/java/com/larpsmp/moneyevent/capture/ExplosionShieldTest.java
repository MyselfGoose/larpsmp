package com.larpsmp.moneyevent.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExplosionShieldTest {

    @Test
    void protectedBlocksAreDroppedFromTheExplosionAndTheRestIsKept() {
        CapturePointDefinition point = new CapturePointDefinition(
                "alpha", "Alpha", "world", 0, 64, 0, 4, 70, 4);
        // x, y, z: two platform layers (y 64 and 63), one block above the platform, one outside the region.
        List<int[]> blocks = new ArrayList<>(List.of(
                new int[] {1, 64, 1}, new int[] {2, 63, 2}, new int[] {1, 65, 1}, new int[] {9, 64, 9}));
        int spared = CaptureBlockListener.removeProtected(blocks, b -> point.isPlatformBlock(b[0], b[1], b[2]));
        assertEquals(2, spared);
        assertEquals(2, blocks.size());
        assertEquals(65, blocks.get(0)[1]);
    }
}
