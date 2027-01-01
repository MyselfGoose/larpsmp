package com.larpsmp.moneyevent.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Queue;
import org.junit.jupiter.api.Test;

/** Block events must answer from memory; the database only ever sees queued, ordered write-through. */
class CaptureTempBlockTrackerTest {

    private static CaptureTempBlock block(String world, int x) {
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        return new CaptureTempBlock(world, x, 64, 0, "minecraft:air", "STONE", now, now.plusSeconds(60));
    }

    @Test
    void trackedStateIsServedFromMemoryWithoutTouchingTheDatabase() throws Exception {
        try (TestDatabaseSupport.Fixture fixture = TestDatabaseSupport.open("CaptureTempBlockTrackerTest")) {
            assumeTrue(fixture != null, "test database not available");
            JdbcCaptureRepository repository = new JdbcCaptureRepository(fixture.dataSource());
            Queue<Runnable> queued = new ArrayDeque<>();
            CaptureTempBlockTracker tracker = new CaptureTempBlockTracker(
                    repository, Clock.systemUTC(), message -> { }, queued::add);
            String world = "tmp_world_" + Integer.toHexString(System.identityHashCode(this));

            tracker.track(block(world, 1));
            assertTrue(tracker.isTracked(world, 1, 64, 0));
            assertEquals(1, queued.size(), "the write is queued, not run on the caller");
            assertTrue(repository.findTempBlock(world, 1, 64, 0).isEmpty(), "nothing has hit the database yet");

            tracker.untrack(world, 1, 64, 0);
            assertFalse(tracker.isTracked(world, 1, 64, 0), "gone from memory immediately");

            // Drained in order, the upsert then the delete leave the table clean.
            while (!queued.isEmpty()) {
                queued.poll().run();
            }
            assertTrue(repository.findTempBlock(world, 1, 64, 0).isEmpty());

            // A queued write that lands before the delete is still persisted first.
            tracker.track(block(world, 2));
            queued.poll().run();
            assertTrue(repository.findTempBlock(world, 2, 64, 0).isPresent());
            tracker.untrack(world, 2, 64, 0);
            queued.poll().run();
            assertTrue(repository.findTempBlock(world, 2, 64, 0).isEmpty());
        }
    }
}
