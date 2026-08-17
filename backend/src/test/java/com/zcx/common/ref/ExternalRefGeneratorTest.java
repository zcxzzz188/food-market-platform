package com.zcx.common.ref;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalRefGeneratorTest {

    @Test
    void generatesRandomLowerHexReferencesWithTheRequestedPrefix() {
        ExternalRefGenerator generator = new ExternalRefGenerator();
        Set<String> values = IntStream.range(0, 50)
                .mapToObj(index -> generator.generate("acct"))
                .collect(Collectors.toSet());
        assertEquals(50, values.size());
        assertTrue(values.stream().allMatch(value -> value.matches("^acct_[0-9a-f]{32}$")));
    }
}
