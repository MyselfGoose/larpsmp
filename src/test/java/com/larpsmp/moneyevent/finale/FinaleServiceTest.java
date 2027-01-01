package com.larpsmp.moneyevent.finale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.auth.Account;
import com.larpsmp.moneyevent.capture.CaptureAdvantage;
import com.larpsmp.moneyevent.capture.CaptureConfig;
import com.larpsmp.moneyevent.team.JdbcTeamRepository;
import com.larpsmp.moneyevent.team.Team;
import com.larpsmp.moneyevent.team.TeamColor;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FinaleServiceTest {

    @Test
    void startRefusesIncompleteConfig() throws Exception {
        try (Fixture fixture = open()) {
            fixture.seedTeam("FA", "F1");
            fixture.service.replaceConfig(FinaleConfig.defaults().withWorld("finale"));
            FinaleService.AdminResult result = fixture.service.start();
            assertFalse(result.success());
            assertTrue(result.message().toLowerCase().contains("competitor spawn"), result.message());
            assertFalse(fixture.service.isLive());
        }
    }

    @Test
    void startRefusesWhenAnotherEventLive() throws Exception {
        try (Fixture fixture = open()) {
            fixture.seedTeam("FA", "F1");
            fixture.service.setOtherEventLiveGuard(() -> true);
            FinaleService.AdminResult result = fixture.service.start();
            assertFalse(result.success());
            assertTrue(result.message().contains("Another event"), result.message());
        }
    }

    @Test
    void startSnapshotsClearsAndTeleportsOnlineCompetitors() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);

            assertTrue(fixture.service.start().success());
            assertTrue(fixture.service.isLive());
            assertEquals(FinalePhase.STAGE_ONE, fixture.service.activeSession().orElseThrow().phase());
            assertTrue(fixture.service.frozenBody(a).isPresent());
            // Snapshot was captured before the inventory was cleared.
            assertTrue(fixture.world.calls.indexOf("capture " + a) < fixture.world.calls.indexOf("clear " + a));
            assertTrue(fixture.world.calls.contains("teleport " + a));
            // Durable: survives a restart.
            UUID sessionId = fixture.service.activeSession().orElseThrow().sessionId();
            assertTrue(fixture.repository.findSession(sessionId).orElseThrow().hasSnapshot(a));
        }
    }

    @Test
    void lateJoinSnapshotsOnceAndNeverOverwrites() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            // Offline at start → not snapshotted yet.
            assertTrue(fixture.service.start().success());
            assertTrue(fixture.service.frozenBody(a).isEmpty());

            fixture.world.online.add(a);
            fixture.world.calls.clear();
            fixture.service.onPlayerJoin(a);
            assertTrue(fixture.service.frozenBody(a).isPresent());
            assertTrue(fixture.world.calls.contains("capture " + a));

            // Reconnect: no second capture, cleared shell, teleported back to finale spawn.
            fixture.world.calls.clear();
            fixture.service.onPlayerJoin(a);
            assertFalse(fixture.world.calls.contains("capture " + a));
            assertTrue(fixture.world.calls.contains("teleport " + a));
        }
    }

    @Test
    void intermissionAdvancesAfterDeadline() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.start().success());

            // STAGE_ONE → INTERMISSION_ONE (starts the timer).
            assertTrue(fixture.service.skipStage().success());
            assertEquals(FinalePhase.INTERMISSION_ONE, fixture.service.activeSession().orElseThrow().phase());
            assertTrue(fixture.service.intermissionSecondsRemaining().orElseThrow() > 0);

            // Before the deadline: no advance.
            fixture.advance(Duration.ofSeconds(179));
            fixture.service.tick();
            assertEquals(FinalePhase.INTERMISSION_ONE, fixture.service.activeSession().orElseThrow().phase());

            // Past the deadline: advance to STAGE_TWO.
            fixture.advance(Duration.ofSeconds(2));
            fixture.service.tick();
            assertEquals(FinalePhase.STAGE_TWO, fixture.service.activeSession().orElseThrow().phase());
            assertEquals(2, fixture.service.activeSession().orElseThrow().stage());
        }
    }

    @Test
    void pauseFreezesIntermissionAndResumeContinuesRemaining() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.start().success());
            assertTrue(fixture.service.skipStage().success());

            fixture.advance(Duration.ofSeconds(60));
            assertTrue(fixture.service.pause().success());
            long remaining = fixture.service.intermissionSecondsRemaining().orElseThrow();
            assertEquals(120, remaining);

            // Time passes while paused; the timer does not run and does not expire.
            fixture.advance(Duration.ofSeconds(1000));
            fixture.service.tick();
            assertEquals(FinalePhase.INTERMISSION_ONE, fixture.service.activeSession().orElseThrow().phase());
            assertEquals(120, fixture.service.intermissionSecondsRemaining().orElseThrow());

            assertTrue(fixture.service.resume().success());
            fixture.advance(Duration.ofSeconds(119));
            fixture.service.tick();
            assertEquals(FinalePhase.INTERMISSION_ONE, fixture.service.activeSession().orElseThrow().phase());
            fixture.advance(Duration.ofSeconds(2));
            fixture.service.tick();
            assertEquals(FinalePhase.STAGE_TWO, fixture.service.activeSession().orElseThrow().phase());
        }
    }

    @Test
    void stopRestoresBodiesEndsAndClearsRuntime() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.start().success());
            fixture.world.calls.clear();

            assertTrue(fixture.service.stop().success());
            assertTrue(fixture.world.calls.contains("restore " + a));
            assertFalse(fixture.service.isLive());
            assertTrue(fixture.service.activeSession().isEmpty());
            assertTrue(fixture.repository.loadActiveSessionId().isEmpty());
        }
    }

    @Test
    void restartResumesPhaseAndSnapshots() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.start().success());
            assertTrue(fixture.service.skipStage().success());
            UUID sessionId = fixture.service.activeSession().orElseThrow().sessionId();

            FinaleService restored = fixture.reopenService();
            restored.restoreFromDatabase();
            FinaleSession loaded = restored.activeSession().orElseThrow(
                    () -> new AssertionError("restore failed: " + fixture.errors));
            assertEquals(sessionId, loaded.sessionId());
            assertEquals(FinalePhase.INTERMISSION_ONE, loaded.phase());
            assertTrue(loaded.hasSnapshot(a));
            assertTrue(restored.isLive());
        }
    }

    @Test
    void isLiveTogglesForMutex() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertFalse(fixture.service.isLive());
            assertTrue(fixture.service.start().success());
            assertTrue(fixture.service.isLive());
            assertTrue(fixture.service.stop().success());
            assertFalse(fixture.service.isLive());
        }
    }

    @Test
    void kitPurchaseDebitsOnceAndIsIdempotentPerLife() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.saveKit(a).success());
            assertTrue(fixture.service.start().success());
            long before = fixture.balanceOf(a);

            FinaleService.KitPurchaseOutcome first = fixture.service.purchaseKit(a);
            assertTrue(first.success(), first.message());
            assertTrue(fixture.world.calls.contains("applykit " + a));
            assertEquals(before - 10, fixture.balanceOf(a));

            // Second buy, same life: refused, no second debit.
            fixture.world.calls.clear();
            FinaleService.KitPurchaseOutcome second = fixture.service.purchaseKit(a);
            assertFalse(second.success());
            assertTrue(second.message().toLowerCase().contains("already"), second.message());
            assertFalse(fixture.world.calls.contains("applykit " + a));
            assertEquals(before - 10, fixture.balanceOf(a));
        }
    }

    @Test
    void kitPurchaseRefusedWhenInsufficientFunds() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.saveKit(a).success());
            assertTrue(fixture.service.start().success());
            fixture.setBalance(a, 3);

            FinaleService.KitPurchaseOutcome outcome = fixture.service.purchaseKit(a);
            assertFalse(outcome.success());
            assertTrue(outcome.message().contains("Need $10"), outcome.message());
            assertEquals(3, fixture.balanceOf(a));
        }
    }

    @Test
    void reconnectStartsAFreshLifeAndClearsTheDeadLockout() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.saveKit(a).success());
            assertTrue(fixture.service.start().success());
            long before = fixture.balanceOf(a);
            assertTrue(fixture.service.purchaseKit(a).success());

            // Dies, quits while dead, rejoins: no longer awaiting a respawn that will never come.
            fixture.service.onDeath(a);
            assertFalse(fixture.service.isActiveFighter(a));
            fixture.service.onPlayerQuit(a);
            fixture.service.onPlayerJoin(a);
            assertTrue(fixture.service.isActiveFighter(a));

            // The shell was cleared on rejoin, so the new life may buy (and pays for) the kit again.
            FinaleService.KitPurchaseOutcome again = fixture.service.purchaseKit(a);
            assertTrue(again.success(), again.message());
            assertEquals(before - 20, fixture.balanceOf(a));
        }
    }

    @Test
    void aDeliveredSpectatorIsReturnedToSpectatorModeWhenTheyRelog() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());
            fixture.service.deliverEgg(a);
            assertTrue(fixture.world.spectators.contains(a));

            fixture.world.spectators.clear(); // the relog reset their game mode
            fixture.service.onPlayerJoin(a);
            assertTrue(fixture.world.spectators.contains(a));
            assertFalse(fixture.world.calls.contains("teleport " + a + " after"), "not pulled back into the fight");
        }
    }

    @Test
    void startRefusesAMapWithoutCapturePointsEggsOrPortal() throws Exception {
        try (Fixture fixture = open()) {
            fixture.seedTeam("FA", "F1");
            fixture.service.replaceConfig(FinaleConfig.defaults().withWorld("finale")
                    .withCompetitorSpawn(FinaleSpawnPoint.undefined().at("finale", 0.5, 65, 0.5, 0, 0)));
            FinaleService.AdminResult result = fixture.service.start();
            assertFalse(result.success());
            assertTrue(result.message().contains("capture point 1"), result.message());
            assertTrue(result.message().contains("egg spawn 5"), result.message());
            assertTrue(result.message().contains("egg portal"), result.message());
            assertFalse(fixture.service.isLive());
            assertTrue(fixture.world.calls.isEmpty(), "nobody was pulled in or cleared");
        }
    }

    @Test
    void pausingStopsEggPickupDeliveryAndTheCarryTimer() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());
            fixture.advanceClockSeconds(100); // 20 s of carry left

            assertTrue(fixture.service.pause().success());
            fixture.advanceClockSeconds(600);  // a long pause
            fixture.service.deliverEgg(a);
            assertEquals(0, fixture.service.activeSession().orElseThrow().eggDeliveredCount(),
                    "no delivery while paused");
            fixture.service.tick();
            assertEquals(FinaleEggState.CARRIED, fixture.service.activeSession().orElseThrow().eggState(),
                    "the carry timer did not run out during the pause");

            assertTrue(fixture.service.resume().success());
            fixture.service.tick();
            assertEquals(FinaleEggState.CARRIED, fixture.service.activeSession().orElseThrow().eggState(),
                    "still carrying right after resume");
            fixture.advanceClockSeconds(21);
            fixture.service.tick();
            assertEquals(FinaleEggState.AVAILABLE, fixture.service.activeSession().orElseThrow().eggState(),
                    "the remaining ~20 s ran out after resume and the egg returned");
        }
    }

    @Test
    void newLifeAfterRespawnReenablesKitPurchase() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.saveKit(a).success());
            assertTrue(fixture.service.start().success());
            long before = fixture.balanceOf(a);

            assertTrue(fixture.service.purchaseKit(a).success());
            // Dead → refused until respawn.
            fixture.service.onDeath(a);
            assertFalse(fixture.service.purchaseKit(a).success());

            // Respawn mints a new life; one more purchase is allowed.
            assertTrue(fixture.service.onRespawn(a).isPresent());
            FinaleService.KitPurchaseOutcome secondLife = fixture.service.purchaseKit(a);
            assertTrue(secondLife.success(), secondLife.message());
            assertEquals(before - 20, fixture.balanceOf(a));
        }
    }

    @Test
    void kitPurchaseRefusedWhenNoKitConfigured() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            assertTrue(fixture.service.start().success());

            FinaleService.KitPurchaseOutcome outcome = fixture.service.purchaseKit(a);
            assertFalse(outcome.success());
            assertTrue(outcome.message().toLowerCase().contains("no finale kit"), outcome.message());
        }
    }

    @Test
    void scaleCaptureConfigDividesDurationsByMultiplier() {
        CaptureConfig scaled = FinaleService.scaleCaptureConfig(CaptureConfig.defaults(), 3);
        assertEquals(200_000L, scaled.fullCaptureMillis(1));
        assertEquals(140_000L, scaled.fullCaptureMillis(2));
        assertEquals(100_000L, scaled.fullCaptureMillis(3));
        assertEquals(70_000L, scaled.fullCaptureMillis(4));
    }

    @Test
    void captureCompletionPaysFiftyAndOpensNextPointInOrder() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireCapture(200);
            fixture.leadTeam(fixture.teamIdOf(a));
            assertTrue(fixture.service.start().success());
            assertEquals(FinalePhase.STAGE_ONE, fixture.service.activeSession().orElseThrow().phase());
            assertEquals(0, fixture.service.activeSession().orElseThrow().capturePointIndex());

            long before = fixture.balanceOf(a);
            fixture.tickUntilPointAdvances(0, 20);
            assertEquals(1, fixture.service.activeSession().orElseThrow().capturePointIndex());
            assertEquals(before + 50, fixture.balanceOf(a));
        }
    }

    @Test
    void stageTwoRepaysSamePointsWithDistinctSettlementIds() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireCapture(200);
            fixture.leadTeam(fixture.teamIdOf(a));
            assertTrue(fixture.service.start().success());
            long before = fixture.balanceOf(a);

            fixture.tickUntilPointAdvances(0, 20);
            fixture.tickUntilPointAdvances(1, 20);
            fixture.tickUntilPointAdvances(2, 20);
            assertEquals(FinalePhase.INTERMISSION_ONE,
                    fixture.service.activeSession().orElseThrow().phase());
            assertEquals(before + 150, fixture.balanceOf(a)); // three $50 captures

            // Stage 2 repeats the same three points with new (s2) settlement ids.
            assertTrue(fixture.service.skipStage().success());
            assertEquals(FinalePhase.STAGE_TWO, fixture.service.activeSession().orElseThrow().phase());
            assertEquals(0, fixture.service.activeSession().orElseThrow().capturePointIndex());
            long beforeStage2 = fixture.balanceOf(a);
            fixture.tickUntilPointAdvances(0, 20);
            assertEquals(1, fixture.service.activeSession().orElseThrow().capturePointIndex());
            assertEquals(beforeStage2 + 50, fixture.balanceOf(a));
        }
    }

    @Test
    void failedPayoutLeavesPointPendingAndRetriesWithoutDoublePay() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireCapture(200);
            fixture.leadTeam(fixture.teamIdOf(a));
            assertTrue(fixture.service.start().success());
            long before = fixture.balanceOf(a);

            fixture.rewardSucceeds.set(false);
            fixture.tickUntilPointAdvances(0, 20);
            assertEquals(0, fixture.service.activeSession().orElseThrow().capturePointIndex());
            assertTrue(fixture.service.activeSession().orElseThrow().capturePending());
            assertEquals(before, fixture.balanceOf(a));

            fixture.rewardSucceeds.set(true);
            fixture.service.tick();
            assertEquals(1, fixture.service.activeSession().orElseThrow().capturePointIndex());
            assertEquals(before + 50, fixture.balanceOf(a));
        }
    }

    @Test
    void duplicateCaptureSettlementIdIsIdempotent() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireCapture(200);
            UUID teamId = fixture.teamIdOf(a);
            fixture.leadTeam(teamId);
            assertTrue(fixture.service.start().success());
            String ext = "finale:" + fixture.service.activeSession().orElseThrow().sessionId() + ":s1:p1";

            long before = fixture.balanceOf(a);
            assertTrue(fixture.money().processCaptureReward(ext, teamId).successful());
            long afterFirst = fixture.balanceOf(a);
            assertEquals(before + 50, afterFirst);

            assertTrue(fixture.money().processCaptureReward(ext, teamId).successful());
            assertEquals(afterFirst, fixture.balanceOf(a)); // no second credit
        }
    }

    @Test
    void eggEscapeSpawnsInOrderAndDeliveryPaysSpectatesAndAdvances() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();

            FinaleSession session = fixture.service.activeSession().orElseThrow();
            assertEquals(1, session.eggIndex());
            assertEquals(FinaleEggState.AVAILABLE, session.eggState());
            assertTrue(fixture.world.spawnedEggs.contains(1));
            assertFalse(fixture.world.spawnedEggs.contains(2), "egg 2 only after egg 1 is delivered");

            assertTrue(fixture.service.pickupEgg(a, 1).success());
            assertEquals(FinaleEggState.CARRIED, fixture.service.activeSession().orElseThrow().eggState());
            assertTrue(fixture.world.glowing.contains(a));

            long before = fixture.balanceOf(a);
            fixture.service.deliverEgg(a);
            FinaleSession after = fixture.service.activeSession().orElseThrow();
            assertEquals(1, after.eggDeliveredCount());
            assertEquals(2, after.eggIndex());
            assertEquals(FinaleEggState.AVAILABLE, after.eggState());
            assertTrue(fixture.world.spawnedEggs.contains(2));
            assertTrue(fixture.world.spectators.contains(a));
            assertFalse(fixture.world.glowing.contains(a));
            assertEquals(before + 50, fixture.balanceOf(a));

            // A delivered (now-spectator) player cannot pick up the next egg.
            assertFalse(fixture.service.pickupEgg(a, 2).success());
        }
    }

    @Test
    void eggCarryTimeoutReturnsEggWithoutSpectating() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());

            fixture.advanceClockSeconds(121);
            fixture.service.tick();

            FinaleSession session = fixture.service.activeSession().orElseThrow();
            assertEquals(FinaleEggState.AVAILABLE, session.eggState());
            assertEquals(1, session.eggIndex());
            assertNull(session.eggCarrier());
            assertFalse(fixture.world.spectators.contains(a));
            assertFalse(fixture.world.glowing.contains(a));
            assertTrue(fixture.service.isActiveFighter(a), "carrier keeps fighting after a timeout");
        }
    }

    @Test
    void eggCarrierDeathReturnsEggWithoutSpectating() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());

            fixture.service.onDeath(a);

            FinaleSession session = fixture.service.activeSession().orElseThrow();
            assertEquals(FinaleEggState.AVAILABLE, session.eggState());
            assertNull(session.eggCarrier());
            assertFalse(fixture.world.spectators.contains(a));
        }
    }

    @Test
    void eggDeliveryWithZeroRewardStillCompletes() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 0);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());

            long before = fixture.balanceOf(a);
            fixture.service.deliverEgg(a);
            FinaleSession after = fixture.service.activeSession().orElseThrow();
            assertEquals(1, after.eggDeliveredCount());
            assertEquals(2, after.eggIndex());
            assertTrue(fixture.world.spectators.contains(a));
            assertEquals(before, fixture.balanceOf(a)); // reward disabled
        }
    }

    @Test
    void fifthEggDeliveryEndsAndRestoresTheFinale() throws Exception {
        try (Fixture fixture = open()) {
            List<UUID> carriers = new ArrayList<>();
            for (int i = 0; i < FinaleRules.EGG_COUNT; i++) {
                UUID c = fixture.seedTeam("FT" + i, "FM" + i);
                fixture.world.online.add(c);
                carriers.add(c);
            }
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();

            for (int egg = 1; egg <= FinaleRules.EGG_COUNT; egg++) {
                UUID carrier = carriers.get(egg - 1);
                assertTrue(fixture.service.pickupEgg(carrier, egg).success(),
                        "egg " + egg + " should be claimable");
                fixture.service.deliverEgg(carrier);
            }

            assertTrue(fixture.service.activeSession().isEmpty(), "fifth delivery ends the finale");
            assertTrue(fixture.world.calls.stream().anyMatch(c -> c.startsWith("restore ")),
                    "all bodies restored on finale end");
        }
    }

    @Test
    void failedEggPayoutKeepsDeliveryAndRetriesWithoutDoublePay() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());

            long before = fixture.balanceOf(a);
            fixture.eggRewardSucceeds.set(false);
            fixture.service.deliverEgg(a);
            FinaleSession pending = fixture.service.activeSession().orElseThrow();
            assertTrue(pending.eggRewardPending());
            assertTrue(fixture.world.spectators.contains(a), "delivery commits before payout");
            assertFalse(fixture.world.spawnedEggs.contains(2), "next egg waits for the payout");
            assertEquals(before, fixture.balanceOf(a));

            fixture.eggRewardSucceeds.set(true);
            fixture.service.tick();
            FinaleSession paid = fixture.service.activeSession().orElseThrow();
            assertFalse(paid.eggRewardPending());
            assertEquals(2, paid.eggIndex());
            assertTrue(fixture.world.spawnedEggs.contains(2));
            assertEquals(before + 50, fixture.balanceOf(a));
        }
    }

    @Test
    void duplicateEggSettlementIdIsIdempotent() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            UUID teamId = fixture.teamIdOf(a);
            String ext = "finale:" + UUID.randomUUID() + ":egg:1";

            long before = fixture.balanceOf(a);
            assertTrue(fixture.money().processFinaleEggReward(ext, teamId, 50).successful());
            long afterFirst = fixture.balanceOf(a);
            assertEquals(before + 50, afterFirst);

            assertTrue(fixture.money().processFinaleEggReward(ext, teamId, 50).successful());
            assertEquals(afterFirst, fixture.balanceOf(a)); // no second credit
        }
    }

    @Test
    void kitPurchaseRefusedWhileCarryingEgg() throws Exception {
        try (Fixture fixture = open()) {
            UUID a = fixture.seedTeam("FA", "F1");
            fixture.world.online.add(a);
            fixture.wireEgg(120, 50);
            assertTrue(fixture.service.saveKit(a).success());
            assertTrue(fixture.service.start().success());
            fixture.advanceToEggEscape();
            assertTrue(fixture.service.pickupEgg(a, 1).success());

            FinaleService.KitPurchaseOutcome outcome = fixture.service.purchaseKit(a);
            assertFalse(outcome.success());
            assertTrue(outcome.message().toLowerCase(java.util.Locale.ROOT).contains("egg"));
        }
    }

    // --- fixture ---

    private static Fixture open() throws Exception {
        TestDatabaseSupport.Fixture moneyFixture = TestDatabaseSupport.open("FinaleServiceTest");
        assumeTrue(moneyFixture != null, "Postgres unavailable");
        return new Fixture(moneyFixture);
    }

    private static final class Fixture implements AutoCloseable {
        private final TestDatabaseSupport.Fixture fixture;
        private final TeamService teams;
        private final JdbcFinaleRepository repository;
        private final AtomicReference<Instant> now;
        private final Clock clock;
        private final FakeWorld world = new FakeWorld();
        private final List<String> errors = new ArrayList<>();
        private final List<UUID> createdTeams = new ArrayList<>();
        private FinaleConfig config;
        private FinaleService service;

        Fixture(TestDatabaseSupport.Fixture fixture) throws Exception {
            this.fixture = fixture;
            this.teams = new TeamService(
                    new JdbcTeamRepository(fixture.dataSource()),
                    fixture.accounts(),
                    message -> { });
            fixture.money().setTeamService(teams);
            teams.setCompetitorEnrollmentListener(accountId -> {
                try {
                    fixture.money().grantCompetitorStartingBalanceIfNeeded(accountId);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            this.repository = new JdbcFinaleRepository(fixture.dataSource());
            this.now = new AtomicReference<>(Instant.parse("2026-12-05T18:00:00Z"));
            this.clock = new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return now.get();
                }
            };
            this.config = fullConfig();
            this.service = new FinaleService(config, repository, teams, clock, errors::add);
            this.service.setWorldActions(world);
            this.service.setKitDebit(fixture.money()::processFinaleKitPurchase);
            scrub();
        }

        /** A complete finale map: spawn, three capture points, five egg spawns and the portal. */
        static FinaleConfig fullConfig() {
            FinaleConfig built = FinaleConfig.defaults()
                    .withWorld("finale")
                    .withCompetitorSpawn(FinaleSpawnPoint.undefined().at("finale", 0.5, 65, 0.5, 0, 0))
                    .withPortal(new FinaleCuboid("finale", 50, 60, 50, 55, 70, 55));
            for (int i = 1; i <= FinaleRules.CAPTURE_POINT_COUNT; i++) {
                built = built.withCapturePoint(i, new FinaleCuboid("finale", i * 10, 60, 0, i * 10 + 4, 70, 4));
            }
            for (int i = 1; i <= FinaleRules.EGG_COUNT; i++) {
                built = built.withEggSpawn(i, FinaleSpawnPoint.undefined().at("finale", i * 3 + 0.5, 65, 20.5, 0, 0));
            }
            return built;
        }

        private final AtomicReference<CaptureAdvantage> advantage =
                new AtomicReference<>(CaptureAdvantage.fromHeadcounts(Map.of()));
        private final AtomicBoolean rewardSucceeds = new AtomicBoolean(true);

        /** Wires capture support with a controllable occupancy + the real idempotent payout. */
        void wireCapture(int multiplier) {
            service.setCaptureSupport(
                    FinaleService.scaleCaptureConfig(CaptureConfig.defaults(), multiplier),
                    pointIndex -> advantage.get(),
                    (externalId, teamId) -> rewardSucceeds.get()
                            && fixture.money().processCaptureReward(externalId, teamId).successful());
        }

        void leadTeam(UUID teamId) {
            advantage.set(CaptureAdvantage.fromHeadcounts(Map.of(teamId, 1)));
        }

        UUID teamIdOf(UUID accountId) {
            return teams.teamOf(accountId).orElseThrow().id();
        }

        /** Runs the finale tick until the active capture point advances or a tick budget is hit. */
        void tickUntilPointAdvances(int fromIndex, int maxTicks) {
            for (int i = 0; i < maxTicks; i++) {
                service.tick();
                if (service.activeSession().isEmpty()
                        || service.activeSession().orElseThrow().capturePointIndex() != fromIndex
                        || !service.activeSession().orElseThrow().phase().isCaptureStage()) {
                    return;
                }
            }
        }

        private final AtomicBoolean eggRewardSucceeds = new AtomicBoolean(true);

        /** Wires egg support with the real idempotent payout, toggleable via {@code eggRewardSucceeds}. */
        void wireEgg(int carrySeconds, long reward) {
            service.setEggSupport(carrySeconds, reward,
                    (externalId, teamId, amount) -> eggRewardSucceeds.get()
                            && fixture.money().processFinaleEggReward(externalId, teamId, amount).successful());
        }

        /** Skips STAGE_ONE → INTERMISSION_ONE → STAGE_TWO → INTERMISSION_TWO → EGG_ESCAPE. */
        void advanceToEggEscape() {
            for (int i = 0; i < 4; i++) {
                assertTrue(service.skipStage().success());
            }
            assertEquals(FinalePhase.EGG_ESCAPE, service.activeSession().orElseThrow().phase());
        }

        void advanceClockSeconds(long seconds) {
            now.set(now.get().plusSeconds(seconds));
        }

        com.larpsmp.moneyevent.wallet.MoneyService money() {
            return fixture.money();
        }

        long balanceOf(UUID accountId) throws Exception {
            return fixture.money().accountByAccountId(accountId).orElseThrow().balance();
        }

        void setBalance(UUID accountId, long balance) throws Exception {
            UUID minecraftUuid = fixture.money().accountByAccountId(accountId).orElseThrow().minecraftUuid();
            fixture.money().set(minecraftUuid, balance, "test", null);
        }

        void advance(Duration duration) {
            now.updateAndGet(current -> current.plus(duration));
        }

        FinaleService reopenService() {
            this.service = new FinaleService(config, repository, teams, clock, errors::add);
            this.service.setWorldActions(world);
            this.service.setKitDebit(fixture.money()::processFinaleKitPurchase);
            return service;
        }

        UUID seedTeam(String teamName, String memberPrefix) throws Exception {
            Team team = createTeam(teamName);
            return fillMember(team, memberPrefix);
        }

        private Team createTeam(String name) {
            var result = teams.createTeam(name + "-" + UUID.randomUUID().toString().substring(0, 6),
                    TeamColor.BLUE);
            assertTrue(result.success(), result.error());
            createdTeams.add(result.team().id());
            return result.team();
        }

        private UUID fillMember(Team team, String prefix) throws Exception {
            TestDatabaseSupport.RegisteredPlayer player =
                    fixture.register(prefix + UUID.randomUUID().toString().substring(0, 4));
            Account account = fixture.accounts().findByUsername(player.username()).orElseThrow();
            assertTrue(teams.assignMember(account.id(), team.id()).success());
            return account.id();
        }

        private void scrub() throws Exception {
            try (var connection = fixture.dataSource().getConnection();
                 var statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM finale_body_snapshots");
                statement.executeUpdate("DELETE FROM finale_kits");
                statement.executeUpdate("DELETE FROM finale_participants");
                statement.executeUpdate("UPDATE finale_runtime SET active_session_id = NULL");
                statement.executeUpdate("DELETE FROM finale_sessions");
                statement.executeUpdate("DELETE FROM team_memberships");
                statement.executeUpdate("DELETE FROM account_participation");
                statement.executeUpdate("DELETE FROM competitor_tiers");
            }
        }

        @Override
        public void close() throws Exception {
            scrub();
            for (UUID teamId : createdTeams) {
                for (var member : teams.membersOf(teamId)) {
                    teams.removeMember(member.accountId());
                }
                teams.deleteTeam(teamId);
            }
            fixture.close();
        }
    }

    private static final class FakeWorld implements FinaleWorldActions {
        private final Set<UUID> online = new HashSet<>();
        private final List<String> calls = new ArrayList<>();
        private final Set<UUID> glowing = new HashSet<>();
        private final Set<UUID> spectators = new HashSet<>();
        private final Set<Integer> spawnedEggs = new HashSet<>();

        @Override
        public void teleport(UUID accountId, FinaleSpawnPoint spawn) {
            calls.add("teleport " + accountId);
        }

        @Override
        public void clearInventory(UUID accountId) {
            calls.add("clear " + accountId);
        }

        @Override
        public void setSurvival(UUID accountId) {
            calls.add("survival " + accountId);
        }

        @Override
        public void healFully(UUID accountId) {
            calls.add("heal " + accountId);
        }

        @Override
        public void clearFinaleEffects(UUID accountId) {
            calls.add("cleareffects " + accountId);
        }

        @Override
        public Optional<FinaleBodySnapshot> captureBody(UUID accountId) {
            if (!online.contains(accountId)) {
                return Optional.empty();
            }
            calls.add("capture " + accountId);
            return Optional.of(new FinaleBodySnapshot(
                    accountId, "world", 1, 64, 2, 0, 0,
                    new byte[0], new byte[0], new byte[0], new byte[0],
                    20, 20, 5, 0, 0, 0, 0, "SURVIVAL", new byte[0]));
        }

        @Override
        public boolean restoreBody(FinaleBodySnapshot snapshot) {
            calls.add("restore " + snapshot.accountId());
            return true;
        }

        @Override
        public Optional<FinaleKit> captureKit(UUID accountId) {
            if (!online.contains(accountId)) {
                return Optional.empty();
            }
            return Optional.of(new FinaleKit(
                    new byte[] {1}, new byte[] {2}, new byte[0], Instant.parse("2026-12-05T18:00:00Z")));
        }

        @Override
        public void applyKit(UUID accountId, FinaleKit kit) {
            calls.add("applykit " + accountId);
        }

        @Override
        public void send(UUID accountId, String message) {
            calls.add("send " + accountId);
        }

        @Override
        public boolean isOnline(UUID accountId) {
            return online.contains(accountId);
        }

        @Override
        public boolean isWorldLoaded(String worldName) {
            return true;
        }

        @Override
        public void spawnEgg(int eggIndex, FinaleSpawnPoint spawn) {
            calls.add("spawnEgg " + eggIndex);
            spawnedEggs.add(eggIndex);
        }

        @Override
        public void removeEgg(int eggIndex) {
            calls.add("removeEgg " + eggIndex);
            spawnedEggs.remove(eggIndex);
        }

        @Override
        public void setEggGlow(UUID accountId, boolean glow) {
            if (glow) {
                glowing.add(accountId);
            } else {
                glowing.remove(accountId);
            }
        }

        @Override
        public void setFinaleSpectator(UUID accountId) {
            spectators.add(accountId);
            glowing.remove(accountId);
        }

        @Override
        public String username(UUID accountId) {
            return "P" + accountId.toString().substring(0, 4);
        }
    }
}
