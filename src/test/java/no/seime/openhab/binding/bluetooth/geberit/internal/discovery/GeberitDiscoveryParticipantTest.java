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

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.discovery.BluetoothDiscoveryDevice;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;

import no.seime.openhab.binding.bluetooth.geberit.internal.handler.FakeBluetoothAdapter;
import no.seime.openhab.binding.bluetooth.geberit.internal.handler.FakeBluetoothDevice;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * Tests for {@link GeberitDiscoveryParticipant} (Discovery spec, Requirement "Discover DuoFresh modules"; Discovery
 * identity spec, Requirements "Inbox label" and "Probe once per device").
 *
 * <p>
 * Null analysis is suppressed: the fixtures are created in field initializers.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
class GeberitDiscoveryParticipantTest {

    private static final String ADDRESS = "E4:85:01:04:25:9B";

    private final Bridge bridge = BridgeBuilder.create(new ThingTypeUID("bluetooth", "esphome"), "proxy").build();
    private final FakeBluetoothAdapter adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
    private final FakeBluetoothDevice device = adapter.getFakeDevice();
    private final MutableClock clock = new MutableClock();
    private final FakeProbe probe = new FakeProbe();
    private final GeberitDiscoveryParticipant participant = new GeberitDiscoveryParticipant(probe, clock,
            List.of(Duration.ZERO, Duration.ZERO));
    private final BluetoothDiscoveryDevice discoveryDevice = new BluetoothDiscoveryDevice(device);

    /** Probe returning a fixed identity, or failing when it is null, and counting calls. */
    private static class FakeProbe extends DeviceIdentityProbe {
        volatile @Nullable DeviceIdentity identity = new DeviceIdentity(252, 1, null, "31133", "460620");
        volatile int calls;
        /** Number of calls that fail before {@link #identity} is returned. */
        volatile int failuresBeforeSuccess;

        FakeProbe() {
            super(Runnable::run, DEFAULT_TIMEOUTS);
        }

        @Override
        public DeviceIdentity probe(BluetoothDevice device) throws GeberitProtocolException {
            calls++;
            if (failuresBeforeSuccess > 0) {
                failuresBeforeSuccess--;
                throw new GeberitProtocolException("no free proxy slot");
            }
            DeviceIdentity result = identity;
            if (result == null) {
                throw new GeberitProtocolException("no answer");
            }
            return result;
        }
    }

    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-28T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(@Nullable ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @AfterEach
    void tearDown() {
        device.shutdown();
    }

    private DiscoveryResult discover() {
        DiscoveryResult result = participant.createResult(discoveryDevice);
        assertNotNull(result);
        return result;
    }

    @Test
    void whenDeviceStoresNameThenLabelIsNameAndUniqueNumber() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);
        probe.identity = new DeviceIdentity(252, 1, "Bad 1. etg", "31133", "460620");

        // Act
        DiscoveryResult result = discover();

        // Assert
        assertEquals("Bad 1. etg 460620", result.getLabel());
        assertEquals("Bad 1. etg", result.getProperties().get("name"));
        assertEquals("460620", result.getProperties().get("uniqueDeviceNumber"));
        assertEquals("31133", result.getProperties().get("deviceNumber"));
        assertEquals(ADDRESS, result.getProperties().get("address"));
    }

    @Test
    void whenDeviceHasNoNameThenLabelIsModelAndUniqueNumber() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);

        // Act
        DiscoveryResult result = discover();

        // Assert
        assertEquals("Geberit DuoFresh Automatic 460620", result.getLabel());
        assertEquals("DuoFresh Automatic", result.getProperties().get("modelId"));
    }

    @Test
    void whenProbeFailsThenLabelEndsWithMacSuffix() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);
        probe.identity = null;

        // Act
        DiscoveryResult result = discover();

        // Assert
        assertEquals("Geberit DuoFresh (25:9B)", result.getLabel());
    }

    @Test
    void whenDeviceIsDiscoveredRepeatedlyThenItIsProbedOnce() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);

        // Act
        discover();
        discover();

        // Assert
        assertEquals(1, probe.calls);
    }

    @Test
    void whenProbeFailedThenItIsRetriedOnlyAfterTheRetryDelay() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);
        probe.identity = null;
        discover();
        probe.identity = new DeviceIdentity(252, 1, null, "31133", "460620");

        // Act
        String early = discover().getLabel();
        clock.now = clock.now.plus(GeberitDiscoveryParticipant.FAILURE_RETRY_DELAY).plus(Duration.ofSeconds(1));
        String later = discover().getLabel();

        // Assert
        assertEquals("Geberit DuoFresh (25:9B)", early);
        assertEquals("Geberit DuoFresh Automatic 460620", later);
        assertEquals(4, probe.calls, "3 failed attempts, then 1 successful probe after the delay");
    }

    @Test
    void whenProbeFailsOnceThenTheRetrySucceeds() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);
        probe.failuresBeforeSuccess = 1;

        // Act
        DiscoveryResult result = discover();

        // Assert
        assertEquals("Geberit DuoFresh Automatic 460620", result.getLabel());
        assertEquals(2, probe.calls);
    }

    @Test
    void whenDeviceAlreadyHasAThingThenItIsNotProbed() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(true);

        // Act
        discover();

        // Assert
        assertEquals(0, probe.calls);
    }

    @Test
    void whenGeberitDeviceIsNotADuoFreshThenNoResultIsCreated() {
        // Arrange
        device.setManufacturerId(1538);
        adapter.setHandlerPresent(false);
        probe.identity = new DeviceIdentity(7, 0, null, null, null);

        // Act / Assert
        assertNull(participant.createResult(discoveryDevice));
    }

    @Test
    void whenDeviceAdvertisesOnlyAGeberitNameThenItIsDiscovered() {
        assertTrue(GeberitDiscoveryParticipant.isGeberitDevice("Geberit 252", null));
    }

    @Test
    void whenDeviceIsUnrelatedThenItIsNotDiscovered() {
        assertFalse(GeberitDiscoveryParticipant.isGeberitDevice("SBHT-003C", 76));
    }

    @Test
    void whenDeviceHasNeitherNameNorManufacturerDataThenItIsNotDiscovered() {
        assertFalse(GeberitDiscoveryParticipant.isGeberitDevice(null, null));
    }

    @Test
    void whenDeviceAdvertisesOnlyGeberitManufacturerIdThenItIsDiscovered() {
        assertTrue(GeberitDiscoveryParticipant.isGeberitDevice(null, 1538));
    }
}
