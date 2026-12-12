package com.zcx;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("it")
class MySqlConnectionIT extends com.zcx.support.IsolatedTestDatabaseGuard {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    @Test
    void validatesReplayedMigrationsAndHasNoPendingVersion() {
        assertEquals("29", flyway.info().current().getVersion().getVersion());
        assertEquals(true, flyway.validateWithResult().validationSuccessful);
        assertEquals(0, flyway.info().pending().length);
        assertEquals(0, flyway.migrate().migrationsExecuted);
    }

    @Test
    void connectsToMySqlAndAppliesSlice0Migrations() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT 1")) {
                resultSet.next();
                assertEquals(1, resultSet.getInt(1));
            }

            try (ResultSet resultSet = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.tables "
                            + "WHERE table_schema = DATABASE() "
                            + "AND table_name IN ('user_account', 'business_role', 'account_role', "
                            + "'organizer', 'food_market', 'auth_refresh_token', 'organizer_member', "
                            + "'market_authorization', 'activity_reviewer_assignment', 'notification', "
                            + "'todo_item', 'audit_log')")) {
                resultSet.next();
                assertEquals(12, resultSet.getInt(1));
            }

            try (ResultSet resultSet = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns "
                            + "WHERE table_schema = DATABASE() AND table_name = 'user_account' "
                            + "AND column_name = 'account_ref'")) {
                resultSet.next();
                assertEquals(1, resultSet.getInt(1));
            }

            try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM business_role")) {
                resultSet.next();
                assertEquals(5, resultSet.getInt(1));
            }
        }
    }
}
