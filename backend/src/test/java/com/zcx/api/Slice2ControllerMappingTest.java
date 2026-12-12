package com.zcx.api;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 2 固定商户准入、认证复核、AI 辅助和摘要接口映射。 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "spring.main.lazy-initialization=true"
})
class Slice2ControllerMappingTest {

    private static final Set<String> PATHS = Set.of(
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
            "/api/v1/ai-tasks/{taskRef}/assistance-corrections");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void mapsTheApprovedSlice2Operations() {
        Set<String> paths = handlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getPatternValues().stream())
                .filter(PATHS::contains)
                .collect(Collectors.toSet());
        assertEquals(PATHS, paths);
        assertTrue(handlerMapping.getHandlerMethods().keySet().stream()
                .anyMatch(info -> info.getPatternValues().contains(
                        "/api/v1/certification-submissions/{submissionRef}/reviews")));
        long operations = handlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(PATHS::contains))
                .count();
        assertEquals(21, operations);
        assertTrue(handlerMapping.getHandlerMethods().keySet().stream()
                .anyMatch(info -> info.getPatternValues().contains(
                        "/api/v1/merchants/{merchantRef}/certification-summary")));
    }
}
