/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.operator.core.dependent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.debezium.operator.api.model.DebeziumServer;
import io.debezium.operator.api.model.vault.VaultProjectedToken;
import io.debezium.operator.api.model.vault.VaultStore;
import io.fabric8.kubernetes.api.model.EnvVar;
import io.fabric8.kubernetes.api.model.EnvVarBuilder;
import io.fabric8.kubernetes.api.model.Volume;
import io.fabric8.kubernetes.api.model.VolumeBuilder;
import io.fabric8.kubernetes.api.model.VolumeMount;
import io.fabric8.kubernetes.api.model.VolumeMountBuilder;

/**
 * What {@code spec.vault} and {@code spec.notifications} of a {@link DebeziumServer} turn into on
 * its pod: a service account token for the secret store, the {@code DEBEZIUM_VAULT_*} variables
 * Debezium Server reads its vaults from, and the notification credential taken from a Secret.
 * No credential is read or copied by the operator.
 */
public final class VaultSupport {

    /** The volume of the token, and with {@link DeploymentDependent#EXTERNAL_VOLUME_PATH} where it is mounted. */
    public static final String TOKEN_VOLUME_NAME = "openbao-token";
    public static final String TOKEN_FILE = "token";
    public static final String TOKEN_PATH = DeploymentDependent.EXTERNAL_VOLUME_PATH.formatted(TOKEN_VOLUME_NAME) + "/" + TOKEN_FILE;
    public static final String AUTH_METHOD_KUBERNETES = "kubernetes";
    public static final String NAMES_VARIABLE = "DEBEZIUM_VAULT_NAMES";
    public static final String NOTIFICATION_AUTHORIZATION_VARIABLE = "DEBEZIUM_SOURCE_NOTIFICATION_HTTP_AUTHORIZATION";

    private static final String VARIABLE_FORMAT = "DEBEZIUM_VAULT_%s_%s";
    private static final Pattern STORE_NAME = Pattern.compile(VaultStore.NAME_PATTERN);

    private VaultSupport() {
    }

    public static boolean isEnabled(DebeziumServer primary) {
        var vault = primary.getSpec().getVault();
        return vault != null && vault.isEnabled();
    }

    /**
     * A token for the audience of the secret store only, which the kubelet replaces before it
     * expires. It is of no use against the Kubernetes API.
     *
     * @throws IllegalArgumentException when the token has no audience, lives less than Kubernetes
     *             accepts, or a volume of the resource already has the name of the token volume
     */
    public static Optional<Volume> tokenVolume(DebeziumServer primary) {
        if (!isEnabled(primary)) {
            return Optional.empty();
        }
        requireFreeVolumeName(primary);
        var token = primary.getSpec().getVault().getProjectedToken();
        if (token == null) {
            token = new VaultProjectedToken();
        }
        if (token.getAudience() == null || token.getAudience().isBlank()) {
            throw new IllegalArgumentException("spec.vault.projectedToken.audience is empty: leave it out for the default ("
                    + VaultProjectedToken.DEFAULT_AUDIENCE + ") or name the audience the secret store expects");
        }
        if (token.getExpirationSeconds() < VaultProjectedToken.MIN_EXPIRATION_SECONDS) {
            throw new IllegalArgumentException("spec.vault.projectedToken.expirationSeconds is " + token.getExpirationSeconds()
                    + ": Kubernetes accepts no less than " + VaultProjectedToken.MIN_EXPIRATION_SECONDS);
        }

        return Optional.of(new VolumeBuilder()
                .withName(TOKEN_VOLUME_NAME)
                .withNewProjected()
                .addNewSource()
                .withNewServiceAccountToken()
                .withAudience(token.getAudience())
                .withExpirationSeconds(token.getExpirationSeconds())
                .withPath(TOKEN_FILE)
                .endServiceAccountToken()
                .endSource()
                .endProjected()
                .build());
    }

    public static Optional<VolumeMount> tokenVolumeMount(DebeziumServer primary) {
        if (!isEnabled(primary)) {
            return Optional.empty();
        }
        return Optional.of(new VolumeMountBuilder()
                .withName(TOKEN_VOLUME_NAME)
                .withMountPath(DeploymentDependent.EXTERNAL_VOLUME_PATH.formatted(TOKEN_VOLUME_NAME))
                .withReadOnly(true)
                .build());
    }

