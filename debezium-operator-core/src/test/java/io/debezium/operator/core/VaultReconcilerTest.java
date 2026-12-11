/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.debezium.operator.api.model.DebeziumServer;
import io.debezium.operator.api.model.vault.VaultStore;
import io.fabric8.kubernetes.api.model.EnvVar;
import io.fabric8.kubernetes.api.model.ObjectMetaBuilder;
import io.fabric8.kubernetes.api.model.SecretKeySelector;
import io.fabric8.kubernetes.api.model.ServiceAccount;
import io.fabric8.kubernetes.api.model.ServiceAccountBuilder;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.javaoperatorsdk.operator.ReconcilerUtilsInternal;
import io.quarkus.kubernetes.client.runtime.internal.KubernetesClientUtils;
import io.quarkus.test.junit.QuarkusTest;

/**
 * {@code spec.vault} and {@code spec.notifications} reconciled against an API server: what the
 * Deployment, the ServiceAccount and the ConfigMap of a Debezium Server look like.
 */
@QuarkusTest
public class VaultReconcilerTest {

    public static final String DS_NAME = "test-ds-vault";
    private static final String ADOPTED_SA = "test-ds-vault-own-account";

    KubernetesClient client = KubernetesClientUtils.createClient();
    DebeziumServer debeziumServer;

    @BeforeEach
    void before() {
        debeziumServer = ReconcilerUtilsInternal.loadYaml(
                DebeziumServer.class, VaultReconcilerTest.class, "/test-samples/ds-postgres-minimal.yml");
        final var metadata = new ObjectMetaBuilder()
                .withName(DS_NAME)
                .withNamespace(client.getNamespace())
                .build();
        debeziumServer.setMetadata(metadata);
    }

    @AfterEach
    void after() {
        client.resource(debeziumServer).delete();
        await().atMost(1, TimeUnit.MINUTES).until(() -> client.resource(debeziumServer).get() == null);

        // The test API server runs no garbage collector: what the operator created for one test
        // is removed here, so that the next test starts from nothing.
        final var namespace = client.getNamespace();
        client.apps().deployments().inNamespace(namespace).withName(DS_NAME).delete();
        client.configMaps().inNamespace(namespace).withName(DS_NAME).delete();
        client.serviceAccounts().inNamespace(namespace).withName(DS_NAME + "-sa").delete();
        client.serviceAccounts().inNamespace(namespace).withName(ADOPTED_SA).delete();
        await().atMost(1, TimeUnit.MINUTES).until(() -> deployment() == null && managedServiceAccount() == null);
    }

    @Test
    void shouldChangeNothingWithoutVault() {
        client.resource(debeziumServer).create();

        await().ignoreException(NullPointerException.class).atMost(2, TimeUnit.MINUTES).untilAsserted(() -> {
            final var deployment = deployment();
            assertThat(deployment).isNotNull();

            final var pod = deployment.getSpec().getTemplate().getSpec();
            assertThat(pod.getContainers().get(0).getEnv())
                    .extracting(EnvVar::getName)
                    .noneMatch(name -> name.startsWith("DEBEZIUM_VAULT_"))
                    .doesNotContain("DEBEZIUM_SOURCE_NOTIFICATION_HTTP_AUTHORIZATION");
            assertThat(pod.getVolumes()).noneMatch(volume -> "openbao-token".equals(volume.getName()));
            assertThat(managedServiceAccount().getAutomountServiceAccountToken()).isNull();
        });
    }

