/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.debezium.operator.api.model.DebeziumServer;

public class ServerImageProviderTest {
    DebeziumServer debeziumServer = new DebeziumServer();
    ServerImageProvider serverImageProvider = new ServerImageProvider();

    @BeforeEach
    void setUp() {
        serverImageProvider.defaultImageName = "quay.io/debezium/server";
        serverImageProvider.defaultExplicitImageTag = Optional.empty();
        serverImageProvider.applicationVersion = "2.5.0-final";
    }

    @Test
    void shouldReturnImageTag() {
        debeziumServer.getSpec().setVersion("latest");

        assertThat(serverImageProvider.getImageTag(debeziumServer)).isEqualTo("latest");
    }

    @Test
    void shouldReturnDefaultTag() {
        serverImageProvider.defaultExplicitImageTag = Optional.of("custom");

        assertThat(serverImageProvider.getImageTag(debeziumServer)).isEqualTo("custom");
    }

    @Test
    void shouldReturnTagFromApplicationVersion() {
        assertThat(serverImageProvider.getImageTag(debeziumServer)).isEqualTo("2.5.0.Final");
    }

    @ParameterizedTest
    @CsvSource({
            "3.8.0-alpha1, 3.8.0.Alpha1",
            "3.8.0-beta1, 3.8.0.Beta1",
            "3.8.0-cr1, 3.8.0.CR1",
            "3.8.0-final, 3.8.0.Final"
    })
    void shouldReturnTagForReleaseQualifier(String applicationVersion, String expectedTag) {
        serverImageProvider.applicationVersion = applicationVersion;

        assertThat(serverImageProvider.getImageTag(debeziumServer)).isEqualTo(expectedTag);
    }

    @Test
    void shouldReturnNightlyTagFromApplicationVersion() {
        serverImageProvider.applicationVersion = "2.5.0-nightly";
        assertThat(serverImageProvider.getImageTag(debeziumServer)).isEqualTo("nightly");
    }
}
