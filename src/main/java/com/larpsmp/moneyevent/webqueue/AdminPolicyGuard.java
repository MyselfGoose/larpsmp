package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.policy.PolicyCatalog;
import com.larpsmp.moneyevent.policy.PolicyService;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog.CommandSpec;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Decides, from the operator-editable policy, whether an admin command is allowed, needs a fresh
 * email code, or is refused. The decision is pure ({@link #decide}) so it can be tested without a
 * database. The relation between the acting admin and the target (self, own team, someone else) and
 * the admin's recent money total are read here, off the main thread.
 */
public final class AdminPolicyGuard {

    public enum Relation { SELF, TEAM, OTHER }

    /** {@code denied} wins; otherwise {@code stepUp} says a fresh email code is needed. */
    public record Decision(boolean denied, boolean stepUp, @Nullable String code, @Nullable String detail) {
        static Decision allow(boolean stepUp) {
            return new Decision(false, stepUp, null, null);
        }

        static Decision deny(String code, String detail) {
            return new Decision(true, false, code, detail);
        }
    }

    /** Commands that change a player's standing in the competition (as opposed to their money). */
    static final Set<String> STANDING_TYPES = Set.of(
            "role.set", "role.clear", "tier.set", "tier.clear", "team.assign", "team.unassign", "visibility.player",
            "admin.grant", "admin.revoke");

    private final PolicyService policy;

    public AdminPolicyGuard(PolicyService policy) {
        this.policy = policy;
    }

    public Decision evaluate(Connection conn, WebCommandProcessor.Claimed cmd, CommandSpec spec,
                             Map<String, Object> params, UUID actorAccountId) throws SQLException {
        boolean money = "money".equals(spec.handler());
        boolean standing = STANDING_TYPES.contains(spec.type());
        Relation relation = Relation.OTHER;
        long prior = 0;
        if ((spec.type().equals("admin.grant") || spec.type().equals("admin.revoke"))
                && competitorTeamOf(conn, actorAccountId) != null && !isServerOperator(conn, actorAccountId)) {
            return Decision.deny("competing_admin_appoint", "An admin who is competing cannot appoint or remove "
                    + "administrators from the website. Ask an operator or a non-competing admin.");
        }
        if (money || standing) {
            relation = relation(conn, spec, params, actorAccountId);
        }
        if (money && (spec.type().equals("money.give") || spec.type().equals("money.take"))) {
            prior = recentMoneyTotal(conn, actorAccountId, cmd.id());
        }
        return decide(policy, spec, params, relation, prior);
    }

    /** Pure decision. {@code priorWindowTotal} is what this admin already moved in the rolling window. */
    static Decision decide(PolicyService policy, CommandSpec spec, Map<String, Object> params,
                           Relation relation, long priorWindowTotal) {
        boolean money = "money".equals(spec.handler());
        boolean standing = STANDING_TYPES.contains(spec.type());
        boolean stepUp = spec.stepUp();

        if (money) {
            Object amountValue = params.get("amount");
            long amount = amountValue instanceof Long number ? number : 0;
            boolean giveOrTake = spec.type().equals("money.give") || spec.type().equals("money.take");
            if (giveOrTake) {
                if (amount > policy.number(PolicyCatalog.MONEY_STEP_UP_OVER)) {
                    stepUp = true;
                }
                long total = priorWindowTotal + amount;
                long cap = policy.number(PolicyCatalog.MONEY_WINDOW_CAP);
                if (cap > 0 && total > cap) {
                    return Decision.deny("policy_money_cap", "This would bring your money changes in the last "
                            + policy.number(PolicyCatalog.MONEY_WINDOW_MINUTES) + " minutes to $" + total
                            + ", over the limit of $" + cap + ". Try again later or ask an operator to change the limit.");
                }
                if (total > policy.number(PolicyCatalog.MONEY_WINDOW_STEP_UP_OVER)) {
                    stepUp = true;
                }
            }
        } else if (spec.requiresStepUp(params)) {
            stepUp = true;
        }

        // Lock-out guard: an admin never removes their own admin role from the website. The server
        // console (/larp deop) stays the recovery path, and another admin can still do it on request.
        if (spec.type().equals("admin.revoke") && relation == Relation.SELF) {
            return Decision.deny("self_revoke", "You cannot remove your own admin role from the website. "
                    + "Ask another admin, or use the server console.");
        }

        if ((money || standing) && relation != Relation.OTHER) {
            String key = money
                    ? (relation == Relation.SELF ? PolicyCatalog.SELF_MONEY : PolicyCatalog.TEAM_MONEY)
                    : (relation == Relation.SELF ? PolicyCatalog.SELF_STANDING : PolicyCatalog.TEAM_STANDING);
            switch (policy.action(key)) {
                case DENY -> {
                    return Decision.deny("policy_denied", relation == Relation.SELF
                            ? "Policy does not allow an admin to do this to their own account. An operator can change that on the Policy page."
                            : "Policy does not allow an admin to do this to their own team. An operator can change that on the Policy page.");
                }
                case STEP_UP -> stepUp = true;
                default -> { }
            }
        }
        return Decision.allow(stepUp);
    }

    /** Self, a member of the acting admin's own team, or anyone else. */
    private Relation relation(Connection conn, CommandSpec spec, Map<String, Object> params, UUID actor)
            throws SQLException {
        String targetName = spec.targetParam() == null ? null : (String) params.get(spec.targetParam());
        UUID targetId = targetName == null ? null : accountIdOf(conn, targetName);
        if (targetId != null && targetId.equals(actor)) {
            return Relation.SELF;
        }
        UUID actorTeam = competitorTeamOf(conn, actor);
        if (actorTeam == null) {
            return Relation.OTHER;
        }
        if (targetId != null && actorTeam.equals(competitorTeamOf(conn, targetId))) {
            return Relation.TEAM;
        }
        // Moving someone onto the acting admin's team changes that team's total as well.
        Object destination = params.get("team");
        if (spec.type().equals("team.assign") && destination instanceof String slug
                && actorTeam.equals(teamIdOfSlug(conn, slug))) {
            return Relation.TEAM;
        }
        // A competing operator may appoint admins (operators can do so from the console anyway), but the change
        // is judged under the team rule like any change to their own side. Competing non-operators never reach
        // here: evaluate() refuses them outright.
        if (spec.type().equals("admin.grant") || spec.type().equals("admin.revoke")) {
            return Relation.TEAM;
        }
        return Relation.OTHER;
    }

    private static @Nullable UUID accountIdOf(Connection conn, String username) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT id FROM accounts WHERE lower(username) = ?")) {
            statement.setString(1, username.toLowerCase(Locale.ROOT));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getObject(1, UUID.class) : null;
            }
        }
    }

    private static boolean isServerOperator(Connection conn, UUID accountId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT 1 FROM account_server_operators WHERE account_id = ?")) {
            statement.setObject(1, accountId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static @Nullable UUID competitorTeamOf(Connection conn, UUID accountId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT m.team_id FROM team_memberships m JOIN teams t ON t.id = m.team_id AND t.archived_at IS NULL "
                        + "JOIN account_participation p ON p.account_id = m.account_id AND p.competitor = TRUE "
                        + "WHERE m.account_id = ?")) {
            statement.setObject(1, accountId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getObject(1, UUID.class) : null;
            }
        }
    }

    private static @Nullable UUID teamIdOfSlug(Connection conn, String slug) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT id FROM teams WHERE slug = ? AND archived_at IS NULL")) {
            statement.setString(1, slug);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getObject(1, UUID.class) : null;
            }
        }
    }

    /** Dollars this admin already gave or took through the website inside the rolling window. */
    private long recentMoneyTotal(Connection conn, UUID actor, UUID thisCommand) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COALESCE(SUM((payload ->> 'amount')::bigint), 0) FROM web_commands "
                        + "WHERE actor_account_id = ? AND type IN ('money.give', 'money.take') AND status = 'APPLIED' "
                        + "AND id <> ? AND submitted_at > now() - make_interval(mins => ?)")) {
            statement.setObject(1, actor);
            statement.setObject(2, thisCommand);
            statement.setInt(3, (int) policy.number(PolicyCatalog.MONEY_WINDOW_MINUTES));
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
