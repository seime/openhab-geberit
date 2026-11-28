/*
 * Copyright (c) 2023-2026 Contributors to the Seime Openhab Addons project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package no.seime.openhab.binding.bluetooth.geberit.internal.discovery;

import static no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothBindingConstants;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.discovery.BluetoothDiscoveryDevice;
import org.openhab.binding.bluetooth.discovery.BluetoothDiscoveryParticipant;
import org.openhab.core.common.ThreadPoolManager;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.handler.DuoFreshHandler;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * Discovers Geberit devices by manufacturer id or advertised name.
 *
 * <p>
 * Devices advertise no name, so the participant connects once per device to read its identity (series, variant,
 * unique device number and, where stored, the user-defined name) for a label that tells devices apart. It connects
 * itself rather than through {@link #requiresConnection}, because core only waits one second for a connection, which
 * Bluetooth proxies regularly exceed; such a device would end up as a generic beacon. Devices that already have a
 * Thing are not probed. See ADR-007.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@Component
public class GeberitDiscoveryParticipant implements BluetoothDiscoveryParticipant {

    static final String DEFAULT_LABEL = "Geberit DuoFresh";
    static final Duration FAILURE_RETRY_DELAY = Duration.ofMinutes(10);
    /**
     * Pauses before the retries of a failed probe. A scan connects to many devices at once and can take every
     * connection slot of the Bluetooth proxies for a while; the retries land after that rush.
     */
    static final List<Duration> PROBE_RETRY_DELAYS = List.of(Duration.ofSeconds(5), Duration.ofSeconds(10),
            Duration.ofSeconds(20));
    private static final String THREAD_POOL_NAME = "geberit-discovery";

    private final Logger logger = LoggerFactory.getLogger(GeberitDiscoveryParticipant.class);
    private final DeviceIdentityProbe probe;
    private final Clock clock;
    private final List<Duration> retryDelays;
    private final Map<String, DeviceIdentity> identities = new ConcurrentHashMap<>();
    private final Map<String, Instant> failures = new ConcurrentHashMap<>();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public GeberitDiscoveryParticipant() {
        this(new DeviceIdentityProbe(ThreadPoolManager.getPool(THREAD_POOL_NAME), DeviceIdentityProbe.DEFAULT_TIMEOUTS),
                Clock.systemUTC(), PROBE_RETRY_DELAYS);
    }

    GeberitDiscoveryParticipant(DeviceIdentityProbe probe, Clock clock, List<Duration> retryDelays) {
        this.probe = probe;
        this.clock = clock;
        this.retryDelays = retryDelays;
    }

    @Override
    public Set<ThingTypeUID> getSupportedThingTypeUIDs() {
        return Set.of(THING_TYPE_DUOFRESH);
    }

    @Override
    public @Nullable DiscoveryResult createResult(BluetoothDiscoveryDevice device) {
        ThingUID thingUID = getThingUID(device);
        if (thingUID == null) {
            return null;
        }
        String address = device.getAddress().toString();
        DeviceIdentity identity = device.getAdapter().hasHandlerForDevice(device.getAddress()) ? identities.get(address)
                : identify(device, address);
        if (identity != null && identity.getSeries() != SERIES_DUOFRESH) {
            logger.debug("{} is Geberit series {}, not a DuoFresh", address, identity.getSeries());
            return null;
        }

        Map<String, Object> properties = new HashMap<>();
        properties.put(BluetoothBindingConstants.CONFIGURATION_ADDRESS, address);
        properties.put(Thing.PROPERTY_VENDOR, NAME_PREFIX);
        if (identity != null) {
            properties.put(Thing.PROPERTY_MODEL_ID, DuoFreshHandler.modelName(identity.getVariant()));
            putIfPresent(properties, PROPERTY_NAME, identity.getName());
            putIfPresent(properties, PROPERTY_DEVICE_NUMBER, identity.getDeviceNumber());
            putIfPresent(properties, PROPERTY_UNIQUE_DEVICE_NUMBER, identity.getUniqueNumber());
        }
        return DiscoveryResultBuilder.create(thingUID).withBridge(device.getAdapter().getUID())
                .withProperties(properties).withRepresentationProperty(BluetoothBindingConstants.CONFIGURATION_ADDRESS)
                .withLabel(label(identity, address)).build();
    }

    @Override
    public @Nullable ThingUID getThingUID(BluetoothDiscoveryDevice device) {
        String name = device.getName();
        Integer manufacturerId = device.getManufacturerId();
        if (!isGeberitDevice(name, manufacturerId)) {
            logger.trace("Not a Geberit device: {} name '{}' manufacturer {}", device.getAddress(), name,
                    manufacturerId);
            return null;
        }
        return new ThingUID(THING_TYPE_DUOFRESH, device.getAdapter().getUID(),
                device.getAddress().toString().toLowerCase(Locale.ROOT).replace(":", ""));
    }

    /**
     * Returns the cached identity, or probes the device. Probes of the same address never run in parallel, and a
     * failed probe is retried after each of the
     * {@link #PROBE_RETRY_DELAYS} and then not repeated before {@link #FAILURE_RETRY_DELAY}.
     */
    private @Nullable DeviceIdentity identify(BluetoothDevice device, String address) {
        Object lock = Objects.requireNonNull(locks.computeIfAbsent(address, a -> new Object()));
        synchronized (lock) {
            DeviceIdentity cached = identities.get(address);
            if (cached != null) {
                return cached;
            }
            Instant failedAt = failures.get(address);
            if (failedAt != null && clock.instant().isBefore(failedAt.plus(FAILURE_RETRY_DELAY))) {
                return null;
            }
            try {
                DeviceIdentity identity = probeWithRetries(device, address);
                if (identity != null) {
                    identities.put(address, identity);
                    failures.remove(address);
                    return identity;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            failures.put(address, clock.instant());
            return null;
        }
    }

    private @Nullable DeviceIdentity probeWithRetries(BluetoothDevice device, String address)
            throws InterruptedException {
        for (int attempt = 0;; attempt++) {
            try {
                return probe.probe(device);
            } catch (GeberitProtocolException | RuntimeException e) {
                if (attempt >= retryDelays.size()) {
                    logger.debug("Reading identity of {} failed: {}", address, e.getMessage());
                    return null;
                }
                Duration delay = retryDelays.get(attempt);
                logger.debug("Reading identity of {} failed: {}; retrying in {} s", address, e.getMessage(),
                        delay.toSeconds());
                Thread.sleep(delay.toMillis());
            }
        }
    }

    /**
     * Builds the inbox label: the user-defined name or the model, followed by the unique device number; the end of
     * the MAC address when the identity is unknown.
     *
     * @param identity the identity, or {@code null} if it could not be read
     * @param address the MAC address
     * @return the label
     */
    static String label(@Nullable DeviceIdentity identity, String address) {
        if (identity == null) {
            return DEFAULT_LABEL + " (" + macSuffix(address) + ")";
        }
        String name = identity.getName();
        String base = name != null ? name : NAME_PREFIX + " " + DuoFreshHandler.modelName(identity.getVariant());
        String unique = identity.getUniqueNumber();
        return unique != null ? base + " " + unique : base + " (" + macSuffix(address) + ")";
    }

    private static String macSuffix(String address) {
        return address.length() > 5 ? address.substring(address.length() - 5) : address;
    }

    private static void putIfPresent(Map<String, Object> properties, String key, @Nullable String value) {
        if (value != null) {
            properties.put(key, value);
        }
    }

    /**
     * Decides whether advertisement data belongs to a Geberit device.
     *
     * @param name advertised name
     * @param manufacturerId advertised manufacturer id
     * @return true for Geberit devices
     */
    static boolean isGeberitDevice(@Nullable String name, @Nullable Integer manufacturerId) {
        if (manufacturerId != null && manufacturerId == GEBERIT_MANUFACTURER_ID) {
            // the company id is unique to Geberit; DuoFresh modules advertise neither a name nor (through every
            // bridge) the data channel service, so the series is verified after connecting
            return true;
        }
        return name != null && name.startsWith(NAME_PREFIX);
    }
}
