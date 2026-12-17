/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.systemtests;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

public class ResourceUtils {
    private static final ObjectMapper MAPPER = YAMLMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public static <T> T readYaml(URL fileName, Class<T> c) {
        try {
            return MAPPER.readValue(fileName.openStream(), c);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
