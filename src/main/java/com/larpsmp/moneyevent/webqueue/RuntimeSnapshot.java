package com.larpsmp.moneyevent.webqueue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.larpsmp.moneyevent.acehunt.AceHuntService;
import com.larpsmp.moneyevent.auction.AuctionService;
import com.larpsmp.moneyevent.capture.CaptureService;
import com.larpsmp.moneyevent.finale.FinaleService;
import com.larpsmp.moneyevent.gladiator.GladiatorService;
import com.larpsmp.moneyevent.wallet.MoneyService;
import java.util.UUID;

/**
 * Builds the {@code plugin_heartbeat.runtime} document from the services' in-memory state.
 * Must run on the main thread (the services are main-thread owned). No JDBC.
 *
 * <p>{@code public} holds only what the game already shows every player (boss bars, broadcasts);
 * it feeds the public live strip. {@code intel} is for the operations centre only.
 */
public final class RuntimeSnapshot {

    private final CaptureService capture;
    private final AuctionService auction;
    private final AceHuntService aceHunt;
    private final GladiatorService gladiators;
    private final FinaleService finale;
    private final MoneyService money;

    public RuntimeSnapshot(CaptureService capture, AuctionService auction, AceHuntService aceHunt,
                           GladiatorService gladiators, FinaleService finale, MoneyService money) {
        this.capture = capture;
        this.auction = auction;
        this.aceHunt = aceHunt;
        this.gladiators = gladiators;
        this.finale = finale;
        this.money = money;
    }

    /** True when any event is running, so the heartbeat publishes every second. */
    public boolean anyLive() {
        return capture.activeSession().map(s -> !s.isTerminal()).orElse(false)
                || auction.activeSession().map(s -> s.isOpen()).orElse(false)
                || aceHunt.activeSession().isPresent()
                || gladiators.activeSession().isPresent()
                || finale.activeSession().isPresent();
    }

    public JsonObject build() {
        JsonObject pub = new JsonObject();
        JsonObject intel = new JsonObject();

        JsonObject cap = new JsonObject();
        capture.activeSession().filter(s -> !s.isTerminal()).ifPresentOrElse(s -> {
            cap.addProperty("active", true);
            cap.addProperty("pointId", s.pointId());
            capture.config().points().stream().filter(pt -> pt.id().equals(s.pointId())).findFirst()
                    .ifPresent(pt -> cap.addProperty("pointName", pt.displayName()));
            cap.addProperty("status", s.status().name());
            cap.addProperty("dayKey", s.dayKey());
            cap.addProperty("startedAt", s.startedAt().toString());
            cap.addProperty("percent", s.progress().progressPercent());
            UUID owner = s.progress().owningTeamId();
            cap.addProperty("teamId", owner == null ? null : owner.toString());
        }, () -> cap.addProperty("active", false));
        pub.add("capture", cap);
        JsonObject capIntel = new JsonObject();
        com.google.gson.JsonArray capPoints = new com.google.gson.JsonArray();
        for (var point : capture.config().points()) {
            JsonObject p = new JsonObject();
            p.addProperty("id", point.id());
            p.addProperty("name", point.displayName());
            capPoints.add(p);
        }
        capIntel.add("points", capPoints);
        intel.add("capture", capIntel);

        JsonObject auc = new JsonObject();
        auction.activeSession().filter(s -> s.isOpen()).ifPresentOrElse(s -> {
            auc.addProperty("active", true);
            auc.addProperty("status", s.status().name());
            auction.activeLot().ifPresent(lot -> {
                JsonObject l = new JsonObject();
                l.addProperty("number", lot.lotNumber());
                l.addProperty("theme", lot.theme());
                l.addProperty("startingBid", lot.startingBid());
                l.addProperty("status", lot.status().name());
                l.addProperty("minimumNextBid", lot.minimumNextBid());
                auc.add("lot", l);
            });
        }, () -> auc.addProperty("active", false));
        pub.add("auction", auc);

        JsonObject ace = new JsonObject();
        aceHunt.activeSession().ifPresentOrElse(s -> {
            ace.addProperty("active", true);
            ace.addProperty("phase", s.phase().name());
            JsonArray living = new JsonArray();
            s.livingAceTeams().forEach(id -> living.add(id.toString()));
            ace.add("livingAceTeams", living);
            JsonArray order = new JsonArray();
            s.deathOrderTeams().forEach(id -> order.add(id.toString()));
            ace.add("deathOrderTeams", order);
        }, () -> ace.addProperty("active", false));
        pub.add("acehunt", ace);

        JsonObject glad = new JsonObject();
        gladiators.activeSession().ifPresentOrElse(s -> {
            glad.addProperty("active", true);
            glad.addProperty("phase", s.phase().name());
            glad.addProperty("scheduleIndex", s.scheduleIndex());
            glad.addProperty("scheduleLength", s.schedule().size());
            glad.addProperty("fightsRecorded", s.fights().size());
            glad.addProperty("payoutCompleted", s.payoutCompleted());
            glad.addProperty("fightActive", s.activeFight().isPresent());
        }, () -> glad.addProperty("active", false));
        pub.add("gladiators", glad);

        JsonObject fin = new JsonObject();
        finale.activeSession().ifPresentOrElse(s -> {
            fin.addProperty("active", true);
            fin.addProperty("phase", s.phase().name());
            fin.addProperty("stage", s.stage());
            fin.addProperty("paused", s.paused());
            fin.addProperty("capturePointIndex", s.capturePointIndex());
            fin.addProperty("eggIndex", s.eggIndex());
            fin.addProperty("eggState", s.eggState().name());
            fin.addProperty("eggsDelivered", s.eggDeliveredCount());
            fin.addProperty("participants", s.participantCount());
            JsonObject finIntel = new JsonObject();
            finIntel.addProperty("restoreFailures", s.restoreFailures().size());
            finIntel.addProperty("eggRewardPending", s.eggRewardPending());
            finIntel.addProperty("capturePending", s.capturePending());
            intel.add("finale", finIntel);
        }, () -> fin.addProperty("active", false));
        pub.add("finale", fin);

        pub.addProperty("moneyFrozen", money.isFrozen());

        JsonObject root = new JsonObject();
        root.add("public", pub);
        root.add("intel", intel);
        return root;
    }
}
