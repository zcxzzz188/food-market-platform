package com.zcx.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.Yaml;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 2 OpenAPI 路径、幂等头和私有对象引用格式门禁。 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "spring.main.lazy-initialization=true"
})
class Slice2OpenApiContractTest {

    @Autowired
    private RequestMappingHandlerMapping mappings;
    private final ObjectMapper json = new ObjectMapper();

    private static final Path OPENAPI = Path.of("src/main/resources/openapi/slice-2.yaml");

    @Test
    void retainsExistingSlice2SchemaAndSecurityConventions() throws IOException {
        String yaml = Files.readString(OPENAPI);
        assertEquals(23, yaml.lines().filter(line -> line.startsWith("  /")).count());
        assertTrue(yaml.contains("url: /api/v1"));
        assertFalse(yaml.contains("  /api/v1/"));
        assertTrue(yaml.contains("Idempotency-Key"));
        assertTrue(yaml.contains("Idempotency-Replayed"));
        assertTrue(yaml.contains("X-Request-Id"));
        assertTrue(yaml.contains("^obj_[0-9a-f]{32}$"));
        assertTrue(yaml.contains("AI 结果不直接形成最终认证结论"));
        assertTrue(yaml.contains("MerchantAiTaskReceipt"));
        assertTrue(yaml.contains("/files/upload-intents"));
        assertTrue(yaml.contains("/files/{fileRef}/complete"));
        assertTrue(yaml.contains("required: [code, msg, data]"));
        assertTrue(yaml.contains("code: { type: integer, format: int32 }"));
        assertTrue(yaml.contains("msg: { type: string }"));
        assertFalse(yaml.contains("message:"));
        assertFalse(yaml.contains("requestId:"));
        assertTrue(yaml.contains("enum: [FIXED_FOOD_MERCHANT, FOOD_STALL]"));
        assertFalse(yaml.contains("STALL_FOOD_MERCHANT"));
        assertTrue(yaml.contains("multipart/form-data"));
        assertTrue(yaml.contains("FileUploadCompletionRequest"));
        assertTrue(yaml.contains("format: binary"));
    }

