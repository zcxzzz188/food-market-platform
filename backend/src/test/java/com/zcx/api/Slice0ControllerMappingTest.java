package com.zcx.api;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 在无数据库上下文中确认 16 个 Slice 0 HTTP 操作仍被 Spring 映射。 */
@SpringBootTest(properties = "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")
class Slice0ControllerMappingTest {

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void mapsTheApprovedSixteenOperations() {
        Set<String> paths = handlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getPatternValues().stream())
                .filter(path -> path.startsWith("/api/v1/"))
                .collect(Collectors.toSet());
        assertEquals(15, paths.size());
        assertTrue(paths.contains("/api/v1/auth/login"));
        assertTrue(paths.contains("/api/v1/organizers/{organizerRef}/members"));
        assertTrue(paths.contains("/api/v1/markets/{marketRef}/reviewer-assignments"));
        assertTrue(paths.contains("/api/v1/todos/{todoRef}/acknowledge"));
        long operations = handlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(path -> path.startsWith("/api/v1/")))
                .count();
        assertEquals(16, operations);
    }
}
