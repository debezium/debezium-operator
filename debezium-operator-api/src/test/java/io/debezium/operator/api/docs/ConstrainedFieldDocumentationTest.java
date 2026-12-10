/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.api.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Reads the schema reference that the documentation processor writes for {@link ConstrainedFields}
 * when the tests of this module are compiled.
 */
public class ConstrainedFieldDocumentationTest {

    private static final Path REFERENCE = Path.of("target", "generated-test-sources", "test-annotations", "docs", "reference.adoc");
    private static final String ANCHOR = "debezium-operator-schema-reference-constrainedfields-";

    static List<String> rows;

    @BeforeAll
    static void readReference() throws IOException {
        rows = Files.readAllLines(REFERENCE).stream()
                .filter(line -> line.startsWith("| [[" + ANCHOR))
                .toList();
    }

    @Test
    void shouldDocumentAPrimitiveWithAMinimumAsItsType() {
        assertThat(type("seconds")).isEqualTo("long");
    }

    @Test
    void shouldDocumentAStringWithAPatternAsItsType() {
        assertThat(type("name")).isEqualTo("String");
    }

    private static String type(String field) {
        return rows.stream()
                .filter(row -> row.startsWith("| [[" + ANCHOR + field + "]]"))
                .map(row -> row.split(" \\| ")[1])
                .findFirst()
                .orElseThrow(() -> new AssertionError("No row for " + field + " in " + REFERENCE));
    }
}
