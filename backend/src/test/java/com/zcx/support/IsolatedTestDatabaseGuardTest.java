package com.zcx.support;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IsolatedTestDatabaseGuardTest {

    @Test
    void acceptsOnlyTestSchemaNames() {
        assertDoesNotThrow(() -> IsolatedTestDatabaseGuard.assertSafeSchemaName("food_market_platform_test"));
        for (String schema : new String[]{null, "food_market_platform", "food_market_platform_test_copy", ""}) {
            assertThrows(IllegalStateException.class, () -> IsolatedTestDatabaseGuard.assertSafeSchemaName(schema));
        }
    }

    @Test
    void refusesDevelopmentUrlBeforeOpeningConnectionOrStartingFlyway() {
        try (var context = new GenericApplicationContext()) {
            context.setEnvironment(new MockEnvironment().withProperty("spring.datasource.url",
                    "jdbc:mysql://127.0.0.1:13306/food_market_platform"));
            assertThrows(IllegalStateException.class,
                    () -> new IsolatedTestDatabaseGuard.Initializer().initialize(context));
        }
    }
}
