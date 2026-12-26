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
 * Reads the schema reference that the documentation processor writes when this module is
 * compiled.
 */
public class ReferenceDocumentationTest {

    private static final Path REFERENCE = Path.of("target", "generated-sources", "annotations", "docs", "reference.adoc");

    static List<String> rows;

    @BeforeAll
    static void readReference() throws IOException {
        rows = Files.readAllLines(REFERENCE).stream()
                .filter(line -> line.startsWith("| [["))
                .toList();
    }

    /**
     * A field with a constraint for the custom resource definition ({@code @Min},
     * {@code @Pattern}) is documented with its type, not with the text of the annotation.
     */
    @Test
    void shouldDocumentTheTypeOfAConstrainedFieldWithoutItsAnnotations() {
        assertThat(type("debezium-operator-schema-reference-vaultprojectedtoken-expirationseconds")).isEqualTo("long");
        assertThat(type("debezium-operator-schema-reference-vaultprojectedtoken-audience")).isEqualTo("String");
        assertThat(type("debezium-operator-schema-reference-vaultstore-name")).isEqualTo("String");
    }

    @Test
    void shouldNotDocumentAnyTypeWithAnAnnotation() {
        assertThat(rows).isNotEmpty();
        assertThat(rows).allSatisfy(row -> assertThat(row.split(" \\| ")[1]).doesNotContain("(", ")", "@"));
    }

    private static String type(String anchor) {
        return rows.stream()
                .filter(row -> row.startsWith("| [[" + anchor + "]]"))
                .map(row -> row.split(" \\| ")[1])
                .findFirst()
                .orElseThrow(() -> new AssertionError("No row for " + anchor + " in " + REFERENCE));
    }
}
