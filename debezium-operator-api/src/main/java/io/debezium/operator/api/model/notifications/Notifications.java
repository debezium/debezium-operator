/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.api.model.notifications;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import io.debezium.operator.docs.annotations.Documented;
import io.fabric8.kubernetes.api.model.SecretKeySelector;
import io.sundr.builder.annotations.Buildable;

@JsonPropertyOrder({ "authorizationSecretKeyRef" })
@Documented
@Buildable(editableEnabled = false, builderPackage = "io.fabric8.kubernetes.api.builder", lazyCollectionInitEnabled = false)
public class Notifications {

    @JsonPropertyDescription("Key of a Secret holding the value of the Authorization header that the HTTP notification channel sends. "
            + "The value reaches the container as an environment variable and is never written to the configuration ConfigMap.")
    @Documented.Field(k8Ref = "secretkeyselector-v1-core")
    private SecretKeySelector authorizationSecretKeyRef;

    public SecretKeySelector getAuthorizationSecretKeyRef() {
        return authorizationSecretKeyRef;
    }

    public void setAuthorizationSecretKeyRef(SecretKeySelector authorizationSecretKeyRef) {
        this.authorizationSecretKeyRef = authorizationSecretKeyRef;
    }
}
