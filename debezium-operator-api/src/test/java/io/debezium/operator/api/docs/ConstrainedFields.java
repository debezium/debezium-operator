/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.api.docs;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.debezium.operator.docs.annotations.Documented;
import io.fabric8.generator.annotation.Min;
import io.fabric8.generator.annotation.Pattern;

/**
 * A documented type whose fields carry constraints for the custom resource definition. It is
 * compiled with the tests only, so the documentation processor writes a reference for it.
 */
@Documented
public class ConstrainedFields {

    @JsonPropertyDescription("A number with a lower bound.")
    @Min(600)
    private long seconds;

    @JsonPropertyDescription("A text with a pattern.")
    @Pattern("^[a-z]+$")
    private String name;

    public long getSeconds() {
        return seconds;
    }

    public String getName() {
        return name;
    }
}
