/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.core.dependent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.debezium.operator.api.model.DebeziumServer;
import io.debezium.operator.api.model.vault.Vault;
import io.debezium.operator.api.model.vault.VaultStore;
import io.fabric8.kubernetes.api.model.EnvVar;
import io.fabric8.kubernetes.api.model.ObjectMetaBuilder;
import io.fabric8.kubernetes.api.model.SecretKeySelector;
import io.fabric8.kubernetes.api.model.VolumeBuilder;
import io.fabric8.kubernetes.client.utils.Serialization;
import io.javaoperatorsdk.operator.ReconcilerUtilsInternal;

/**
 * What {@code spec.vault} and {@code spec.notifications} become on the pod, without a cluster.
 */
public class VaultSupportTest {

    private static final String ADDRESS = "http://openbao.openbao.svc.cluster.local:8200";

    private DebeziumServer debeziumServer;

    @BeforeEach
    void before() {
        debeziumServer = ReconcilerUtilsInternal.loadYaml(
                DebeziumServer.class, VaultSupportTest.class, "/test-samples/ds-postgres-minimal.yml");
        debeziumServer.setMetadata(new ObjectMetaBuilder()
                .withName("test-ds")
                .withNamespace("debezium")
                .build());
    }

    @Test
    void shouldAddNothingWhenVaultIsNotEnabled() {
        debeziumServer.getSpec().getVault().setStores(List.of(store("ecommerce", "db/ecommerce/creds/pipeline")));

        assertThat(VaultSupport.isEnabled(debeziumServer)).isFalse();
        assertThat(VaultSupport.tokenVolume(debeziumServer)).isEmpty();
        assertThat(VaultSupport.tokenVolumeMount(debeziumServer)).isEmpty();
        assertThat(VaultSupport.variables(debeziumServer)).isEmpty();
        assertThat(VaultSupport.notificationVariable(debeziumServer)).isEmpty();
    }

    @Test
    void shouldProjectATokenForTheDefaultAudience() {
        debeziumServer.getSpec().getVault().setEnabled(true);

        var volume = VaultSupport.tokenVolume(debeziumServer).orElseThrow();
        var token = volume.getProjected().getSources().get(0).getServiceAccountToken();

        assertThat(volume.getName()).isEqualTo("openbao-token");
        assertThat(volume.getProjected().getSources()).hasSize(1);
        assertThat(token.getAudience()).isEqualTo("openbao");
        assertThat(token.getExpirationSeconds()).isEqualTo(600L);
        assertThat(token.getPath()).isEqualTo("token");
    }

    @Test
    void shouldProjectATokenForACustomAudienceAndLifetime() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.getProjectedToken().setAudience("vault");
        vault.getProjectedToken().setExpirationSeconds(3600);

        var token = VaultSupport.tokenVolume(debeziumServer).orElseThrow()
                .getProjected().getSources().get(0).getServiceAccountToken();

