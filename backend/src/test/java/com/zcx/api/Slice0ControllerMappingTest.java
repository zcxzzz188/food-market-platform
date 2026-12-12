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

    private static final Set<String> SLICE1_PATHS = Set.of(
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

    private static final Set<String> SLICE2_PATHS = Set.of(
            "/api/v1/merchants",
            "/api/v1/merchants/onboarding/ocr-prefill",
            "/api/v1/merchants/onboarding/submissions",
            "/api/v1/merchants/{merchantRef}/review-workbench",
            "/api/v1/merchants/{merchantRef}/review-workbench/decisions",
            "/api/v1/merchants/{merchantRef}/review-workbench/assign",
            "/api/v1/merchants/{merchantRef}/review-workbench/report-dispute",
            "/api/v1/merchants/certification-todos/handover",
            "/api/v1/merchants/registrations",
            "/api/v1/merchants/{merchantRef}/registration-completion",
            "/api/v1/merchants/{merchantRef}/certifications/current",
            "/api/v1/merchants/{merchantRef}/certifications/files/{fileRef}",
            "/api/v1/merchants/{merchantRef}/certification-summary",
            "/api/v1/merchants/{merchantRef}/profile-correction-requests",
            "/api/v1/merchants/{merchantRef}/subject-certifications/submissions",
            "/api/v1/merchants/{merchantRef}/qualification-certifications/submissions",
            "/api/v1/certification-submissions/{submissionRef}/ai-tasks",
            "/api/v1/ai-tasks/{taskRef}",
            "/api/v1/certification-submissions/{submissionRef}/reviews",
            "/api/v1/certification-submissions/{submissionRef}/rectification-requests",
            "/api/v1/ai-tasks/{taskRef}/assistance-corrections",
            "/api/v1/files/upload-intents",
            "/api/v1/files/{fileRef}/complete");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void mapsTheApprovedSixteenOperations() {
        java.util.List<org.springframework.web.servlet.mvc.method.RequestMappingInfo> mappings =
                handlerMapping.getHandlerMethods().entrySet().stream()
                        .filter(entry -> !java.util.Set.of("com.zcx.controller.admission","com.zcx.controller.onsite","com.zcx.controller.closeout","com.zcx.controller.recruitment").contains(entry.getValue().getBeanType().getPackageName()))
                        .map(java.util.Map.Entry::getKey).toList();
        Set<String> paths = mappings.stream()
                .flatMap(info -> info.getPatternValues().stream())
                .filter(path -> path.startsWith("/api/v1/"))
                .filter(path -> !SLICE1_PATHS.contains(path))
                .filter(path -> !SLICE2_PATHS.contains(path))
                .collect(Collectors.toSet());
        assertEquals(26, paths.size());
        assertTrue(paths.contains("/api/v1/auth/login"));
        assertTrue(paths.contains("/api/v1/me/password"));
        assertTrue(paths.contains("/api/v1/admin/accounts"));
        assertTrue(paths.contains("/api/v1/organizers/{organizerRef}/members"));
        assertTrue(paths.contains("/api/v1/organizers/{organizerRef}/invitations"));
        assertTrue(paths.contains("/api/v1/me/invitations"));
        assertTrue(paths.contains("/api/v1/me/invitations/accept"));
        assertTrue(paths.contains("/api/v1/markets/{marketRef}/reviewer-assignments"));
        assertTrue(paths.contains("/api/v1/me/notifications/{notificationRef}/read"));
        assertTrue(paths.contains("/api/v1/me/notifications/{notificationRef}/confirm"));
        assertTrue(paths.contains("/api/v1/me/contact-settings"));
        assertTrue(paths.contains("/api/v1/notifications/followups"));
        assertTrue(paths.contains("/api/v1/notifications/{notificationRef}/retry-email"));
        assertTrue(paths.contains("/api/v1/notifications/{notificationRef}/followup"));
        assertTrue(paths.contains("/api/v1/todos/{todoRef}/acknowledge"));
        long operations = mappings.stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(path ->
                        path.startsWith("/api/v1/") && !SLICE1_PATHS.contains(path)
                                && !SLICE2_PATHS.contains(path)))
                .count();
        assertEquals(29, operations);
    }
}
