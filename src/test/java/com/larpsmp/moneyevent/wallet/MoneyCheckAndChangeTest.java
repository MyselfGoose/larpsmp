package com.larpsmp.moneyevent.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * The web money handler (WebCommandHandlers.money) reads a wallet and changes it while holding the
 * MoneyService monitor, relying on every MoneyService write being synchronized on that same monitor
 * (and the monitor being reentrant). These tests pin that contract deterministically.
 */
class MoneyCheckAndChangeTest {

    @Test
    void aWriteCannotLandBetweenTheBalanceCheckAndTheChange() throws Exception {
        try (TestDatabaseSupport.Fixture fixture = open()) {
            UUID player = fixture.registerCompetitor("CheckChange").minecraftUuid();
            MoneyService money = fixture.money();
            assertEquals(TransactionStatus.SUCCESS, money.set(player, 100, "seed", null).status());

            CountDownLatch checked = new CountDownLatch(1);
            CountDownLatch proceed = new CountDownLatch(1);
            var executor = Executors.newFixedThreadPool(2);
            try {
                // The handler: read the balance, then change it, all under the service monitor.
                Future<Long> handler = executor.submit(() -> {
                    synchronized (money) {
                        long seen = money.account(player).orElseThrow().balance();
                        checked.countDown();
                        proceed.await(10, TimeUnit.SECONDS);
                        money.set(player, 500, "web set", null);
                        return seen;
                    }
                });
                assertTrue(checked.await(10, TimeUnit.SECONDS));

                // A competing write (an in-game payout, say) starts while the handler is mid-check.
                Future<TransactionResult> competing = executor.submit(() -> money.add(player, 50, "payout", null));
                assertThrows(TimeoutException.class, () -> competing.get(400, TimeUnit.MILLISECONDS),
                        "the competing write must wait for the handler to finish");

                proceed.countDown();
                assertEquals(100L, handler.get(10, TimeUnit.SECONDS));
                assertEquals(TransactionStatus.SUCCESS, competing.get(10, TimeUnit.SECONDS).status());
                assertEquals(550L, money.account(player).orElseThrow().balance(),
                        "set(500) then +50: the payout was applied after the set, not lost or interleaved");
            } finally {
                proceed.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Test
    void onlyOneOfManyConcurrentExpectedBalanceChangesSucceeds() throws Exception {
        try (TestDatabaseSupport.Fixture fixture = open()) {
            UUID player = fixture.registerCompetitor("OneWinner").minecraftUuid();
            MoneyService money = fixture.money();
            assertEquals(TransactionStatus.SUCCESS, money.set(player, 100, "seed", null).status());

            int contenders = 8;
            AtomicInteger applied = new AtomicInteger();
            CountDownLatch start = new CountDownLatch(1);
            var executor = Executors.newFixedThreadPool(contenders);
            try {
                List<Future<?>> futures = new ArrayList<>();
                for (int i = 0; i < contenders; i++) {
                    long target = 1000 + i;
                    futures.add(executor.submit(() -> {
                        start.await();
                        synchronized (money) { // same shape as the handler: check expectedBalance == 100, then set
                            if (money.account(player).orElseThrow().balance() == 100L) {
                                assertEquals(TransactionStatus.SUCCESS, money.set(player, target, "race", null).status());
                                applied.incrementAndGet();
                            }
                        }
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> future : futures) {
                    future.get(20, TimeUnit.SECONDS);
                }
            } finally {
                executor.shutdownNow();
            }
            assertEquals(1, applied.get(), "exactly one contender sees the expected balance");
            long finalBalance = money.account(player).orElseThrow().balance();
            assertTrue(finalBalance >= 1000 && finalBalance < 1000 + contenders);
            assertFalse(finalBalance == 100L);
        }
    }

    private static TestDatabaseSupport.Fixture open() throws Exception {
        TestDatabaseSupport.Fixture fixture = TestDatabaseSupport.open("MoneyCheckAndChangeTest");
        assumeTrue(fixture != null, "No reachable Postgres for money tests");
        return fixture;
    }
}
