package com.zcx.support;

import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ContextConfiguration;

/** 在 Flyway 启动前与测试清理前分别校验目标，避免误写开发库。 */
@ContextConfiguration(initializers = IsolatedTestDatabaseGuard.Initializer.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class IsolatedTestDatabaseGuard {

    /** 清理既有隔离库的测试夹具，保留迁移台账和固定角色；同一连接恢复外键检查。 */
    public static void resetBusinessTables(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        assertSafeTestSchema(jdbc.getDataSource());
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            if (!"food_market_platform_test".equals(connection.getCatalog())) {
                throw new IllegalStateException("Only the designated isolated test schema may be reset");
            }
            try (var statement=connection.createStatement()) {
                java.util.List<String> tables=new java.util.ArrayList<>();
                try (var rows=statement.executeQuery("SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE' AND TABLE_NAME NOT IN ('business_role','flyway_schema_history') ORDER BY TABLE_NAME")) {
                    while(rows.next()) { String table=rows.getString(1); if(!table.matches("[a-z][a-z0-9_]*")) { throw new IllegalStateException("Unsafe test table name"); } tables.add(table); }
                }
                statement.execute("SET FOREIGN_KEY_CHECKS=0");
                try { for(String table:tables) { statement.execute("TRUNCATE TABLE `"+table+"`"); } }
                finally { statement.execute("SET FOREIGN_KEY_CHECKS=1"); }
            }
            return null;
        });
    }

    private static final Pattern MYSQL_URL = Pattern.compile("^jdbc:mysql://[^/]+/([A-Za-z0-9_]+)(?:\\?.*)?$");

    @Autowired
    private DataSource guardedDataSource;

    @BeforeAll
    void checkActualTestDatabase() {
        assertSafeTestSchema(guardedDataSource);
    }

    public static void assertSafeTestSchema(DataSource dataSource) {
        try (var connection = dataSource.getConnection()) {
            connection.setReadOnly(true);
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT DATABASE()")) {
                if (!result.next()) {
                    throw new IllegalStateException("IsolatedTestDatabaseGuard: no database selected");
                }
                assertSafeSchemaName(result.getString(1));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("IsolatedTestDatabaseGuard: cannot verify test database", exception);
        }
    }

    static void assertSafeSchemaName(String schema) {
        if (schema == null || !schema.endsWith("_test") || "food_market_platform".equals(schema)) {
            throw new IllegalStateException("IsolatedTestDatabaseGuard: database must end with _test");
        }
    }

    public static class Initializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            var environment = context.getEnvironment();
            String url = environment.getRequiredProperty("spring.datasource.url");
            Matcher matcher = MYSQL_URL.matcher(url);
            if (!matcher.matches()) {
                throw new IllegalStateException("IsolatedTestDatabaseGuard: explicit MySQL test URL required");
            }
            assertSafeSchemaName(matcher.group(1));
            assertSafeTestSchema(new DriverManagerDataSource(url,
                    environment.getRequiredProperty("spring.datasource.username"),
                    environment.getRequiredProperty("spring.datasource.password")));
        }
    }
}