        assertThat(token.getAudience()).isEqualTo("vault");
        assertThat(token.getExpirationSeconds()).isEqualTo(3600L);
    }

    @Test
    void shouldMountTheTokenReadOnlyWhereDebeziumServerExpectsIt() {
        debeziumServer.getSpec().getVault().setEnabled(true);

        var mount = VaultSupport.tokenVolumeMount(debeziumServer).orElseThrow();

        assertThat(mount.getName()).isEqualTo("openbao-token");
        assertThat(mount.getMountPath()).isEqualTo("/debezium/external/openbao-token");
        assertThat(mount.getReadOnly()).isTrue();
        assertThat(VaultSupport.TOKEN_PATH).isEqualTo("/debezium/external/openbao-token/token");
    }

    @Test
    void shouldDescribeEachStoreToDebeziumServer() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(
                store("ecommerce", "db/ecommerce/creds/pipeline"),
                store("kafka", "secret/data/kafka")));

        assertThat(VaultSupport.variables(debeziumServer))
                .extracting(EnvVar::getName, EnvVar::getValue)
                .containsExactly(
                        tuple("DEBEZIUM_VAULT_NAMES", "ecommerce,kafka"),
                        tuple("DEBEZIUM_VAULT_ECOMMERCE_ADDRESS", ADDRESS),
                        tuple("DEBEZIUM_VAULT_ECOMMERCE_PATH", "db/ecommerce/creds/pipeline"),
                        tuple("DEBEZIUM_VAULT_ECOMMERCE_AUTH_METHOD", "kubernetes"),
                        tuple("DEBEZIUM_VAULT_ECOMMERCE_AUTH_ROLE", "pipeline"),
                        tuple("DEBEZIUM_VAULT_ECOMMERCE_AUTH_TOKEN_PATH", "/debezium/external/openbao-token/token"),
                        tuple("DEBEZIUM_VAULT_KAFKA_ADDRESS", ADDRESS),
                        tuple("DEBEZIUM_VAULT_KAFKA_PATH", "secret/data/kafka"),
                        tuple("DEBEZIUM_VAULT_KAFKA_AUTH_METHOD", "kubernetes"),
                        tuple("DEBEZIUM_VAULT_KAFKA_AUTH_ROLE", "pipeline"),
                        tuple("DEBEZIUM_VAULT_KAFKA_AUTH_TOKEN_PATH", "/debezium/external/openbao-token/token"));
    }

    /**
     * A secret store that serves several clusters mounts the Kubernetes authentication of each
     * under its own name. Without a mount, no variable is set and Debezium Server uses its default.
     */
    @Test
    void shouldNameTheLoginMountOnlyWhenTheStoreGivesOne() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        var ecommerce = store("ecommerce", "db/ecommerce/creds/pipeline");
        ecommerce.setAuthMount("kubernetes-ocp1");
        vault.setStores(List.of(ecommerce, store("kafka", "secret/data/kafka")));

        assertThat(VaultSupport.variables(debeziumServer))
                .extracting(EnvVar::getName, EnvVar::getValue)
                .contains(tuple("DEBEZIUM_VAULT_ECOMMERCE_AUTH_MOUNT", "kubernetes-ocp1"))
                .noneMatch(variable -> "DEBEZIUM_VAULT_KAFKA_AUTH_MOUNT".equals(variable.toList().get(0)));
    }

    @Test
    void shouldWriteAStoreNameWithADashAsAVariableName() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store("prod-postgres", "db/prod/creds/pipeline")));

        assertThat(VaultSupport.variables(debeziumServer))
                .extracting(EnvVar::getName, EnvVar::getValue)
                .contains(
                        tuple("DEBEZIUM_VAULT_NAMES", "prod-postgres"),
                        tuple("DEBEZIUM_VAULT_PROD_POSTGRES_PATH", "db/prod/creds/pipeline"));
    }

    @Test
    void shouldRefuseStoreNamesThatProduceTheSameVariable() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store("a", "db/a"), store("a-auth-token", "db/other")));

        assertThatThrownBy(() -> VaultSupport.variables(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DEBEZIUM_VAULT_A_AUTH_TOKEN_PATH")
                .hasMessageContaining("duplicate environment variable");
    }

    @Test
    void shouldRefuseAStoreListedTwice() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store("ecommerce", "db/a"), store("ecommerce", "db/b")));

        assertThatThrownBy(() -> VaultSupport.variables(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'ecommerce'")
                .hasMessageContaining("twice");
    }

    /**
     * A comma in a name would give Debezium Server two vaults where the resource has one; a dot
     * or a capital would not survive the trip through an environment variable.
     */
    @ParameterizedTest
    @ValueSource(strings = { "a,b", "prod db", "prod/db", "prod.db", "prod_db", "Prod", "-prod", "prod-" })
    void shouldRefuseAStoreNameThatIsNotLowerCaseLettersDigitsAndDashes(String name) {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store(name, "db/ecommerce/creds/pipeline")));

        assertThatThrownBy(() -> VaultSupport.variables(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'" + name + "'")
                .hasMessageContaining("not a valid name");
    }

    @Test
    void shouldRefuseATokenThatLivesLessThanKubernetesAccepts() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);

        vault.getProjectedToken().setExpirationSeconds(599);
        assertThatThrownBy(() -> VaultSupport.tokenVolume(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expirationSeconds")
                .hasMessageContaining("600");

        vault.getProjectedToken().setExpirationSeconds(600);
        assertThat(VaultSupport.tokenVolume(debeziumServer)).isPresent();
    }

    /**
     * Kubernetes refuses a projected token without an audience. The resource is refused first,
     * with the name of the field, instead of a Deployment whose pods are never created.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", " ", "\t" })
    void shouldRefuseATokenWithoutAnAudience(String audience) {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.getProjectedToken().setAudience(audience);

        assertThatThrownBy(() -> VaultSupport.tokenVolume(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("spec.vault.projectedToken.audience");
    }

    @Test
    void shouldUseTheDefaultAudienceWhenTheResourceDoesNotNameOne() {
        var vault = Serialization.unmarshal("""
                enabled: true
                projectedToken:
                  expirationSeconds: 900
                """, Vault.class);
        debeziumServer.getSpec().setVault(vault);

        var token = VaultSupport.tokenVolume(debeziumServer).orElseThrow()
                .getProjected().getSources().get(0).getServiceAccountToken();

        assertThat(token.getAudience()).isEqualTo("openbao");
        assertThat(token.getExpirationSeconds()).isEqualTo(900L);
    }

    /**
     * The token volume has a fixed name. A volume of the user's with that name is not replaced
     * in silence: the resource is refused, with the name.
     */
    @Test
    void shouldRefuseAnExternalVolumeWithTheNameOfTheTokenVolume() {
        debeziumServer.getSpec().getVault().setEnabled(true);
        debeziumServer.getSpec().getRuntime().getStorage().setExternal(List.of(
                new VolumeBuilder().withName("openbao-token").withNewEmptyDir().endEmptyDir().build()));

        assertThatThrownBy(() -> VaultSupport.tokenVolume(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'openbao-token'")
                .hasMessageContaining("spec.runtime.storage.external");
    }

    @Test
    void shouldLeaveAnExternalVolumeOfThatNameAloneWhenVaultIsNotEnabled() {
        debeziumServer.getSpec().getRuntime().getStorage().setExternal(List.of(
                new VolumeBuilder().withName("openbao-token").withNewEmptyDir().endEmptyDir().build()));

        assertThat(VaultSupport.tokenVolume(debeziumServer)).isEmpty();
    }

    @Test
    void shouldRefuseAnIncompleteStore() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);

        var withoutPath = store("ecommerce", null);
        vault.setStores(List.of(withoutPath));
        assertThatThrownBy(() -> VaultSupport.variables(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'ecommerce'")
                .hasMessageContaining("path");

        var withoutName = store(null, "db/ecommerce/creds/pipeline");
        vault.setStores(List.of(withoutName));
        assertThatThrownBy(() -> VaultSupport.variables(debeziumServer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no name");
    }

    @Test
    void shouldSetNoVariableForAnEnabledVaultWithoutStores() {
        debeziumServer.getSpec().getVault().setEnabled(true);

        assertThat(VaultSupport.variables(debeziumServer)).isEmpty();
    }

    /**
     * The notification credential does not depend on the vault being enabled.
     */
    @Test
    void shouldTakeTheNotificationCredentialFromItsSecret() {
        debeziumServer.getSpec().getNotifications()
                .setAuthorizationSecretKeyRef(new SecretKeySelector("authorization", "orders-notification", null));

        var variable = VaultSupport.notificationVariable(debeziumServer).orElseThrow();

        assertThat(variable.getName()).isEqualTo("DEBEZIUM_SOURCE_NOTIFICATION_HTTP_AUTHORIZATION");
        assertThat(variable.getValue()).isNull();
        assertThat(variable.getValueFrom().getSecretKeyRef().getName()).isEqualTo("orders-notification");
        assertThat(variable.getValueFrom().getSecretKeyRef().getKey()).isEqualTo("authorization");
    }

    /**
     * Neither block is part of the configuration file the operator generates.
     */
    @Test
    void shouldKeepVaultAndNotificationsOutOfTheGeneratedConfiguration() {
        var vault = debeziumServer.getSpec().getVault();
        vault.setEnabled(true);
        vault.setStores(List.of(store("ecommerce", "db/ecommerce/creds/pipeline")));
        debeziumServer.getSpec().getNotifications()
                .setAuthorizationSecretKeyRef(new SecretKeySelector("authorization", "orders-notification", null));

        var configuration = debeziumServer.asConfiguration().getAsString();

        assertThat(configuration)
                .doesNotContain("vault")
                .doesNotContain("notification")
                .doesNotContain("orders-notification");
    }

    private static VaultStore store(String name, String path) {
        var store = new VaultStore();
        store.setName(name);
        store.setAddress(ADDRESS);
        store.setPath(path);
        store.setAuthRole("pipeline");
        return store;
    }
}
