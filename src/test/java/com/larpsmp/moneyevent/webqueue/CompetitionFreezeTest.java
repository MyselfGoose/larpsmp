package com.larpsmp.moneyevent.webqueue;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.larpsmp.moneyevent.auth.AuthConfig;
import com.larpsmp.moneyevent.db.DataSourceFactory;
import com.larpsmp.moneyevent.team.JdbcTeamRepository;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.TestDatabaseSupport;
import com.zaxxer.hikari.HikariDataSource;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** A freeze that cannot be saved must say so, stay frozen in memory, and be retried. */
class CompetitionFreezeTest {

    @Test
    void aFreezeThatCannotBeSavedReportsFailureButStaysFrozenAndKeepsRetrying() throws Exception {
        try (TestDatabaseSupport.Fixture fixture = TestDatabaseSupport.open("CompetitionFreezeTest")) {
            assumeTrue(fixture != null, "test database not available");
            AuthConfig.DatabaseConfig config = TestDatabaseSupport.resolveDatabaseConfig();
            HikariDataSource unreachable = DataSourceFactory.create(config);
            unreachable.close(); // every getConnection() now fails, like a database outage

            TeamService teams = new TeamService(new JdbcTeamRepository(fixture.dataSource()),
                    fixture.accounts(), message -> { });
            CompetitionService competition = new CompetitionService(
                    fixture.money(), teams, unreachable, Logger.getLogger("CompetitionFreezeTest"));
            try {
                assertFalse(fixture.money().isFrozen());
                assertFalse(competition.freeze("test outage", null), "caller is told the freeze was not saved");
                assertTrue(fixture.money().isFrozen(), "money is frozen in memory regardless (safe side)");
                assertFalse(competition.isFreezePersisted());

                // The poll keeps trying (and keeps failing here) instead of treating it as done.
                competition.checkCutoff();
                assertFalse(competition.isFreezePersisted());
            } finally {
                fixture.money().setFrozen(false);
            }
        }
    }
}
