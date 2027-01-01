package com.larpsmp.moneyevent.display;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CoalescedRefreshTest {

    @Test
    void aBurstOfChangesIsOneRefresh() {
        List<Runnable> queue = new ArrayList<>();
        AtomicInteger runs = new AtomicInteger();
        CoalescedRefresh refresh = new CoalescedRefresh(queue::add, runs::incrementAndGet);
        for (int i = 0; i < 100; i++) {
            refresh.request();
        }
        assertEquals(1, queue.size(), "only one run is scheduled");
        queue.remove(0).run();
        assertEquals(1, runs.get());
    }

    @Test
    void aChangeDuringTheRefreshSchedulesAnotherPass() {
        List<Runnable> queue = new ArrayList<>();
        AtomicInteger runs = new AtomicInteger();
        CoalescedRefresh[] holder = new CoalescedRefresh[1];
        holder[0] = new CoalescedRefresh(queue::add, () -> {
            if (runs.incrementAndGet() == 1) {
                holder[0].request(); // a wallet moved while repainting
            }
        });
        holder[0].request();
        queue.remove(0).run();
        assertEquals(1, queue.size(), "the late change is not lost");
        queue.remove(0).run();
        assertEquals(2, runs.get());
    }
}
