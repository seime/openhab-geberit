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
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.OpenClosedType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.library.unit.Units;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;
import org.openhab.core.thing.binding.builder.ChannelBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.thing.binding.builder.ThingStatusInfoBuilder;
import org.openhab.core.thing.type.ChannelTypeUID;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;

import no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants;
import no.seime.openhab.binding.bluetooth.geberit.internal.mock.CallbackMock;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;

/**
 * Channel tests of {@link DuoFreshHandler} against a simulated DuoFresh Automatic (channel spec of change
 * {@code add-duofresh-channels}).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@Timeout(value = 30, unit = TimeUnit.SECONDS)
class DuoFreshChannelsTest {

    private static final String ADDRESS = "AA:BB:CC:DD:EE:FF";
    private static final GeberitSession.Timeouts FAST = new GeberitSession.Timeouts(Duration.ofMillis(500),
            Duration.ofMillis(300), Duration.ofSeconds(2));
    private static final Duration POLL_INTERVAL = Duration.ofMillis(300);
    private static final int ENUM = 10;
    private static final int OFF_ON = 11;
    private static final int STATUS = 1;
    private static final int COMMAND = 2;
    private static final int NVM = 3;

    private final ChannelCallback callback = new ChannelCallback();
    private Bridge bridge = createBridge();
    private FakeBluetoothAdapter adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
    private DeviceSimulator simulator = adapter.getFakeDevice().getSimulator();
    private DuoFreshHandler handler = createHandler();

    /** Callback that records states and status, links all channels except configured ones and builds channels. */
    private static class ChannelCallback extends CallbackMock {
        final Map<String, State> states = new ConcurrentHashMap<>();
        final Set<String> unlinked = ConcurrentHashMap.newKeySet();
        final List<ThingStatusInfo> history = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void statusUpdated(Thing thing, ThingStatusInfo thingStatusInfo) {
            history.add(thingStatusInfo);
            super.statusUpdated(thing, thingStatusInfo);
        }

        @Override
        public void stateUpdated(ChannelUID channelUID, State state) {
            states.put(channelUID.getAsString(), state);
            super.stateUpdated(channelUID, state);
        }

        @Override
        public boolean isChannelLinked(ChannelUID channelUID) {
            return !unlinked.contains(channelUID.getId());
        }

        @Override
        public ChannelBuilder createChannelBuilder(ChannelUID channelUID, ChannelTypeUID channelTypeUID) {
            return ChannelBuilder.create(channelUID).withType(channelTypeUID);
        }
    }

    private static Bridge createBridge() {
        ThingTypeUID bridgeType = new ThingTypeUID("bluetooth", "esphome");
        Bridge result = BridgeBuilder.create(bridgeType, new ThingUID(bridgeType, "proxy")).build();
        result.setStatusInfo(ThingStatusInfoBuilder.create(ThingStatus.ONLINE).build());
        return result;
    }

    private DuoFreshHandler createHandler() {
        ThingUID thingUID = new ThingUID(GeberitBindingConstants.THING_TYPE_DUOFRESH, bridge.getUID(), "aabbccddeeff");
        List<Channel> channels = new ArrayList<>();
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            channels.add(ChannelBuilder.create(channel.getUID(thingUID)).withType(channel.getChannelTypeUID()).build());
        }
        Thing thing = ThingBuilder.create(GeberitBindingConstants.THING_TYPE_DUOFRESH, thingUID)
                .withBridge(bridge.getUID()).withChannels(channels)
                .withConfiguration(
                        new Configuration(Map.of("address", ADDRESS, "pin", "", "pollInterval", new BigDecimal(60))))
                .build();
        DuoFreshHandler result = new DuoFreshHandler(thing);
        result.setTimings(FAST, Duration.ofMillis(200));
        result.setGraceTimings(Duration.ofSeconds(1), Duration.ofMillis(50));
        result.setPollIntervalOverride(POLL_INTERVAL);
        result.setCallback(callback);
        return result;
    }

    private static byte[] le32(long value) {
        return new byte[] { (byte) value, (byte) (value >> 8), (byte) (value >> 16), (byte) (value >> 24) };
    }

    private static byte[] one(int value) {
        return new byte[] { (byte) value };
    }

    /** The data points of the DuoFresh Automatic from hardware-inventory.md that the channels use. */
    private static void configureDuoFresh(DeviceSimulator sim, boolean withAmbientLight) {
        sim.withDataPoint(0, 9, 0, one(252)).withDataPoint(1, 9, 0, one(1));
        sim.withDataPoint(20, 7, STATUS, 0, 100, one(40));
        sim.withDataPoint(23, 12, NVM, 0, 2, one(2)).withDataPoint(44, 12, NVM, 0, 2, one(2));
        sim.withDataPoint(24, OFF_ON, NVM, 0, 1, one(1)).withDataPoint(25, OFF_ON, NVM, 0, 1, one(0));
        sim.withDataPoint(45, OFF_ON, NVM, 0, 1, one(1)).withDataPoint(46, OFF_ON, NVM, 0, 1, one(1));
        sim.withDataPoint(26, OFF_ON, COMMAND, 0, 1, new byte[0]);
        sim.withDataPoint(47, OFF_ON, COMMAND, 0, 1, new byte[0]);
        for (int dataPoint : new int[] { 27, 29, 30, 32, 35, 48, 50, 51, 53, 56 }) {
            sim.withDataPoint(dataPoint, ENUM, NVM, 0, 4, one(2));
        }
        sim.withDataPoint(81, ENUM, NVM, 0, 4, new byte[0]); // in inventory, but reads fail with InvalidId
        sim.withDataPoint(34, OFF_ON, STATUS, 0, 1, one(0)).withDataPoint(37, OFF_ON, STATUS, 0, 1, one(0));
        sim.withDataPoint(55, OFF_ON, STATUS, 0, 1, one(0)).withDataPoint(58, OFF_ON, STATUS, 0, 1, one(1));
        sim.withDataPoint(39, ENUM, STATUS, 0, 4, one(0));
        sim.withDataPoint(67, 3, NVM, 0, 0, le32(36000)).withDataPoint(80, 3, NVM, 0, 0, le32(648000));
        sim.withDataPoint(71, 0, COMMAND, 0, 0, new byte[0]);
        if (withAmbientLight) {
            sim.withDataPoint(59, 9, STATUS, 0, 4000, new byte[] { 120, 0 });
        }
        sim.withDataPoint(72, ENUM, STATUS, 0, 2, one(2));
        sim.withDataPoint(88, 1, STATUS, 4, 4, le32(2)).withDataPoint(93, 1, STATUS, 4, 4, le32(0));
        sim.withDataPoint(148, 3, STATUS, 0, 0, le32(1000));
        sim.withDataPoint(300, 11, COMMAND, 0, 1, new byte[0]); // locate
    }

    @BeforeEach
    void setUp() {
        bridge = createBridge();
        adapter = new FakeBluetoothAdapter(bridge, new BluetoothAddress(ADDRESS));
        bridge.setHandler(adapter);
        callback.setBridge(bridge);
        simulator = adapter.getFakeDevice().getSimulator();
        handler = createHandler();
    }

    @AfterEach
    void tearDown() {
        handler.dispose();
        adapter.getFakeDevice().shutdown();
    }

    private void startOnline() {
        handler.initialize();
        callback.waitForOnline();
    }

    private String uid(DuoFreshChannel channel) {
        return channel.getUID(handler.getThing().getUID()).getAsString();
    }

    private @Nullable State state(DuoFreshChannel channel) {
        return callback.states.get(uid(channel));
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

    private void waitForState(DuoFreshChannel channel, State expected) throws InterruptedException {
        waitUntil(() -> expected.equals(state(channel)), channel + " = " + expected + " (is " + state(channel) + ")");
    }

    private boolean written(String hex) {
        return simulator.getWrites().stream().anyMatch(w -> HexFormat.of().formatHex(w).equals(hex));
    }

    @Test
    void whenDeviceIsOnlineThenChannelValuesArePublished() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);

        // Act
        startOnline();

        // Assert
        waitForState(DuoFreshChannel.SENSORS_AMBIENT_LIGHT, new QuantityType<>(120, Units.LUX));
        waitForState(DuoFreshChannel.ODOUR_MODE, new StringType("AUTO"));
        waitForState(DuoFreshChannel.ODOUR_RUNTIME, new DecimalType(2));
        waitForState(DuoFreshChannel.ODOUR_FAN, new QuantityType<>(40, Units.PERCENT));
        waitForState(DuoFreshChannel.ODOUR_SENSOR_DEPENDENT, OnOffType.ON);
        waitForState(DuoFreshChannel.FILTER_STATUS, new DecimalType(0));
        waitForState(DuoFreshChannel.FILTER_REMAINING, new QuantityType<>(612000, Units.SECOND));
        waitForState(DuoFreshChannel.DIAGNOSTICS_FAN_OVER_CURRENT, OnOffType.ON);
        waitForState(DuoFreshChannel.DIAGNOSTICS_FAN_UNDER_CURRENT, OnOffType.OFF);
        waitForState(DuoFreshChannel.DIAGNOSTICS_POWER_SUPPLY_ERROR, new StringType("00000000"));
    }

    @Test
    void whenDoorReadsUndefinedThenChannelIsUndef() throws InterruptedException {
        configureDuoFresh(simulator, true);

        startOnline();

        waitForState(DuoFreshChannel.SENSORS_DOOR, UnDefType.UNDEF);
        simulator.setValue(72, one(1));
        waitForState(DuoFreshChannel.SENSORS_DOOR, OpenClosedType.OPEN);
    }

    @Test
    void whenAllDataPointsAreSupportedThenAllChannelsArePresent() throws InterruptedException {
        configureDuoFresh(simulator, true);

        startOnline();

        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            assertNotNull(handler.getThing().getChannel(channel.getUID(handler.getThing().getUID())),
                    channel.toString());
        }
    }

    @Test
    void whenModuleHasNoAmbientLightSensorThenChannelIsRemoved() {
        // Arrange
        configureDuoFresh(simulator, false);

        // Act
        startOnline();

        // Assert
        assertNull(handler.getThing()
                .getChannel(DuoFreshChannel.SENSORS_AMBIENT_LIGHT.getUID(handler.getThing().getUID())));
        assertNotNull(handler.getThing().getChannel(DuoFreshChannel.SENSORS_DOOR.getUID(handler.getThing().getUID())));
    }

    @Test
    void whenMotionIsDetectedThenChannelUpdatesByPush() throws Exception {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();
        waitUntil(() -> simulator.getNotificationsEnabled().stream().anyMatch(a -> a.dataPoint() == 34),
                "notifications enabled for DP 34");
        handler.setPollIntervalOverride(Duration.ofHours(1));

        // Act
        simulator.notifyValue(34, one(1));

        // Assert
        waitForState(DuoFreshChannel.ODOUR_MOTION, OnOffType.ON);
    }

    @Test
    void whenNotificationRepeatsTheValueThenChannelIsNotUpdatedAgain() throws Exception {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();
        waitUntil(() -> simulator.getNotificationsEnabled().stream().anyMatch(a -> a.dataPoint() == 59),
                "notifications enabled for DP 59");
        handler.setPollIntervalOverride(Duration.ofHours(1));
        simulator.notifyValue(59, new byte[] { 77, 0 });
        waitForState(DuoFreshChannel.SENSORS_AMBIENT_LIGHT, new QuantityType<>(77, Units.LUX));
        callback.states.remove(uid(DuoFreshChannel.SENSORS_AMBIENT_LIGHT));

        // Act
        simulator.notifyValue(59, new byte[] { 77, 0 });
        simulator.notifyValue(34, one(1));
        waitForState(DuoFreshChannel.ODOUR_MOTION, OnOffType.ON);

        // Assert: the motion notification sent afterwards arrived, the repeated light value did not update
        assertNull(state(DuoFreshChannel.SENSORS_AMBIENT_LIGHT));
    }

    @Test
    void whenNotificationIsNotSupportedThenThingStaysOnlineAndChannelIsPolled() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        simulator.setNotifyError(59, 6);

        // Act
        startOnline();
        waitForState(DuoFreshChannel.SENSORS_AMBIENT_LIGHT, new QuantityType<>(120, Units.LUX));
        simulator.setValue(59, new byte[] { 50, 0 });

        // Assert
        waitForState(DuoFreshChannel.SENSORS_AMBIENT_LIGHT, new QuantityType<>(50, Units.LUX));
        assertEquals(ThingStatus.ONLINE, handler.getThing().getStatus());
    }

    @Test
    void whenRuntimeIsChangedThenDataPointIsWrittenAndReadBack() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();

        // Act
        handler.handleCommand(DuoFreshChannel.ODOUR_RUNTIME.getUID(handler.getThing().getUID()), new DecimalType(3));

        // Assert
        waitUntil(() -> written("1d0003"), "write of DP 29 = 3");
        waitForState(DuoFreshChannel.ODOUR_RUNTIME, new DecimalType(3));
    }

    @Test
    void whenModeIsChangedThenOffOnAutoValueIsWritten() throws InterruptedException {
        configureDuoFresh(simulator, true);
        startOnline();

        handler.handleCommand(DuoFreshChannel.LIGHT_MODE.getUID(handler.getThing().getUID()), new StringType("OFF"));

        waitUntil(() -> written("2c0000"), "write of DP 44 = 0");
        waitForState(DuoFreshChannel.LIGHT_MODE, new StringType("OFF"));
    }

    @Test
    void whenValueIsOutOfRangeThenNothingIsWritten() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();

        // Act
        handler.handleCommand(DuoFreshChannel.LIGHT_BRIGHTNESS.getUID(handler.getThing().getUID()), new DecimalType(7));
        handler.handleCommand(DuoFreshChannel.ODOUR_RUNTIME.getUID(handler.getThing().getUID()), new DecimalType(4));

        // Assert: the later valid command is written, the invalid one is not
        waitUntil(() -> written("1d0004"), "write of DP 29 = 4");
        assertTrue(simulator.getWrites().stream().noneMatch(w -> (w[0] & 0xFF) == 48));
    }

    @Test
    void whenDeviceRejectsWriteThenDeviceValueIsShown() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        simulator.setWriteError(23, 5);
        startOnline();
        waitForState(DuoFreshChannel.ODOUR_MODE, new StringType("AUTO"));
        callback.states.remove(uid(DuoFreshChannel.ODOUR_MODE));

        // Act
        handler.handleCommand(DuoFreshChannel.ODOUR_MODE.getUID(handler.getThing().getUID()), new StringType("ON"));

        // Assert
        waitForState(DuoFreshChannel.ODOUR_MODE, new StringType("AUTO"));
        assertEquals(ThingStatus.ONLINE, handler.getThing().getStatus());
    }

    @Test
    void whenFanOverrideIsSwitchedOnThenOneIsWritten() throws InterruptedException {
        configureDuoFresh(simulator, true);
        startOnline();

        handler.handleCommand(DuoFreshChannel.ODOUR_OVERRIDE.getUID(handler.getThing().getUID()), OnOffType.ON);

        waitUntil(() -> written("1a0001"), "write of DP 26 = 1");
    }

    @Test
    void whenFilterIsResetThenCommandIsWrittenAndSwitchReturnsOff() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();
        long statusReads = simulator.countReads(39);

        // Act
        handler.handleCommand(DuoFreshChannel.FILTER_RESET.getUID(handler.getThing().getUID()), OnOffType.ON);

        // Assert
        waitUntil(() -> written("4700"), "empty write of DP 71");
        waitForState(DuoFreshChannel.FILTER_RESET, OnOffType.OFF);
        waitUntil(() -> simulator.countReads(39) > statusReads, "filter status read again");
    }

    @Test
    void whenRefreshIsSentThenDataPointIsRead() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();
        handler.setPollIntervalOverride(Duration.ofHours(1));
        long reads = simulator.countReads(59);

        // Act
        handler.handleCommand(DuoFreshChannel.SENSORS_AMBIENT_LIGHT.getUID(handler.getThing().getUID()),
                RefreshType.REFRESH);

        // Assert
        waitUntil(() -> simulator.countReads(59) > reads, "read of DP 59");
    }

    @Test
    void whenChannelIsNotLinkedThenItsDataPointIsNotRead() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        callback.unlinked.add("diagnostics#operation-time");

        // Act
        startOnline();
        waitUntil(() -> simulator.countReads(59) >= 3, "three poll cycles");

        // Assert
        assertEquals(0, simulator.countReads(148));
    }

    @Test
    void whenReadIsPermanentlyRejectedThenChannelIsUndefAndNotReadAgain() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);

        // Act
        startOnline();
        waitForState(DuoFreshChannel.ODOUR_MANUAL_TIMEOUT, UnDefType.UNDEF);
        waitUntil(() -> simulator.countReads(59) >= 3, "three poll cycles");

        // Assert
        assertEquals(1, simulator.countReads(81));
    }

    @Test
    void whenAllReadsTimeOutThenThingGoesOffline() throws InterruptedException {
        // Arrange
        configureDuoFresh(simulator, true);
        startOnline();
        callback.history.clear();

        // Act
        simulator.setAnswerReads(false);

        // Assert
        waitUntil(() -> callback.history.stream().anyMatch(s -> s.getStatus() == ThingStatus.OFFLINE
                && s.getStatusDetail() == ThingStatusDetail.COMMUNICATION_ERROR), "OFFLINE");
    }

    @Test
    void whenThingIsNotOnlineThenCommandsAreIgnored() throws InterruptedException {
        configureDuoFresh(simulator, true);

        handler.handleCommand(DuoFreshChannel.ODOUR_RUNTIME.getUID(handler.getThing().getUID()), new DecimalType(3));

        TimeUnit.MILLISECONDS.sleep(200);
        assertTrue(simulator.getWrites().isEmpty());
    }

    @Test
    void whenAStateUpdateRacesWithDisposeThenItIsDropped() throws Exception {
        // Arrange
        configureDuoFresh(simulator, true);
        handler.initialize();
        callback.waitForOnline();
        handler.dispose();
        callback.states.clear();

        // Act: a pushed value that was already being mapped when dispose() ran
        handler.updateState(DuoFreshChannel.SENSORS_AMBIENT_LIGHT.getUID(handler.getThing().getUID()),
                new QuantityType<>(99, Units.LUX));

        // Assert
        assertTrue(callback.states.isEmpty(), "state updated after dispose: " + callback.states);
    }

    @Test
    void whenAPollRacesWithDisposeThenChannelsAreReportedUnlinked() throws Exception {
        // Arrange
        configureDuoFresh(simulator, true);
        handler.initialize();
        callback.waitForOnline();

        // Act
        handler.dispose();

        // Assert: a poll still running asks isLinked(), which must not reach the framework any more
        assertFalse(handler.isLinked(DuoFreshChannel.SENSORS_AMBIENT_LIGHT.getUID(handler.getThing().getUID())));
    }
}
