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
package no.seime.openhab.binding.bluetooth.geberit.internal.handler;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.thing.binding.builder.ThingStatusInfoBuilder;

import no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants;
import no.seime.openhab.binding.bluetooth.geberit.internal.mock.CallbackMock;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;

/**
 * Tests for {@link DuoFreshHandler} against a simulated device (Connection spec, all Requirements; Discovery spec,
 * Requirement "DuoFresh Thing type and configuration").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@Timeout(value = 30, unit = TimeUnit.SECONDS)
class DuoFreshHandlerTest {

    private static final String ADDRESS = "AA:BB:CC:DD:EE:FF";
    private static final GeberitSession.Timeouts FAST = new GeberitSession.Timeouts(Duration.ofMillis(500),
            Duration.ofMillis(500), Duration.ofSeconds(2));
    private static final Duration RECONNECT_DELAY = Duration.ofMillis(200);
    private static final long PRODUCTION_DATE_EPOCH = 1_700_000_000L; // 2023-11-14

    private final RecordingCallback callback = new RecordingCallback();
    private Bridge bridge = createBridge();
    private FakeBluetoothAdapter adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
    private FakeBluetoothDevice device = adapter.getFakeDevice();
    private DuoFreshHandler handler = createHandler(60);

    /** CallbackMock that also records every status update. */
    private static class RecordingCallback extends CallbackMock {
        final List<ThingStatusInfo> history = new CopyOnWriteArrayList<>();

        @Override
        public void statusUpdated(Thing thing, ThingStatusInfo thingStatusInfo) {
            history.add(thingStatusInfo);
            super.statusUpdated(thing, thingStatusInfo);
        }
    }

    private static Bridge createBridge() {
        ThingTypeUID bridgeType = new ThingTypeUID("bluetooth", "esphome");
        Bridge result = BridgeBuilder.create(bridgeType, new ThingUID(bridgeType, "proxy")).build();
        result.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.ONLINE).build());
        return result;
    }

    private DuoFreshHandler createHandler(int pollInterval) {
        Thing thing = ThingBuilder
                .create(GeberitBindingConstants.THING_TYPE_DUOFRESH,
                        new ThingUID(GeberitBindingConstants.THING_TYPE_DUOFRESH, bridge.getUID(), "aabbccddeeff"))
                .withBridge(bridge.getUID()).withConfiguration(new Configuration(
                        Map.of("address", ADDRESS, "pin", "", "pollInterval", new BigDecimal(pollInterval))))
                .build();
        DuoFreshHandler result = new DuoFreshHandler(thing);
        result.setTimings(FAST, RECONNECT_DELAY);
        result.setCallback(callback);
        return result;
    }

    @BeforeEach
    void setUp() {
        bridge = createBridge();
        adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
        bridge.setHandler(adapter);
        callback.setBridge(bridge);
        device = adapter.getFakeDevice();
        handler = createHandler(60);
        configureDuoFresh(device.getSimulator(), 252, true);
    }

    @AfterEach
    void tearDown() {
        handler.dispose();
        device.shutdown();
    }

    private static void configureDuoFresh(DeviceSimulator simulator, int series, boolean withUniqueNumber) {
        simulator.withDataPoint(0, 10, 0, new byte[] { (byte) series }).withDataPoint(1, 10, 0, new byte[] { 1 })
                .withDataPoint(2, 9, 4, new byte[] { 0x39, 0x30, 0, 0 })
                .withDataPoint(3, 13, 0, le32(PRODUCTION_DATE_EPOCH))
                .withDataPoint(5, 8, 0, "PCB-0042".getBytes(StandardCharsets.UTF_8))
                .withDataPoint(9, 8, 0, "1.2.3".getBytes(StandardCharsets.UTF_8))
                .withDataPoint(20, 7, 1, new byte[] { 0 });
        if (withUniqueNumber) {
            simulator.withDataPoint(236, 9, 0, new byte[] { 0x78, 0x56, 0x34, 0x12 });
        }
    }

    private static byte[] le32(long value) {
        return new byte[] { (byte) value, (byte) (value >> 8), (byte) (value >> 16), (byte) (value >> 24) };
    }

    private static void waitUntil(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail("Timeout waiting for " + description);
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    private boolean historyContains(ThingStatus status, ThingStatusDetail detail) {
        return callback.history.stream().anyMatch(s -> s.getStatus() == status && s.getStatusDetail() == detail);
    }

    @Test
    void whenThingIsInitializedThenStatusIsUnknownWhenInitializeReturns() {
        // Arrange
        CountDownLatch gate = new CountDownLatch(1);
        device.setConnectGate(gate);

        // Act
        handler.initialize();

        // Assert
        assertEquals(ThingStatus.UNKNOWN, handler.getThing().getStatus());
        gate.countDown();
        callback.waitForOnline();
    }

    @Test
    void whenBridgeIsOfflineThenThingIsOfflineAndNoConnectionIsAttempted() throws InterruptedException {
        // Arrange
        bridge.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.OFFLINE).build());

        // Act
        handler.initialize();

        // Assert
        assertEquals(ThingStatusDetail.BRIDGE_OFFLINE, handler.getThing().getStatusInfo().getStatusDetail());
        TimeUnit.MILLISECONDS.sleep(300);
        assertEquals(0, device.getConnectCount());
    }

    @Test
    void whenBridgeComesOnlineThenThingConnects() {
        bridge.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.OFFLINE).build());
        handler.initialize();

        bridge.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.ONLINE).build());
        handler.bridgeStatusChanged(bridge.getStatusInfo());

        callback.waitForOnline();
    }

    @Test
    void whenDeviceIsReachableThenThingGoesOnlineWithProperties() {
        // Act
        handler.initialize();

        // Assert
        callback.waitForOnline();
        Map<String, String> properties = handler.getThing().getProperties();
        assertEquals("Geberit", properties.get(Thing.PROPERTY_VENDOR));
        assertEquals("DuoFresh Automatic", properties.get(Thing.PROPERTY_MODEL_ID));
        assertEquals("12345", properties.get(GeberitBindingConstants.PROPERTY_DEVICE_NUMBER));
        assertEquals("2023-11-14", properties.get(GeberitBindingConstants.PROPERTY_PRODUCTION_DATE));
        assertEquals("PCB-0042", properties.get(Thing.PROPERTY_SERIAL_NUMBER));
        assertEquals("1.2.3", properties.get(Thing.PROPERTY_FIRMWARE_VERSION));
        assertEquals("305419896", properties.get(GeberitBindingConstants.PROPERTY_UNIQUE_DEVICE_NUMBER));
    }

    @Test
    void whenFramesAreSentThenEveryGattWriteIsAtMost20Bytes() {
        handler.initialize();

        callback.waitForOnline();

        assertFalse(device.getWrites().isEmpty());
        assertTrue(device.getWrites().stream().allMatch(w -> w.length <= 20));
        assertTrue(device.getWrites().stream().anyMatch(w -> w.length == 20), "key exchange must be chunked");
    }

    @Test
    void whenIdentityDataPointIsMissingThenPropertyIsNotSetAndThingIsOnline() {
        // Arrange
        device.shutdown();
        adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
        bridge.setHandler(adapter);
        device = adapter.getFakeDevice();
        configureDuoFresh(device.getSimulator(), 252, false);

        // Act
        handler.initialize();

        // Assert
        callback.waitForOnline();
        assertNull(handler.getThing().getProperties().get(GeberitBindingConstants.PROPERTY_UNIQUE_DEVICE_NUMBER));
    }

    @Test
    void whenDataChannelServiceIsMissingThenThingIsOfflineWithCommunicationError() throws InterruptedException {
        device.setProvideDataChannel(false);

        handler.initialize();

        waitUntil(() -> historyContains(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR), "OFFLINE");
        assertTrue(callback.history.stream()
                .anyMatch(s -> "Geberit data channel service not found".equals(s.getDescription())));
    }

    @Test
    void whenHandshakeTimesOutThenThingIsOfflineAndReconnects() throws InterruptedException {
        // Arrange
        device.getSimulator().setSilentOnSecurityType(0x12);

        // Act
        handler.initialize();

        // Assert
        waitUntil(() -> historyContains(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR), "OFFLINE");
        assertTrue(callback.history.stream()
                .anyMatch(s -> s.getDescription() != null && s.getDescription().contains("key exchange")));
        assertTrue(device.getDisconnectCount() >= 1);
        device.getSimulator().setSilentOnSecurityType(-1);
        callback.waitForOnline();
        assertTrue(device.getConnectCount() >= 2);
    }

    @Test
    void whenDeviceIsNotDuoFreshThenConfigurationErrorAndNoReconnect() throws InterruptedException {
        // Arrange
        device.shutdown();
        adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
        bridge.setHandler(adapter);
        device = adapter.getFakeDevice();
        configureDuoFresh(device.getSimulator(), 250, true);

        // Act
        handler.initialize();

        // Assert
        waitUntil(() -> historyContains(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR),
                "CONFIGURATION_ERROR");
        TimeUnit.MILLISECONDS.sleep(4 * RECONNECT_DELAY.toMillis());
        assertEquals(1, device.getConnectCount());
    }

    @Test
    void whenConnectionIsLostThenThingGoesOfflineAndComesBack() throws InterruptedException {
        // Arrange
        handler.initialize();
        callback.waitForOnline();
        callback.history.clear();

        // Act
        device.dropConnection();

        // Assert
        waitUntil(() -> historyContains(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR), "OFFLINE");
        waitUntil(() -> historyContains(ThingStatus.ONLINE, ThingStatusDetail.NONE), "ONLINE again");
    }

    @Test
    void whenDeviceIsUnreachableThenReconnectIsRepeated() throws InterruptedException {
        device.setReachable(false);

        handler.initialize();

        waitUntil(() -> device.getConnectCount() >= 3, "three connection attempts");
        assertEquals(ThingStatusDetail.COMMUNICATION_ERROR, handler.getThing().getStatusInfo().getStatusDetail());
    }

    @Test
    void whenThingIsDisposedThenDeviceIsDisconnectedAndNotReconnected() throws InterruptedException {
        // Arrange
        handler.initialize();
        callback.waitForOnline();
        int connects = device.getConnectCount();

        // Act
        handler.dispose();

        // Assert
        waitUntil(() -> device.getDisconnectCount() >= 1, "disconnect");
        TimeUnit.MILLISECONDS.sleep(4 * RECONNECT_DELAY.toMillis());
        assertEquals(connects, device.getConnectCount());
    }

    @Test
    void whenPollIntervalIsOutOfRangeThenConfigurationError() {
        handler = createHandler(2);

        handler.initialize();

        assertEquals(ThingStatus.OFFLINE, handler.getThing().getStatus());
        assertEquals(ThingStatusDetail.CONFIGURATION_ERROR, handler.getThing().getStatusInfo().getStatusDetail());
        assertEquals(0, device.getConnectCount());
    }

    @Test
    void whenThingIsDisposedWhileConnectingThenNoStatusIsUpdatedAfterDispose() throws InterruptedException {
        // Arrange
        CountDownLatch gate = new CountDownLatch(1);
        device.setConnectGate(gate);
        handler.initialize();
        waitUntil(() -> device.getConnectCount() == 1, "connect attempt");

        // Act: dispose interrupts the blocked connect, which then fails
        handler.dispose();
        int updatesAtDispose = callback.history.size();
        gate.countDown();
        // longer than the handshake step timeout of the test timings, after which the old code set OFFLINE
        TimeUnit.SECONDS.sleep(2);

        // Assert
        assertEquals(updatesAtDispose, callback.history.size(), "status updated after dispose: " + callback.history);
    }
}
