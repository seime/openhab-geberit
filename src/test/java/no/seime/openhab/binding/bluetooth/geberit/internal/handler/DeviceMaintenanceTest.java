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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.thing.binding.builder.ThingStatusInfoBuilder;
import org.openhab.core.types.State;

import no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants;
import no.seime.openhab.binding.bluetooth.geberit.internal.maintenance.JoinProcedure;
import no.seime.openhab.binding.bluetooth.geberit.internal.mock.CallbackMock;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;

/**
 * Tests for the device maintenance change against a simulated device: Pairing spec (Requirements "Join during session
 * initialization", "PIN retry and join errors") and Maintenance spec (Requirements "RTC synchronisation", "Locate",
 * "No destructive commands"). One test per Scenario.
 *
 * <p>
 * Null analysis is suppressed: the fixtures are created in field initializers.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
@Timeout(30)
class DeviceMaintenanceTest {

    private static final String ADDRESS = "E4:85:01:04:25:9B";
    private static final GeberitSession.Timeouts FAST = new GeberitSession.Timeouts(Duration.ofMillis(500),
            Duration.ofMillis(500), Duration.ofSeconds(2));
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final long NOW_SECONDS = NOW.getEpochSecond();

    // data types and behaviors as reported in the inventory
    private static final int BINARY = 1;
    private static final int COUNTER = 9;
    private static final int ENUM = 10;
    private static final int OFF_ON = 11;
    private static final int TIMESTAMP_UTC = 13;
    private static final int TIMESTAMP_LOCAL = 14;
    private static final int SIGNED = 15;
    private static final int INFO = 0;
    private static final int STATUS = 1;
    private static final int COMMAND = 2;
    private static final int NVM = 3;

    private final RecordingCallback callback = new RecordingCallback();
    private Bridge bridge = createBridge();
    private FakeBluetoothAdapter adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
    private FakeBluetoothDevice device = adapter.getFakeDevice();
    private DeviceSimulator simulator = device.getSimulator();
    private DuoFreshHandler handler = createHandler("");

    /** Callback that records every status and state update. */
    private static class RecordingCallback extends CallbackMock {
        final List<ThingStatusInfo> history = new CopyOnWriteArrayList<>();
        final Map<String, State> states = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public void statusUpdated(Thing thing, ThingStatusInfo thingStatusInfo) {
            history.add(thingStatusInfo);
            super.statusUpdated(thing, thingStatusInfo);
        }

        @Override
        public void stateUpdated(ChannelUID channelUID, State state) {
            states.put(channelUID.getId(), state);
            super.stateUpdated(channelUID, state);
        }
    }

    private static Bridge createBridge() {
        ThingTypeUID bridgeType = new ThingTypeUID("bluetooth", "esphome");
        Bridge result = BridgeBuilder.create(bridgeType, new ThingUID(bridgeType, "proxy")).build();
        result.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.ONLINE).build());
        return result;
    }

    private DuoFreshHandler createHandler(String pin) {
        Thing thing = ThingBuilder
                .create(GeberitBindingConstants.THING_TYPE_DUOFRESH,
                        new ThingUID(GeberitBindingConstants.THING_TYPE_DUOFRESH, bridge.getUID(), "aabbccddeeff"))
                .withBridge(bridge.getUID())
                .withConfiguration(
                        new Configuration(Map.of("address", ADDRESS, "pin", pin, "pollInterval", new BigDecimal(60))))
                .build();
        DuoFreshHandler result = new DuoFreshHandler(thing);
        result.setTimings(FAST, Duration.ofMillis(200));
        result.setGraceTimings(Duration.ofSeconds(1), Duration.ofMillis(50));
        result.setClock(Clock.fixed(NOW, ZoneOffset.UTC));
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
        simulator = device.getSimulator();
        handler = createHandler("");
        simulator.withDataPoint(0, COUNTER, INFO, new byte[] { (byte) 252 })
                .withDataPoint(1, COUNTER, INFO, new byte[] { 1 }).withDataPoint(236, COUNTER, INFO, le32(460620));
    }

    @AfterEach
    void tearDown() {
        handler.dispose();
        device.shutdown();
    }

    // ---------- helpers ----------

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

    /** Values written to a data point, in order (scalar address: 2 bytes after the command byte). */
    private List<byte[]> writesTo(int dataPoint) {
        return simulator.getWrites().stream()
                .filter(w -> (w[0] & 0xFF) == (dataPoint & 0xFF) && (w[1] & 0x7F) == ((dataPoint >> 8) & 0x7F))
                .map(w -> Arrays.copyOfRange(w, 2, w.length)).toList();
    }

    private void withJoinDataPoints() {
        simulator.withDataPoint(JoinProcedure.DP_JOIN, BINARY, COMMAND, new byte[0])
                .withDataPoint(JoinProcedure.DP_JOIN_PROGRESS, ENUM, STATUS, new byte[] { 0 })
                .withDataPoint(JoinProcedure.DP_JOIN_ERROR, ENUM, STATUS, new byte[] { 0 });
    }

    /** Answers each join write with progress 3 (done) or progress 4 and the given error code. */
    private void answerJoins(int... errorsPerAttempt) {
        int[] attempt = { 0 };
        simulator.onWrite(JoinProcedure.DP_JOIN, value -> {
            int error = attempt[0] < errorsPerAttempt.length ? errorsPerAttempt[attempt[0]] : 0;
            attempt[0]++;
            simulator.setValue(JoinProcedure.DP_JOIN_ERROR, new byte[] { (byte) error });
            simulator.notifyValue(JoinProcedure.DP_JOIN_PROGRESS, new byte[] { (byte) (error == 0 ? 3 : 4) });
        });
    }

    private void waitForConfigurationError() throws InterruptedException {
        waitUntil(
                () -> callback.history.stream()
                        .anyMatch(s -> s.getStatus() == ThingStatus.OFFLINE
                                && s.getStatusDetail() == ThingStatusDetail.CONFIGURATION_ERROR),
                "OFFLINE CONFIGURATION_ERROR");
    }

    private String lastStatusDescription() {
        String description = callback.history.get(callback.history.size() - 1).getDescription();
        return description == null ? "" : description;
    }

    private void withClockDataPoint() {
        simulator.withDataPoint(270, TIMESTAMP_UTC, COMMAND, 946684800L, 4102358400L, new byte[0]);
    }

    // ---------- Pairing: Join during session initialization ----------

    @Test
    void whenJoinWithoutPinSucceedsThenThingGoesOnline() {
        // Arrange
        withJoinDataPoints();
        answerJoins(0);

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        List<byte[]> joins = writesTo(JoinProcedure.DP_JOIN);
        assertEquals(1, joins.size());
        assertEquals("fc01" + "4c070700" + "00000000", HexFormat.of().formatHex(joins.get(0)),
                "series, variant, unique number and four 0x00 PIN bytes (version 1)");
    }

    @Test
    void whenDeviceHasNoJoinDataPointThenNoJoinIsAttempted() {
        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertTrue(writesTo(JoinProcedure.DP_JOIN).isEmpty());
    }

    @Test
    void whenJoinWriteIsRejectedThenJoinIsSkipped() {
        // Arrange
        withJoinDataPoints();
        simulator.setWriteError(JoinProcedure.DP_JOIN, 0x0A);

        // Act
        handler.initialize();

        // Assert
        callback.waitForOnline();
    }

    // ---------- Pairing: PIN retry and join errors ----------

    @Test
    void whenProtectedDeviceHasCorrectPinThenSecondJoinCarriesPinAndThingGoesOnline() {
        // Arrange
        withJoinDataPoints();
        answerJoins(0x02, 0);
        handler = createHandler("1234");

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        List<byte[]> joins = writesTo(JoinProcedure.DP_JOIN);
        assertEquals(2, joins.size());
        assertEquals("00000000", HexFormat.of().formatHex(joins.get(0), 6, 10), "first attempt without PIN");
        assertEquals("31323334", HexFormat.of().formatHex(joins.get(1), 6, 10), "retry with the PIN");
    }

    @Test
    void whenProtectedDeviceHasNoPinThenThingIsOfflineAndDoesNotReconnect() throws InterruptedException {
        // Arrange
        withJoinDataPoints();
        answerJoins(0x02);

        // Act
        handler.initialize();
        waitForConfigurationError();
        TimeUnit.MILLISECONDS.sleep(600);

        // Assert
        assertEquals(JoinProcedure.PIN_REQUIRED, lastStatusDescription());
        assertEquals(1, device.getConnectCount(), "no further connection attempt");
        assertEquals(1, writesTo(JoinProcedure.DP_JOIN).size());
    }

    @Test
    void whenPinIsWrongThenThingIsOfflineWithWrongPinText() throws InterruptedException {
        // Arrange
        withJoinDataPoints();
        answerJoins(0x02, 0x04);
        handler = createHandler("0000");

        // Act
        handler.initialize();
        waitForConfigurationError();

        // Assert
        assertEquals(JoinProcedure.WRONG_PIN, lastStatusDescription());
        assertFalse(lastStatusDescription().contains("0000"), "the PIN is not in the status text");
    }

    @Test
    void whenTooManyDevicesAreRegisteredThenThingIsOfflineWithConfigurationError() throws InterruptedException {
        // Arrange
        withJoinDataPoints();
        answerJoins(0x08);

        // Act
        handler.initialize();
        waitForConfigurationError();

        // Assert
        assertEquals(JoinProcedure.TOO_MANY_DEVICES, lastStatusDescription());
    }

    @Test
    void whenPinIsCorrectedThenThingReconnectsJoinsAndGoesOnline() throws InterruptedException {
        // Arrange: wrong PIN first
        withJoinDataPoints();
        answerJoins(0x02, 0x04, 0x02, 0);
        handler = createHandler("0000");
        handler.initialize();
        waitForConfigurationError();

        // Act: the configuration change re-initializes the Thing with the correct PIN
        handler.dispose();
        handler = createHandler("1234");
        handler.initialize();

        // Assert
        callback.waitForOnline();
        List<byte[]> joins = writesTo(JoinProcedure.DP_JOIN);
        assertEquals("31323334", HexFormat.of().formatHex(joins.get(joins.size() - 1), 6, 10));
    }

    // ---------- Maintenance: RTC synchronisation ----------

    @Test
    void whenClockHasDriftedThenItIsSet() {
        // Arrange
        withClockDataPoint();
        simulator.withDataPoint(15, TIMESTAMP_UTC, STATUS, le32(NOW_SECONDS - 300));

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        List<byte[]> writes = writesTo(270);
        assertEquals(1, writes.size());
        assertEquals(HexFormat.of().formatHex(le32(NOW_SECONDS)), HexFormat.of().formatHex(writes.get(0)));
    }

    @Test
    void whenClockIsWithinToleranceThenItIsNotSet() {
        // Arrange
        withClockDataPoint();
        simulator.withDataPoint(15, TIMESTAMP_UTC, STATUS, le32(NOW_SECONDS - 30));

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertTrue(writesTo(270).isEmpty());
    }

    @Test
    void whenOnlyLocalTimeIsAvailableThenTimeZoneOffsetsAreApplied() {
        // Arrange: local time 300 s behind now + 3600 s time zone offset + 0 s daylight saving
        withClockDataPoint();
        simulator.withDataPoint(763, TIMESTAMP_LOCAL, STATUS, le32(NOW_SECONDS + 3600 - 300))
                .withDataPoint(705, SIGNED, NVM, le32(3600)).withDataPoint(706, SIGNED, NVM, le32(0));

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        List<byte[]> writes = writesTo(270);
        assertEquals(1, writes.size());
        assertEquals(HexFormat.of().formatHex(le32(NOW_SECONDS)), HexFormat.of().formatHex(writes.get(0)));
    }

    @Test
    void whenLocalTimeMatchesTheTimeZoneThenItIsNotSet() {
        // Arrange: in sync once the time zone offset is applied
        withClockDataPoint();
        simulator.withDataPoint(763, TIMESTAMP_LOCAL, STATUS, le32(NOW_SECONDS + 3600))
                .withDataPoint(705, SIGNED, NVM, le32(3600)).withDataPoint(706, SIGNED, NVM, le32(0));

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertTrue(writesTo(270).isEmpty());
    }

    @Test
    void whenDeviceHasNoClockDataPointsThenNothingIsReadOrWritten() {
        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertTrue(writesTo(270).isEmpty());
        assertEquals(0, simulator.countReads(15));
        assertEquals(0, simulator.countReads(763));
    }

    @Test
    void whenClockWriteIsRejectedThenThingStaysOnline() throws InterruptedException {
        // Arrange
        withClockDataPoint();
        simulator.withDataPoint(15, TIMESTAMP_UTC, STATUS, le32(NOW_SECONDS - 300));
        simulator.setWriteError(270, 0x0A);

        // Act
        handler.initialize();
        callback.waitForOnline();
        TimeUnit.MILLISECONDS.sleep(300);

        // Assert
        assertEquals(ThingStatus.ONLINE, handler.getThing().getStatus());
    }

    // ---------- Maintenance: Locate ----------

    @Test
    void whenLocateIsSwitchedOnThenDataPoint300IsWrittenAndChannelReturnsToOff() throws InterruptedException {
        // Arrange
        simulator.withDataPoint(300, OFF_ON, COMMAND, 0, 1, new byte[0]);
        handler.initialize();
        callback.waitForOnline();
        ChannelUID locate = DuoFreshChannel.DIAGNOSTICS_LOCATE.getUID(handler.getThing().getUID());

        // Act
        handler.handleCommand(locate, OnOffType.ON);

        // Assert
        waitUntil(() -> !writesTo(300).isEmpty(), "write of DP 300");
        assertEquals("01", HexFormat.of().formatHex(writesTo(300).get(0)));
        waitUntil(() -> OnOffType.OFF.equals(callback.states.get(locate.getId())), "locate back to OFF");
    }

    @Test
    void whenDeviceHasNoLocateThenThingHasNoLocateChannel() {
        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertNull(
                handler.getThing().getChannel(DuoFreshChannel.DIAGNOSTICS_LOCATE.getUID(handler.getThing().getUID())));
    }

    @Test
    void whenDeviceHasLocateThenThingHasLocateChannel() {
        // Arrange
        simulator.withDataPoint(300, OFF_ON, COMMAND, 0, 1, new byte[0]);

        // Act
        handler.initialize();
        callback.waitForOnline();

        // Assert
        assertNotNull(
                handler.getThing().getChannel(DuoFreshChannel.DIAGNOSTICS_LOCATE.getUID(handler.getThing().getUID())));
    }

    // ---------- Maintenance: No destructive commands ----------

    @Test
    void whenDestructiveDataPointsAreInInventoryThenNoneIsWritten() throws InterruptedException {
        // Arrange
        simulator.withDataPoint(62, ENUM, COMMAND, new byte[0]).withDataPoint(63, ENUM, COMMAND, new byte[0])
                .withDataPoint(153, BINARY, COMMAND, new byte[0])
                .withDataPoint(300, OFF_ON, COMMAND, 0, 1, new byte[0]);

        // Act: go online and command every channel
        handler.initialize();
        callback.waitForOnline();
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            handler.handleCommand(channel.getUID(handler.getThing().getUID()), OnOffType.ON);
        }
        TimeUnit.MILLISECONDS.sleep(500);

        // Assert
        assertTrue(writesTo(62).isEmpty());
        assertTrue(writesTo(63).isEmpty());
        assertTrue(writesTo(153).isEmpty());
    }
}
