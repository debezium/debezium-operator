/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.core.dependent;

import java.util.Objects;

import io.debezium.operator.api.model.DebeziumServer;
import io.fabric8.kubernetes.api.model.ObjectMetaBuilder;
import io.fabric8.kubernetes.api.model.ServiceAccount;
import io.fabric8.kubernetes.api.model.ServiceAccountBuilder;
import io.javaoperatorsdk.operator.api.reconciler.Context;
import io.javaoperatorsdk.operator.processing.dependent.kubernetes.CRUDKubernetesDependentResource;

public class ServiceAccountDependent
        extends CRUDKubernetesDependentResource<ServiceAccount, DebeziumServer> {

    private static final String MANAGED_SA_NAME_TEMPLATE = "%s-sa";

    public ServiceAccountDependent() {
        super(ServiceAccount.class);
    }

    @Override
    protected ServiceAccount desired(DebeziumServer primary, Context<DebeziumServer> context) {
        var saName = managedServiceAccountNameFor(primary);

        var serviceAccount = new ServiceAccountBuilder()
                .withMetadata(new ObjectMetaBuilder()
                        .withName(saName)
                        .withNamespace(primary.getMetadata().getNamespace())
                        .build());

        // With vault integration the pod proves who it is with a token made for the secret store.
        // The default token, which is valid against the Kubernetes API, is then not mounted.
        if (VaultSupport.isEnabled(primary)) {
            serviceAccount.withAutomountServiceAccountToken(false);
        }

        return serviceAccount.build();
    }

    private static String managedServiceAccountNameFor(DebeziumServer primary) {
        var name = primary.getMetadata().getName();
        return MANAGED_SA_NAME_TEMPLATE.formatted(name);
    }

    public static String serviceAccountNameFor(DebeziumServer primary) {
        var runtime = primary.getSpec().getRuntime();
        var saName = runtime.getServiceAccount();
        var managedSaName = managedServiceAccountNameFor(primary);

        return Objects.requireNonNullElse(saName, managedSaName);
    }
}
