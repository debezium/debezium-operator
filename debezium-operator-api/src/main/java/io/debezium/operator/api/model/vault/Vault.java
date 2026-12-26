/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.api.model.vault;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import io.debezium.operator.docs.annotations.Documented;
import io.sundr.builder.annotations.Buildable;

@JsonPropertyOrder({ "enabled", "projectedToken", "stores" })
@Documented
@Buildable(editableEnabled = false, builderPackage = "io.fabric8.kubernetes.api.builder", lazyCollectionInitEnabled = false)
public class Vault {

    @JsonPropertyDescription("Whether Debezium Server resolves ${vault::<store>/<key>} references in its configuration from an external secret store. "
            + "When enabled, the pod gets a service account token made for the secret store only, and the service account's default Kubernetes API token is not mounted.")
    private boolean enabled = false;

    @JsonPropertyDescription("The service account token the pod presents to the secret store.")
    private VaultProjectedToken projectedToken;

    @JsonPropertyDescription("The secret stores (vaults) this instance of Debezium Server reads its credentials from.")
    private List<VaultStore> stores;

    public Vault() {
        this.projectedToken = new VaultProjectedToken();
        this.stores = List.of();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public VaultProjectedToken getProjectedToken() {
        return projectedToken;
    }

    public void setProjectedToken(VaultProjectedToken projectedToken) {
        this.projectedToken = projectedToken;
    }

    public List<VaultStore> getStores() {
        return stores;
    }

    public void setStores(List<VaultStore> stores) {
        this.stores = stores;
    }
}