    /**
     * The names of the stores and, for each, where it is and how to log in to it. The method is
     * always Kubernetes and the token is always the one mounted by {@link #tokenVolume}: a custom
     * resource does not have to repeat either.
     *
     * @throws IllegalArgumentException when a store is incomplete, has a name that is not allowed,
     *             or is listed twice
     */
    public static List<EnvVar> variables(DebeziumServer primary) {
        if (!isEnabled(primary)) {
            return List.of();
        }
        List<VaultStore> stores = primary.getSpec().getVault().getStores();
        if (stores == null || stores.isEmpty()) {
            return List.of();
        }

        List<EnvVar> allVariables = new ArrayList<>();
        allVariables.add(variable(NAMES_VARIABLE, stores.stream().map(VaultStore::getName).collect(Collectors.joining(","))));

        Set<String> seenStoreNames = new HashSet<>();
        Set<String> usedVariableNames = new HashSet<>();
        for (VaultStore store : stores) {
            requireComplete(store);
            if (!seenStoreNames.add(store.getName())) {
                throw new IllegalArgumentException("The vault store '" + store.getName() + "' is listed twice");
            }
            List<EnvVar> storeVariables = variablesForStore(store);
            // "a" and "a-auth-token" both give DEBEZIUM_VAULT_A_AUTH_TOKEN_PATH
            for (EnvVar variable : storeVariables) {
                if (!usedVariableNames.add(variable.getName())) {
                    throw new IllegalArgumentException("The vault store '" + store.getName()
                            + "' produces the duplicate environment variable '" + variable.getName()
                            + "'. Use store names that produce unique variables");
                }
            }
            allVariables.addAll(storeVariables);
        }
        return allVariables;
    }

    /** Where one store is and how to log in to it, as the variables Debezium Server reads. */
    private static List<EnvVar> variablesForStore(VaultStore store) {
        String key = variableKey(store.getName());
        List<EnvVar> storeVariables = new ArrayList<>();
        storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "ADDRESS"), store.getAddress()));
        storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "PATH"), store.getPath()));
        storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "AUTH_METHOD"), AUTH_METHOD_KUBERNETES));
        // Left out when not given: Debezium Server then logs in at auth/kubernetes/login.
        if (!isBlank(store.getAuthMount())) {
            storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "AUTH_MOUNT"), store.getAuthMount()));
        }
        storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "AUTH_ROLE"), store.getAuthRole()));
        storeVariables.add(variable(VARIABLE_FORMAT.formatted(key, "AUTH_TOKEN_PATH"), TOKEN_PATH));
        return storeVariables;
    }

    /**
     * The Authorization header of the HTTP notification channel, taken by the kubelet from a
     * Secret. Debezium Server reads the variable as
     * {@code debezium.source.notification.http.authorization}.
     */
    public static Optional<EnvVar> notificationVariable(DebeziumServer primary) {
        var notifications = primary.getSpec().getNotifications();
        if (notifications == null || notifications.getAuthorizationSecretKeyRef() == null) {
            return Optional.empty();
        }
        return Optional.of(new EnvVarBuilder()
                .withName(NOTIFICATION_AUTHORIZATION_VARIABLE)
                .withNewValueFrom()
                .withSecretKeyRef(notifications.getAuthorizationSecretKeyRef())
                .endValueFrom()
                .build());
    }

    /**
     * The volume of the token has a fixed name. A volume of the same name among the external
     * volumes of the resource would be mounted at the same place: it is refused, never replaced.
     */
    private static void requireFreeVolumeName(DebeziumServer primary) {
        var runtime = primary.getSpec().getRuntime();
        if (runtime == null || runtime.getStorage() == null) {
            return;
        }

        var external = runtime.getStorage().getExternal();
        if (external == null) {
            return;
        }

        var tokenVolumeNameInUse = external.stream()
                .anyMatch(volume -> TOKEN_VOLUME_NAME.equals(volume.getName()));
        if (tokenVolumeNameInUse) {
            throw new IllegalArgumentException("spec.runtime.storage.external has a volume named '" + TOKEN_VOLUME_NAME
                    + "', the name of the token volume when spec.vault is enabled: give it another name");
        }
    }

    /**
     * The custom resource definition does not mark fields as required, so an incomplete store is
     * caught here, with its name, before a pod is created that could not start. The name is
     * checked here too, for a resource that was accepted before the definition had the rule: a
     * comma or a slash in a name would give Debezium Server another list of vaults than this one.
     */
    private static void requireComplete(VaultStore store) {
        if (isBlank(store.getName())) {
            throw new IllegalArgumentException("A vault store has no name");
        }
        if (!STORE_NAME.matcher(store.getName()).matches()) {
            throw new IllegalArgumentException("'" + store.getName() + "' is not a valid name for a vault store: use lower-case "
                    + "letters, digits and dashes, starting and ending with a letter or a digit");
        }
        if (isBlank(store.getAddress()) || isBlank(store.getPath()) || isBlank(store.getAuthRole())) {
            throw new IllegalArgumentException("The vault store '" + store.getName() + "' needs an address, a path and an authRole");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * The part of a variable name that stands for a store: Debezium Server reads
     * {@code debezium.vault.<name>.address} from {@code DEBEZIUM_VAULT_<NAME>_ADDRESS}, with every
     * character that is not a letter or a digit as an underscore.
     */
    static String variableKey(String storeName) {
        return storeName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "_");
    }

    private static EnvVar variable(String name, String value) {
        return new EnvVar(name, value, null);
    }
}