    @Test
    void shouldGiveThePodATokenAndTheCoordinatesOfItsStores() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store("ecommerce", "db/ecommerce/creds/pipeline")));

        client.resource(debeziumServer).create();

        await().ignoreException(NullPointerException.class).atMost(2, TimeUnit.MINUTES).untilAsserted(() -> {
            final var deployment = deployment();
            assertThat(deployment).isNotNull();

            final var pod = deployment.getSpec().getTemplate().getSpec();
            final var container = pod.getContainers().get(0);

            assertThat(pod.getAutomountServiceAccountToken()).isFalse();
            assertThat(container.getEnv()).anyMatch(e -> "DEBEZIUM_VAULT_NAMES".equals(e.getName()) && "ecommerce".equals(e.getValue()));
            assertThat(container.getEnv()).anyMatch(e -> "DEBEZIUM_VAULT_ECOMMERCE_PATH".equals(e.getName())
                    && "db/ecommerce/creds/pipeline".equals(e.getValue()));
            assertThat(container.getEnv()).anyMatch(e -> "DEBEZIUM_VAULT_ECOMMERCE_AUTH_METHOD".equals(e.getName())
                    && "kubernetes".equals(e.getValue()));
            assertThat(container.getEnv()).anyMatch(e -> "DEBEZIUM_VAULT_ECOMMERCE_AUTH_ROLE".equals(e.getName())
                    && "pipeline".equals(e.getValue()));
            assertThat(container.getEnv()).anyMatch(e -> "DEBEZIUM_VAULT_ECOMMERCE_AUTH_TOKEN_PATH".equals(e.getName())
                    && "/debezium/external/openbao-token/token".equals(e.getValue()));

            assertThat(pod.getVolumes())
                    .filteredOn(volume -> "openbao-token".equals(volume.getName()))
                    .singleElement()
                    .satisfies(volume -> {
                        var token = volume.getProjected().getSources().get(0).getServiceAccountToken();
                        assertThat(token.getAudience()).isEqualTo("openbao");
                        assertThat(token.getExpirationSeconds()).isEqualTo(600L);
                        assertThat(token.getPath()).isEqualTo("token");
                    });
            assertThat(container.getVolumeMounts())
                    .filteredOn(mount -> "openbao-token".equals(mount.getName()))
                    .singleElement()
                    .satisfies(mount -> {
                        assertThat(mount.getMountPath()).isEqualTo("/debezium/external/openbao-token");
                        assertThat(mount.getReadOnly()).isTrue();
                    });

            // The default token, valid against the Kubernetes API, is not mounted any more.
            assertThat(managedServiceAccount().getAutomountServiceAccountToken()).isFalse();
        });
    }

    @Test
    void shouldTakeTheNotificationCredentialFromASecretAndKeepItOutOfTheConfigMap() {
        debeziumServer.getSpec().getNotifications()
                .setAuthorizationSecretKeyRef(new SecretKeySelector("authorization", "orders-notification", null));

        client.resource(debeziumServer).create();

        await().ignoreException(NullPointerException.class).atMost(2, TimeUnit.MINUTES).untilAsserted(() -> {
            final var deployment = deployment();
            assertThat(deployment).isNotNull();

            assertThat(deployment.getSpec().getTemplate().getSpec().getContainers().get(0).getEnv())
                    .filteredOn(e -> "DEBEZIUM_SOURCE_NOTIFICATION_HTTP_AUTHORIZATION".equals(e.getName()))
                    .singleElement()
                    .satisfies(variable -> {
                        assertThat(variable.getValue()).isNull();
                        assertThat(variable.getValueFrom().getSecretKeyRef().getName()).isEqualTo("orders-notification");
                        assertThat(variable.getValueFrom().getSecretKeyRef().getKey()).isEqualTo("authorization");
                    });

            final var configMap = client.configMaps().inNamespace(client.getNamespace()).withName(DS_NAME).get();
            assertThat(configMap).isNotNull();
            assertThat(configMap.getData().values())
                    .noneMatch(content -> content.contains("notification.http.authorization"))
                    .noneMatch(content -> content.contains("orders-notification"));
        });
    }

    @Test
    void shouldDeployWithAnAccountOfTheUserThatStillMountsTheDefaultToken() {
        client.resource(serviceAccount(null)).create();
        debeziumServer.getSpec().getRuntime().setServiceAccount(ADOPTED_SA);
        debeziumServer.getSpec().getVault().setEnabled(true);

        client.resource(debeziumServer).create();

        await().ignoreException(NullPointerException.class).atMost(2, TimeUnit.MINUTES).untilAsserted(() -> {
            final var deployment = deployment();
            assertThat(deployment).isNotNull();
            assertThat(deployment.getSpec().getTemplate().getSpec().getAutomountServiceAccountToken()).isFalse();
            assertThat(deployment.getSpec().getTemplate().getSpec().getVolumes())
                    .anyMatch(volume -> "openbao-token".equals(volume.getName()));
        });
        // The pod is restricted without changing the account the user brought.
        assertThat(client.serviceAccounts().inNamespace(client.getNamespace()).withName(ADOPTED_SA).get()
                .getAutomountServiceAccountToken()).isNull();
    }

    @Test
    void shouldDeployWithAnAccountOfTheUserThatDoesNotMountTheDefaultToken() {
        client.resource(serviceAccount(false)).create();
        debeziumServer.getSpec().getRuntime().setServiceAccount(ADOPTED_SA);
        debeziumServer.getSpec().getVault().setEnabled(true);

        client.resource(debeziumServer).create();

        await().ignoreException(NullPointerException.class).atMost(2, TimeUnit.MINUTES).untilAsserted(() -> {
            final var deployment = deployment();
            assertThat(deployment).isNotNull();
            assertThat(deployment.getSpec().getTemplate().getSpec().getServiceAccountName()).isEqualTo(ADOPTED_SA);
            assertThat(deployment.getSpec().getTemplate().getSpec().getVolumes())
                    .anyMatch(volume -> "openbao-token".equals(volume.getName()));
        });
        // The operator creates no account of its own next to the user's.
        assertThat(managedServiceAccount()).isNull();
    }

    private Deployment deployment() {
        return client.apps().deployments().inNamespace(client.getNamespace()).withName(DS_NAME).get();
    }

    private ServiceAccount managedServiceAccount() {
        return client.serviceAccounts().inNamespace(client.getNamespace()).withName(DS_NAME + "-sa").get();
    }

    private ServiceAccount serviceAccount(Boolean automount) {
        return new ServiceAccountBuilder()
                .withMetadata(new ObjectMetaBuilder()
                        .withName(ADOPTED_SA)
                        .withNamespace(client.getNamespace())
                        .build())
                .withAutomountServiceAccountToken(automount)
                .build();
    }

    private static VaultStore store(String name, String path) {
        var store = new VaultStore();
        store.setName(name);
        store.setAddress("http://openbao.openbao.svc.cluster.local:8200");
        store.setPath(path);
        store.setAuthRole("pipeline");
        return store;
    }
}
