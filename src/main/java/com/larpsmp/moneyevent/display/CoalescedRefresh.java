package com.larpsmp.moneyevent.display;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Turns a burst of "something changed" signals into one refresh. The first signal schedules the
 * work a few ticks later; every signal that arrives before it runs is absorbed by it. A payout that
 * touches twelve wallets therefore repaints the sidebars once, not twelve times.
 *
 * <p>{@code scheduler} must run the task on the thread that may touch the UI (the main thread).
 */
public final class CoalescedRefresh {

    private final AtomicBoolean pending = new AtomicBoolean();
    private final Consumer<Runnable> scheduler;
    private final Runnable work;

    public CoalescedRefresh(Consumer<Runnable> scheduler, Runnable work) {
        this.scheduler = scheduler;
        this.work = work;
    }

    /** Safe from any thread. */
    public void request() {
        if (pending.compareAndSet(false, true)) {
            scheduler.accept(() -> {
                // Clear first: a change that lands while the work runs must schedule another pass.
                pending.set(false);
                work.run();
            });
        }
    }
}
