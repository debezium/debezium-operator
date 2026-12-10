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
import io.fabric8.generator.annotation.Pattern;
import io.sundr.builder.annotations.Buildable;

@JsonPropertyOrder({ "name", "address", "path", "authRole", "authMount" })
@Documented
@Buildable(editableEnabled = false, builderPackage = "io.fabric8.kubernetes.api.builder", lazyCollectionInitEnabled = false)
public class VaultStore {

    public static final String NAME_PATTERN = "[a-z0-9]([a-z0-9-]*[a-z0-9])?";

    @JsonProperty(required = true)
    @JsonPropertyDescription("Name of the vault, as used in ${vault::<name>/<key>} references: lower-case letters, digits and dashes, starting and ending with a letter or a digit.")
    @Pattern("^" + NAME_PATTERN + "$")
    private String name;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Address of the secret store, for example http://openbao.openbao.svc.cluster.local:8200.")
    private String address;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path of the secret in the store, for example db/ecommerce/creds/pipeline.")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Role of the secret store's Kubernetes authentication this instance logs in with.")
    private String authRole;

    @JsonPropertyDescription("Where the secret store mounts the Kubernetes authentication of this cluster: the login goes to auth/<authMount>/login. "
            + "A store that serves several clusters has one mount per cluster.")
    @Documented.Field(defaultValue = "kubernetes")
    private String authMount;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getAuthRole() {
        return authRole;
    }

    public void setAuthRole(String authRole) {
        this.authRole = authRole;
    }

    public String getAuthMount() {
        return authMount;
    }

    public void setAuthMount(String authMount) {
        this.authMount = authMount;
    }
}