    @Test
    void everySpringOperationAndItsJsonContractMatchesOpenApi() throws Exception {
        Map<String, JsonNode> documents = new TreeMap<>();
        Map<String, JsonNode> operations = new TreeMap<>();
        for (int slice = 0; slice <= 5; slice++) {
            JsonNode doc = json.valueToTree(new Yaml().load(Files.readString(
                    Path.of("src/main/resources/openapi/slice-" + slice + ".yaml"))));
            doc.path("paths").fields().forEachRemaining(path -> path.getValue().fields().forEachRemaining(op -> {
                if (Set.of("get", "post", "patch", "put", "delete").contains(op.getKey())) {
                    String key = op.getKey() + " /api/v1" + path.getKey();
                    assertTrue(operations.put(key, op.getValue()) == null, "Duplicate documentation: " + key);
                    documents.put(key, doc);
                }
            }));
        }
        Set<String> actual = new TreeSet<>();
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            for (String path : mapping.getPatternValues()) {
                if (!path.startsWith("/api/v1/")) { continue; }
                for (org.springframework.web.bind.annotation.RequestMethod verb : mapping.getMethodsCondition().getMethods()) {
                    String key = verb.name().toLowerCase(Locale.ROOT) + " " + path;
                    actual.add(key);
                    assertTrue(operations.containsKey(key), "Undocumented Spring operation: " + key);
                    JsonNode doc = documents.get(key), op = operations.get(key);
                    Set<String> queryNames = new TreeSet<>();
                    for (JsonNode parameter : op.path("parameters")) {
                        JsonNode resolved = expand(doc, parameter);
                        if ("query".equals(resolved.path("in").asText())) { queryNames.add(resolved.path("name").asText()); }
                    }
                    for (java.lang.reflect.Parameter parameter : handler.getMethod().getParameters()) {
                        if (parameter.isAnnotationPresent(RequestBody.class)) {
                            checkSchema(doc, op.path("requestBody").path("content").path("application/json").path("schema"),
                                    json.constructType(parameter.getParameterizedType()), key + " request", new HashSet<>());
                        } else if (verb == org.springframework.web.bind.annotation.RequestMethod.GET
                                && parameter.getType().getPackageName().startsWith("com.zcx.domain.dto")) {
                            Set<String> fields = new TreeSet<>();
                            json.getSerializationConfig().introspect(json.constructType(parameter.getType()))
                                    .findProperties().forEach(p -> fields.add(p.getName()));
                            assertEquals(fields, queryNames, key + " query fields");
                        }
                    }
                    JavaType response = json.constructType(handler.getMethod().getGenericReturnType());
                    if (response.hasRawClass(ResponseEntity.class)) { response = response.containedType(0); }
                    final JavaType body = response;
                    assertTrue(op.path("responses").properties().stream().anyMatch(e -> e.getKey().startsWith("2")), key + " missing success response");
                    op.path("responses").fields().forEachRemaining(entry -> {
                        if (entry.getKey().startsWith("2")) {
                            JsonNode schema = expand(doc, entry.getValue()).path("content").path("application/json").path("schema");
                            if (body.hasRawClass(com.zcx.common.api.Result.class)) { assertFalse(schema.isMissingNode(), key + " missing JSON response schema"); }
                            if (!schema.isMissingNode()) { checkSchema(doc, schema, body, key + " response", new HashSet<>()); }
                        }
                    });
                }
            }
        });
        assertEquals(operations.keySet(), actual, "OpenAPI and Spring route/method sets must be identical");
        System.out.println("OpenAPI reflection: " + actual.size() + " Spring operations matched");
    }

    private JsonNode expand(JsonNode doc, JsonNode schema) {
        if (schema.has("$ref")) { return expand(doc, doc.at(schema.path("$ref").asText().substring(1))); }
        for (String union : List.of("anyOf", "oneOf")) {
            for (JsonNode option : schema.path(union)) {
                if (!"null".equals(option.path("type").asText())) { return expand(doc, option); }
            }
        }
        ObjectNode result = json.createObjectNode();
        for (JsonNode part : schema.path("allOf")) {
            JsonNode resolved = expand(doc, part);
            resolved.fields().forEachRemaining(f -> {
                if ("properties".equals(f.getKey()) && result.has("properties")) {
                    ((ObjectNode) result.get("properties")).setAll((ObjectNode) f.getValue());
                } else { result.set(f.getKey(), f.getValue().deepCopy()); }
            });
        }
        schema.fields().forEachRemaining(f -> {
            if ("properties".equals(f.getKey()) && result.has("properties")) {
                ObjectNode merged = result.path("properties").deepCopy();
                f.getValue().fields().forEachRemaining(p -> merged.set(p.getKey(), p.getValue()));
                result.set("properties", merged);
            } else { result.set(f.getKey(), f.getValue()); }
        });
        return result;
    }

    private void checkSchema(JsonNode doc, JsonNode schema, JavaType type, String location, Set<String> checked) {
        assertFalse(schema.isMissingNode(), location + " missing schema");
        if (type == null || type.hasRawClass(Void.class) || type.hasRawClass(Object.class)) { return; }
        JsonNode resolved = expand(doc, schema);
        if (!checked.add(type.toCanonical() + resolved.toString())) { return; }
        if (type.isCollectionLikeType()) {
            assertEquals("array", resolved.path("type").asText(), location);
            checkSchema(doc, resolved.path("items"), type.getContentType(), location + "[]", checked);
            return;
        }
        String scalar = type.hasRawClass(String.class) || type.getRawClass().getPackageName().startsWith("java.time") ? "string"
                : type.hasRawClass(boolean.class) || type.hasRawClass(Boolean.class) ? "boolean"
                : type.hasRawClass(java.math.BigDecimal.class) || type.hasRawClass(Double.class) ? "number"
                : type.isPrimitive() || Number.class.isAssignableFrom(type.getRawClass()) ? "integer" : null;
        if (scalar != null) {
            JsonNode declared = resolved.path("type");
            assertTrue(declared.isArray() ? declared.toString().contains('"' + scalar + '"') : scalar.equals(declared.asText()), location + " type: " + declared);
            return;
        }
        if (type.isMapLikeType()) {
            assertEquals("object", resolved.path("type").asText(), location);
            checkSchema(doc, resolved.path("additionalProperties"), type.getContentType(), location + " map value", checked);
            return;
        }
        List<BeanPropertyDefinition> properties = json.getSerializationConfig().introspect(type).findProperties();
        Set<String> names = new TreeSet<>(), declared = new TreeSet<>();
        properties.forEach(p -> names.add(p.getName()));
        resolved.path("properties").fieldNames().forEachRemaining(declared::add);
        assertEquals(names, declared, location + " " + type.getRawClass().getSimpleName() + " fields");
        for (BeanPropertyDefinition property : properties) {
            checkSchema(doc, resolved.path("properties").path(property.getName()), property.getPrimaryType(),
                    location + "." + property.getName(), checked);
            if (property.getField() != null) {
                jakarta.validation.constraints.Pattern pattern = property.getField().getAnnotation(jakarta.validation.constraints.Pattern.class);
                if (pattern != null && pattern.regexp().matches("[A-Za-z_/]+(\\|[A-Za-z_/]+)+")) {
                    Set<String> values = new TreeSet<>();
                    resolved.path("properties").path(property.getName()).path("enum").forEach(v -> values.add(v.asText()));
                    assertEquals(new TreeSet<>(List.of(pattern.regexp().split("\\|"))), values, location + "." + property.getName() + " enum");
                }
            }
        }
    }
}
