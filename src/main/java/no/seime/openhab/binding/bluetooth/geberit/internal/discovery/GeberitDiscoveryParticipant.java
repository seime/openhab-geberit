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

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothBindingConstants;
import org.openhab.binding.bluetooth.discovery.BluetoothDiscoveryDevice;
import org.openhab.binding.bluetooth.discovery.BluetoothDiscoveryParticipant;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Discovers Geberit devices by manufacturer id or advertised name. The device series is
 * verified after connecting.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@Component
public class GeberitDiscoveryParticipant implements BluetoothDiscoveryParticipant {

    private static final String DEFAULT_LABEL = "Geberit DuoFresh";

    private final Logger logger = LoggerFactory.getLogger(GeberitDiscoveryParticipant.class);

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
        String name = device.getName();
        return DiscoveryResultBuilder.create(thingUID).withBridge(device.getAdapter().getUID())
                .withProperties(Map.of(BluetoothBindingConstants.CONFIGURATION_ADDRESS, device.getAddress().toString()))
                .withRepresentationProperty(BluetoothBindingConstants.CONFIGURATION_ADDRESS)
                .withLabel(name != null && !name.isBlank() ? name : DEFAULT_LABEL).build();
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
