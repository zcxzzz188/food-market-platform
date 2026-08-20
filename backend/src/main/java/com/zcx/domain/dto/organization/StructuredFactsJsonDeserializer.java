package com.zcx.domain.dto.organization;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads structured facts without coercion, trimming, case folding, or duplicate-key overwrite.
 * The material-specific allow-list is enforced by {@code StructuredFactsRegistry}.
 */
public final class StructuredFactsJsonDeserializer extends StdDeserializer<Map<String, String>> {

    public StructuredFactsJsonDeserializer() {
        super(Map.class);
    }

    @Override
    public Map<String, String> deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw JsonMappingException.from(parser, "structuredFacts must be a JSON object.");
        }
        return readObject(parser);
    }

    /** Parses a multipart JSON part and rejects trailing tokens as well as malformed members. */
    public static Map<String, String> parse(ObjectMapper objectMapper, String json) throws IOException {
        try (JsonParser parser = objectMapper.getFactory().createParser(json)) {
            JsonToken first = parser.nextToken();
            if (first == null || first == JsonToken.VALUE_NULL) {
                return null;
            }
            if (first != JsonToken.START_OBJECT) {
                throw JsonMappingException.from(parser, "structuredFacts must be a JSON object.");
            }
            Map<String, String> result = readObject(parser);
            if (parser.nextToken() != null) {
                throw JsonMappingException.from(parser, "structuredFacts must contain one JSON object.");
            }
            return result;
        }
    }

    private static Map<String, String> readObject(JsonParser parser) throws IOException {
        Map<String, String> facts = new LinkedHashMap<>();
        Set<String> keys = new HashSet<>();
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            if (parser.currentToken() != JsonToken.FIELD_NAME) {
                throw JsonMappingException.from(parser, "structuredFacts contains an invalid member.");
            }
            String key = parser.currentName();
            if (!keys.add(key)) {
                throw JsonMappingException.from(parser, "structuredFacts contains a duplicate key.");
            }
            JsonToken valueToken = parser.nextToken();
            if (valueToken != JsonToken.VALUE_STRING) {
                throw JsonMappingException.from(parser, "structuredFacts values must be strings.");
            }
            facts.put(key, parser.getText());
        }
        return facts;
    }
}
