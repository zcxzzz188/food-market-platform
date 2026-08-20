package com.zcx.service.organization;

import com.zcx.common.exception.ApiExceptions;
import java.util.Map;
import java.util.Set;

/** Closed structuredFacts registry sourced from the approved 02A material semantics. */
public final class StructuredFactsRegistry {

    private static final Map<String, Set<String>> ALLOWED_KEYS = Map.of(
            "MAT-ORG-001", Set.of(
                    "registrationSubject", "unifiedSocialCreditCode", "organizationName",
                    "legalRepresentative", "registrationStatus"),
            "MAT-ORG-002", Set.of(
                    "platformContactPerson", "platformContactMethod"),
            "MAT-ORG-003", Set.of(
                    "authorizedPerson", "authorizationScope", "authorizationTerm"));

    private StructuredFactsRegistry() {
    }

    public static void validate(String materialCode, Map<String, String> facts) {
        if (facts == null || facts.isEmpty()) {
            return;
        }
        Set<String> allowedKeys = ALLOWED_KEYS.get(materialCode);
        if (allowedKeys == null || facts.size() > 100) {
            throw ApiExceptions.validation("structuredFacts 键集合无效。");
        }
        for (Map.Entry<String, String> entry : facts.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isEmpty() || !allowedKeys.contains(key) || entry.getValue() == null) {
                throw ApiExceptions.validation("structuredFacts 键集合无效。");
            }
        }
    }

    public static Set<String> allowedKeys(String materialCode) {
        return ALLOWED_KEYS.getOrDefault(materialCode, Set.of());
    }
}
