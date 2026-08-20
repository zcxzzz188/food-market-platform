package com.zcx.service.organization;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.domain.dto.organization.CertificationMaterialRequest;
import com.zcx.domain.dto.organization.StructuredFactsJsonDeserializer;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructuredFactsContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void exposesExactlyTheApprovedTenKeysByMaterial() {
        assertEquals(Set.of("registrationSubject", "unifiedSocialCreditCode", "organizationName",
                "legalRepresentative", "registrationStatus"),
                StructuredFactsRegistry.allowedKeys("MAT-ORG-001"));
        assertEquals(Set.of("platformContactPerson", "platformContactMethod"),
                StructuredFactsRegistry.allowedKeys("MAT-ORG-002"));
        assertEquals(Set.of("authorizedPerson", "authorizationScope", "authorizationTerm"),
                StructuredFactsRegistry.allowedKeys("MAT-ORG-003"));
        assertEquals(Set.of(), StructuredFactsRegistry.allowedKeys("MAT-ORG-999"));
    }

    @Test
    void acceptsCanonicalStringFactsAndLegalEmptyOrNullOptionalValue() throws Exception {
        CertificationMaterialRequest request = objectMapper.readValue(
                "{\"materialCode\":\"MAT-ORG-001\",\"structuredFacts\":"
                        + "{\"registrationSubject\":\"企业\",\"registrationStatus\":\"存续\"}}",
                CertificationMaterialRequest.class);

        assertNotNull(request.getStructuredFacts());
        assertEquals("企业", request.getStructuredFacts().get("registrationSubject"));
        StructuredFactsRegistry.validate(request.getMaterialCode(), request.getStructuredFacts());
        StructuredFactsRegistry.validate("MAT-ORG-001", Map.of());
        assertTrue(StructuredFactsJsonDeserializer.parse(objectMapper, "{}").isEmpty());
        assertNull(StructuredFactsJsonDeserializer.parse(objectMapper, "null"));
    }

    @Test
    void rejectsUnknownInapplicableCaseVariantWhitespaceAndEmptyKeys() throws Exception {
        assertRegistryRejects("MAT-ORG-001", Map.of("unknownFact", "x"));
        assertRegistryRejects("MAT-ORG-001", Map.of("platformContactPerson", "x"));
        assertRegistryRejects("MAT-ORG-001", Map.of("RegistrationSubject", "x"));
        assertRegistryRejects("MAT-ORG-001", Map.of(" registrationSubject", "x"));
        assertRegistryRejects("MAT-ORG-001", Map.of("", "x"));
    }

    @Test
    void rejectsDuplicateKeysAndNonStringValuesWithoutCoercion() {
        assertThrows(Exception.class, () -> StructuredFactsJsonDeserializer.parse(objectMapper,
                "{\"registrationSubject\":\"a\",\"registrationSubject\":\"b\"}"));
        assertThrows(Exception.class, () -> StructuredFactsJsonDeserializer.parse(objectMapper,
                "{\"registrationSubject\":1}"));
        assertThrows(Exception.class, () -> StructuredFactsJsonDeserializer.parse(objectMapper,
                "{\"registrationSubject\":null}"));
        assertThrows(Exception.class, () -> objectMapper.readValue(
                "{\"materialCode\":\"MAT-ORG-001\",\"structuredFacts\":{"
                        + "\"registrationSubject\":\"a\",\"registrationSubject\":\"b\"}}",
                CertificationMaterialRequest.class));
    }

    @Test
    void rejectsTrailingJsonAndNullJavaFactValues() {
        assertThrows(Exception.class, () -> StructuredFactsJsonDeserializer.parse(objectMapper, "{} {}"));
        Map<String, String> facts = new java.util.HashMap<>();
        facts.put("registrationSubject", null);
        assertThrows(BusinessException.class, () -> StructuredFactsRegistry.validate("MAT-ORG-001", facts));
    }

    private static void assertRegistryRejects(String materialCode, Map<String, String> facts) {
        assertThrows(BusinessException.class, () -> StructuredFactsRegistry.validate(materialCode, facts));
    }
}
