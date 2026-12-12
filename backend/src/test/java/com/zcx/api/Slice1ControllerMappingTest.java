package com.zcx.api;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 1 固定 23 路径/26 操作的 Spring 映射门禁。 */
@SpringBootTest(properties = "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")
class Slice1ControllerMappingTest {

    private static final Set<String> PATHS = Set.of(
            "/api/v1/organizers", "/api/v1/organizers/{organizerRef}/certification",
            "/api/v1/organizers/{organizerRef}/certification/history",
            "/api/v1/organizers/{organizerRef}/certification/corrections",
            "/api/v1/organizers/{organizerRef}/certification/updates",
            "/api/v1/organizers/{organizerRef}/certification/reauthentication",
            "/api/v1/organizers/{organizerRef}/certification/decision",
            "/api/v1/organizers/{organizerRef}/certification/invalidation",
            "/api/v1/organizers/{organizerRef}/certification/materials/{materialRef}",
            "/api/v1/markets", "/api/v1/markets/{marketRef}",
            "/api/v1/markets/{marketRef}/application-open",
            "/api/v1/markets/{marketRef}/application-stop",
            "/api/v1/markets/{marketRef}/ready-to-start",
            "/api/v1/markets/{marketRef}/start",
            "/api/v1/markets/{marketRef}/fact-end",
            "/api/v1/markets/{marketRef}/cancel",
            "/api/v1/markets/{marketRef}/terminate",
            "/api/v1/markets/{marketRef}/publication",
            "/api/v1/markets/{marketRef}/lifecycle-history",
            "/api/v1/markets/{marketRef}/publication-history",
            "/api/v1/public/markets", "/api/v1/public/markets/{marketRef}");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void mapsTheApprovedSlice1Operations() {
        Set<String> paths = handlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getPatternValues().stream())
                .filter(PATHS::contains)
                .collect(Collectors.toSet());
        assertEquals(23, paths.size());
        assertTrue(paths.contains("/api/v1/organizers/{organizerRef}/certification"));
        assertTrue(paths.contains("/api/v1/markets/{marketRef}/terminate"));
        long operations = handlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(PATHS::contains))
                .count();
        assertEquals(27, operations);
    }
}
