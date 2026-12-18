/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.api.model.vault;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import io.debezium.operator.docs.annotations.Documented;
import io.fabric8.generator.annotation.Min;
import io.fabric8.generator.annotation.Pattern;
import io.sundr.builder.annotations.Buildable;

@JsonPropertyOrder({ "audience", "expirationSeconds" })
@Documented
@Buildable(editableEnabled = false, builderPackage = "io.fabric8.kubernetes.api.builder", lazyCollectionInitEnabled = false)
public class VaultProjectedToken {

    public static final String DEFAULT_AUDIENCE = "openbao";
    public static final long DEFAULT_EXPIRATION_SECONDS = 600;
    /** Kubernetes refuses a projected service account token that lives less than ten minutes. */
    public static final long MIN_EXPIRATION_SECONDS = 600;
    /** At least one character that is not white space. Kubernetes refuses a token without an audience. */
    public static final String NOT_BLANK = "\\S";

    @JsonProperty(defaultValue = DEFAULT_AUDIENCE)
    @JsonPropertyDescription("Audience of the token. The secret store's Kubernetes authentication role must be bound to the same audience.")
    @Pattern(NOT_BLANK)
    private String audience = DEFAULT_AUDIENCE;

    @JsonProperty(defaultValue = "600")
    @JsonPropertyDescription("Lifetime of the token in seconds. Kubernetes replaces the token before it expires and accepts no less than 600.")
    @Min(MIN_EXPIRATION_SECONDS)
    private long expirationSeconds = DEFAULT_EXPIRATION_SECONDS;

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    public void setExpirationSeconds(long expirationSeconds) {
        this.expirationSeconds = expirationSeconds;
    }
}
