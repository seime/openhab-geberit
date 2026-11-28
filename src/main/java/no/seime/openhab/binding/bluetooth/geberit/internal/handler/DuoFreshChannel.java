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

import java.util.Map;
import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothBindingConstants;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.type.ChannelTypeUID;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;

/**
 * The channels of the DuoFresh Thing type and the data points behind them (ADR-006, channel spec of change
 * {@code add-duofresh-channels}).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public enum DuoFreshChannel {

    ODOUR_MODE(Group.ODOUR_CONFIG, "mode", "Activation", "geberit-mode", 23, 23, ValueKind.MODE, false),
    ODOUR_INTENSITY(Group.ODOUR_CONFIG, "intensity", "Intensity", "geberit-level", 27, 27, ValueKind.LEVEL, false),
    ODOUR_SENSOR_SENSITIVITY(Group.ODOUR_CONFIG, "sensor-sensitivity", "Sensor Sensitivity", "geberit-level", 32, 32,
            ValueKind.LEVEL, false),
    ODOUR_SENSOR_DISTANCE(Group.ODOUR_CONFIG, "sensor-distance", "Sensor Distance", "geberit-level-advanced", 30, 30,
            ValueKind.LEVEL, false),
    ODOUR_SENSOR_DEPENDENT(Group.ODOUR_CONFIG, "sensor-dependent", "Sensor Dependent",
            "geberit-setting-switch-advanced", 24, 24, ValueKind.SWITCH, false),
    ODOUR_RUNTIME(Group.ODOUR_CONFIG, "runtime", "Runtime", "geberit-runtime", 29, 29, ValueKind.LEVEL, false),
    ODOUR_DARK_ACTIVATION(Group.ODOUR_CONFIG, "dark-activation", "Switching in the Dark", "geberit-setting-switch", 25,
            25, ValueKind.SWITCH, false),
    ODOUR_DARK_THRESHOLD(Group.ODOUR_CONFIG, "dark-threshold", "Darkness Threshold", "geberit-level", 35, 35,
            ValueKind.LEVEL, false),
    ODOUR_MANUAL_TIMEOUT(Group.ODOUR_CONFIG, "manual-timeout", "Manual Timeout", "geberit-level-advanced", 81, 81,
            ValueKind.LEVEL, false),
    ODOUR_FAN(Group.ODOUR, "fan", "Fan", "geberit-fan", 20, DuoFreshChannel.NONE, ValueKind.PERCENT, true),
    ODOUR_OVERRIDE(Group.ODOUR, "override", "Override", "geberit-override", DuoFreshChannel.NONE, 26,
            ValueKind.OVERRIDE, false),
    ODOUR_MOTION(Group.ODOUR, "motion", "Motion", "geberit-motion", 34, DuoFreshChannel.NONE, ValueKind.SWITCH, true),
    ODOUR_DARK(Group.ODOUR, "dark", "Dark", "geberit-dark", 37, DuoFreshChannel.NONE, ValueKind.SWITCH, true),

    LIGHT_MODE(Group.LIGHT_CONFIG, "mode", "Activation", "geberit-mode", 44, 44, ValueKind.MODE, false),
    LIGHT_BRIGHTNESS(Group.LIGHT_CONFIG, "brightness", "Brightness", "geberit-level", 48, 48, ValueKind.LEVEL, false),
    LIGHT_SENSOR_DISTANCE(Group.LIGHT_CONFIG, "sensor-distance", "Distance for Activation", "geberit-level", 51, 51,
            ValueKind.LEVEL, false),
    LIGHT_SENSOR_SENSITIVITY(Group.LIGHT_CONFIG, "sensor-sensitivity", "Sensor Sensitivity", "geberit-level-advanced",
            53, 53, ValueKind.LEVEL, false),
    LIGHT_ILLUMINATION_TIME(Group.LIGHT_CONFIG, "illumination-time", "Illumination Time", "geberit-runtime-readonly",
            50, DuoFreshChannel.NONE, ValueKind.LEVEL, false),
    LIGHT_DARK_ACTIVATION(Group.LIGHT_CONFIG, "dark-activation", "Switching in the Dark", "geberit-setting-switch", 46,
            46, ValueKind.SWITCH, false),
    LIGHT_DARK_THRESHOLD(Group.LIGHT_CONFIG, "dark-threshold", "Darkness Threshold", "geberit-level", 56, 56,
            ValueKind.LEVEL, false),
    LIGHT_OVERRIDE(Group.LIGHT, "override", "Override", "geberit-override", DuoFreshChannel.NONE, 47,
            ValueKind.OVERRIDE, false),
    LIGHT_MOTION(Group.LIGHT, "motion", "Motion", "geberit-motion", 55, DuoFreshChannel.NONE, ValueKind.SWITCH, true),
    LIGHT_DARK(Group.LIGHT, "dark", "Dark", "geberit-dark", 58, DuoFreshChannel.NONE, ValueKind.SWITCH, true),

    FILTER_STATUS(Group.FILTER, "status", "Filter Status", "geberit-filter-status", 39, DuoFreshChannel.NONE,
            ValueKind.LEVEL, true),
    FILTER_UPTIME(Group.FILTER, "uptime", "Filter Uptime", "geberit-duration", 67, DuoFreshChannel.NONE,
            ValueKind.SECONDS, false),
    FILTER_LIFETIME(Group.FILTER, "lifetime", "Filter Lifetime", "geberit-duration-advanced", 80, DuoFreshChannel.NONE,
            ValueKind.SECONDS, false),
    FILTER_REMAINING(Group.FILTER, "remaining", "Filter Time Remaining", "geberit-duration", 80, DuoFreshChannel.NONE,
            ValueKind.REMAINING, false),
    FILTER_RESET(Group.FILTER, "reset", "Reset Filter", "geberit-reset", DuoFreshChannel.NONE, 71, ValueKind.RESET,
            false),

    SENSORS_AMBIENT_LIGHT(Group.SENSORS, "ambient-light", "Ambient Light", "geberit-illuminance", 59,
            DuoFreshChannel.NONE, ValueKind.LUX, true),
    SENSORS_DOOR(Group.SENSORS, "door", "Door", "geberit-door", 72, DuoFreshChannel.NONE, ValueKind.DOOR, true),

    DIAGNOSTICS_OPERATION_TIME(Group.DIAGNOSTICS, "operation-time", "Powered-On Time", "geberit-duration-advanced", 148,
            DuoFreshChannel.NONE, ValueKind.SECONDS, false),
    DIAGNOSTICS_FAN_UNDER_CURRENT(Group.DIAGNOSTICS, "fan-under-current", "Fan Under-Current", "geberit-fault", 88,
            DuoFreshChannel.NONE, ValueKind.BIT0, true),
    DIAGNOSTICS_FAN_OVER_CURRENT(Group.DIAGNOSTICS, "fan-over-current", "Fan Over-Current", "geberit-fault", 88,
            DuoFreshChannel.NONE, ValueKind.BIT1, true),
    DIAGNOSTICS_POWER_SUPPLY_ERROR(Group.DIAGNOSTICS, "power-supply-error", "Power Supply Error", "geberit-error-code",
            93, DuoFreshChannel.NONE, ValueKind.HEX, true),
    DIAGNOSTICS_LOCATE(Group.DIAGNOSTICS, "locate", "Locate", "geberit-locate", DuoFreshChannel.NONE, 300,
            ValueKind.PULSE, false);

    /** Marker for "no data point". */
    public static final int NONE = -1;

    /** Data point of the filter uptime, the second input of {@link #FILTER_REMAINING}. */
    public static final int DP_FILTER_UPTIME = 67;
    /** Data point of the filter status, re-read after a filter reset. */
    public static final int DP_FILTER_STATUS = 39;

    /** Channel groups of the Thing type. */
    public enum Group {
        ODOUR("odour-extraction"),
        ODOUR_CONFIG("odour-extraction-config"),
        LIGHT("orientation-light"),
        LIGHT_CONFIG("orientation-light-config"),
        FILTER("filter"),
        SENSORS("sensors"),
        DIAGNOSTICS("diagnostics");

        private final String id;

        Group(String id) {
            this.id = id;
        }

        /**
         * @return the channel group id
         */
        public String getId() {
            return id;
        }
    }

    private final Group group;
    private final String channelId;
    private final String label;
    private final String channelTypeId;
    private final int stateDataPoint;
    private final int commandDataPoint;
    private final ValueKind kind;
    private final boolean pushed;

    DuoFreshChannel(Group group, String channelId, String label, String channelTypeId, int stateDataPoint,
            int commandDataPoint, ValueKind kind, boolean pushed) {
        this.group = group;
        this.channelId = channelId;
        this.label = label;
        this.channelTypeId = channelTypeId;
        this.stateDataPoint = stateDataPoint;
        this.commandDataPoint = commandDataPoint;
        this.kind = kind;
        this.pushed = pushed;
    }

    public Group getGroup() {
        return group;
    }

    public String getChannelId() {
        return channelId;
    }

    public String getLabel() {
        return label;
    }

    public ChannelTypeUID getChannelTypeUID() {
        return new ChannelTypeUID(BluetoothBindingConstants.BINDING_ID, channelTypeId);
    }

    /**
     * @return the data point read for the state, or {@link #NONE}
     */
    public int getStateDataPoint() {
        return stateDataPoint;
    }

    /**
     * @return the data point written on commands, or {@link #NONE}
     */
    public int getCommandDataPoint() {
        return commandDataPoint;
    }

    public ValueKind getKind() {
        return kind;
    }

    /**
     * @return true if the device notifies changes of the state data point
     */
    public boolean isPushed() {
        return pushed;
    }

    /**
     * @return the data points whose values determine the state
     */
    public Set<Integer> getReadDataPoints() {
        if (kind == ValueKind.REMAINING) {
            return Set.of(stateDataPoint, DP_FILTER_UPTIME);
        }
        return stateDataPoint == NONE ? Set.of() : Set.of(stateDataPoint);
    }

    /**
     * @param inventory the device inventory
     * @return true if all data points of this channel are in the inventory
     */
    public boolean isSupportedBy(Map<Integer, InventoryEntry> inventory) {
        if (commandDataPoint != NONE && !inventory.containsKey(commandDataPoint)) {
            return false;
        }
        return inventory.keySet().containsAll(getReadDataPoints());
    }

    /**
     * @param thingUID the Thing
     * @return the UID of this channel on the Thing
     */
    public ChannelUID getUID(ThingUID thingUID) {
        return new ChannelUID(thingUID, group.getId(), channelId);
    }

    /**
     * Finds the channel for a channel UID.
     *
     * @param channelUID the channel UID
     * @return the channel, or {@code null} if it is not a DuoFresh channel
     */
    public static @Nullable DuoFreshChannel fromUID(ChannelUID channelUID) {
        String groupId = channelUID.getGroupId();
        for (DuoFreshChannel channel : values()) {
            if (channel.group.getId().equals(groupId) && channel.channelId.equals(channelUID.getIdWithoutGroup())) {
                return channel;
            }
        }
        return null;
    }
}
