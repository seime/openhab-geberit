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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;

import no.seime.openhab.binding.bluetooth.geberit.internal.handler.FakeBluetoothAdapter;
import no.seime.openhab.binding.bluetooth.geberit.internal.handler.FakeBluetoothDevice;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession.Timeouts;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;

/**
 * Tests for {@link DeviceIdentityProbe} against a simulated device (Discovery identity spec, Requirement "Device
 * identity probe").
 *
 * <p>
 * Null analysis is suppressed: the fixtures are created in field initializers.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
@Timeout(30)
class DeviceIdentityProbeTest {

    private static final Timeouts FAST = new Timeouts(Duration.ofMillis(500), Duration.ofMillis(500),
            Duration.ofSeconds(2));

    private final Bridge bridge = BridgeBuilder.create(new ThingTypeUID("bluetooth", "esphome"), "proxy").build();
    private final FakeBluetoothAdapter adapter = new FakeBluetoothAdapter(bridge,
            new BluetoothAddress("E4:85:01:04:25:9B"));
    private final FakeBluetoothDevice device = adapter.getFakeDevice();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final DeviceIdentityProbe probe = new DeviceIdentityProbe(executor, FAST);

    @AfterEach
    void tearDown() {
        device.shutdown();
        executor.shutdownNow();
    }

    private void configureDuoFresh(DeviceSimulator simulator, int series) {
        simulator.withDataPoint(0, 10, 0, new byte[] { (byte) series }).withDataPoint(1, 10, 0, new byte[] { 1 })
                .withDataPoint(2, 9, 4, new byte[] { (byte) 0x9D, 0x79, 0, 0 })
                .withDataPoint(236, 9, 0, new byte[] { 0x4C, 0x07, 0x07, 0 });
    }

    @Test
    void whenDeviceStoresNameThenProbeReturnsNameAndNumbers() throws Exception {
        // Arrange
        configureDuoFresh(device.getSimulator(), 252);
        device.getSimulator().withDataPoint(16, 8, 3, "Bad 1. etg".getBytes(StandardCharsets.UTF_8));

        // Act
        DeviceIdentity identity = probe.probe(device);

        // Assert
        assertEquals(252, identity.getSeries());
        assertEquals(1, identity.getVariant());
        assertEquals("Bad 1. etg", identity.getName());
        assertEquals("31133", identity.getDeviceNumber());
        assertEquals("460620", identity.getUniqueNumber());
    }

    @Test
    void whenDeviceHasNoNameDataPointThenNameIsAbsent() throws Exception {
        // Arrange
        configureDuoFresh(device.getSimulator(), 252);

        // Act
        DeviceIdentity identity = probe.probe(device);

        // Assert
        assertNull(identity.getName());
        assertEquals("460620", identity.getUniqueNumber());
    }

    @Test
    void whenProbeConnectedItselfThenItDisconnectsAfterwards() throws Exception {
        // Arrange
        configureDuoFresh(device.getSimulator(), 252);

        // Act
        probe.probe(device);

        // Assert
        assertEquals(1, device.getConnectCount());
        assertEquals(1, device.getDisconnectCount());
    }

    @Test
    void whenDeviceDoesNotAnswerHandshakeThenProbeFailsAndDisconnects() {
        // Arrange
        configureDuoFresh(device.getSimulator(), 252);
        device.getSimulator().setSilentOnSecurityType(0x10);

        // Act / Assert
        assertThrows(GeberitProtocolException.class, () -> probe.probe(device));
        assertEquals(1, device.getDisconnectCount());
    }

    @Test
    void whenDeviceIsUnreachableThenProbeFails() {
        // Arrange
        device.setReachable(false);

        // Act / Assert
        assertThrows(GeberitProtocolException.class, () -> probe.probe(device));
    }

    @Test
    void whenGattNameIsGenericOrBlankThenItIsNotUsedAsName() {
        assertNull(DeviceIdentityProbe.usableGapName(null));
        assertNull(DeviceIdentityProbe.usableGapName("  "));
        assertNull(DeviceIdentityProbe.usableGapName("Geberit DuoFresh"));
        assertEquals("WC 2. etg", DeviceIdentityProbe.usableGapName(" WC 2. etg "));
    }

    @Test
    void whenStringIsNulPaddedThenPaddingIsRemoved() {
        assertEquals("Bad", DeviceIdentityProbe.decodeString(new byte[] { 'B', 'a', 'd', 0, 0 }));
        assertNull(DeviceIdentityProbe.decodeString(new byte[] { 0, 0 }));
    }
}
