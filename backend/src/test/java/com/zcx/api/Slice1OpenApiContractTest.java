package com.zcx.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 1 正式 OpenAPI 的 23 路径/26 操作和公共八字段门禁。 */
class Slice1OpenApiContractTest {

    private static final Path OPENAPI = Path.of("src/main/resources/openapi/slice-1.yaml");

    @Test
    void exposesTheApprovedSlice1Operations() throws IOException {
        String yaml = Files.readString(OPENAPI);
        Object parsed = new Yaml().load(yaml);
        assertTrue(parsed instanceof java.util.Map<?, ?>);
        Map<?, ?> document = (Map<?, ?>) parsed;
        assertEquals(23, ((Map<?, ?>) document.get("paths")).size());
        Map<?, ?> components = (Map<?, ?>) document.get("components");
        Map<?, ?> schemas = (Map<?, ?>) components.get("schemas");
        assertLocalRefsResolve(document, schemas);
        List<String> operationIds = List.of(
                "listOrganizerCertificationGovernance", "createOrganizer", "getOrganizerCertification",
                "submitOrganizerCertificationFirst", "listOrganizerCertificationHistory",
                "submitOrganizerCertificationCorrection", "submitOrganizerCertificationNormalUpdate",
                "submitOrganizerCertificationReauthentication", "decideOrganizerCertification",
                "invalidateOrganizerCertification", "getOrganizerCertificationMaterialObject",
                "listMarkets", "createMarket", "getMarket", "updateMarketConfiguration",
                "openMarketApplication", "stopMarketApplication", "markMarketReadyToStart",
                "startMarketFact", "endMarketFact", "cancelMarketBeforeStart",
                "terminateStartedMarket", "changeMarketPublication",
                "listMarketLifecycleHistory", "listMarketPublicationHistory", "listPublicMarkets", "getPublicMarket");
        assertTrue(yaml.startsWith("openapi: 3.1.0"));
        assertTrue(yaml.contains("version: 1.0.0-slice1"));
        assertEquals(27, yaml.lines().filter(line -> line.strip().startsWith("operationId:")).count());
        assertEquals(23, yaml.lines().filter(line -> line.startsWith("  /")).count());
        assertTrue(operationIds.stream().allMatch(yaml::contains));
        assertTrue(yaml.contains("bearerAuth"));
        assertTrue(yaml.contains("Idempotency-Key"));
        assertTrue(yaml.contains("certificationStatus"));
        assertTrue(yaml.contains("marketRef"));
        assertTrue(yaml.contains("demoDataFlag"));
        assertFalse(yaml.contains("tenantId"));
        assertFalse(yaml.contains("organizerId"));
        assertFalse(yaml.contains("merchantApplication"));
        assertTrue(yaml.contains("name: pageNum"));
        assertTrue(yaml.contains("name: pageSize"));
        assertTrue(yaml.contains("default: 10"));
        assertTrue(yaml.contains("required: [code, msg, data]"));
        assertTrue(countSuccessConstCodes(parsed) > 0, "Slice 1 must declare at least one success Result const");
        assertFalse(yaml.contains("const: 200000"), "Slice 1 must not retain the legacy success const");
        assertTrue(yaml.contains("X-Request-Id"));
        assertTrue(yaml.contains("OrganizerCertificationGovernanceListResult"));
        assertTrue(yaml.contains("MarketListResult"));
        assertTrue(yaml.contains("PublicMarketListResult"));
        assertFalse(yaml.contains("page[after]"));
        assertFalse(yaml.contains("page[size]"));
        assertFalse(yaml.contains("nextAfter"));
        assertFalse(yaml.contains("requestId:"));
    }

    private static void assertLocalRefsResolve(Object node, java.util.Map<?, ?> schemas) {
        if (node instanceof java.util.Map<?, ?> map) {
            Object reference = map.get("$ref");
            if (reference instanceof String ref && ref.startsWith("#/components/schemas/")) {
                String schemaName = ref.substring("#/components/schemas/".length());
                assertTrue(schemas.containsKey(schemaName), "Unresolved OpenAPI schema ref: " + ref);
            }
            map.values().forEach(value -> assertLocalRefsResolve(value, schemas));
        } else if (node instanceof Iterable<?> iterable) {
            iterable.forEach(value -> assertLocalRefsResolve(value, schemas));
        }
    }

    private static int countSuccessConstCodes(Object node) {
        int count = 0;
        if (node instanceof Map<?, ?> map) {
            Object properties = map.get("properties");
            if (properties instanceof Map<?, ?> propertyMap) {
                Object code = propertyMap.get("code");
                if (code instanceof Map<?, ?> codeMap && codeMap.containsKey("const")) {
                    assertEquals(200, ((Number) codeMap.get("const")).intValue(),
                            "every OpenAPI success Result const must be 200");
                    count++;
                }
            }
            for (Object value : map.values()) {
                count += countSuccessConstCodes(value);
            }
        } else if (node instanceof Iterable<?> iterable) {
            for (Object value : iterable) {
                count += countSuccessConstCodes(value);
            }
        }
        return count;
    }
}
