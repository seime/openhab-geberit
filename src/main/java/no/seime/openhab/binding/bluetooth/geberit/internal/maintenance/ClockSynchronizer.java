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
package no.seime.openhab.binding.bluetooth.geberit.internal.maintenance;

import java.time.Clock;
import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20Client;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.ValueCodec;

/**
 * Sets the device clock once per session when it is more than {@link #TOLERANCE_SECONDS} off (Maintenance spec,
 * Requirement "RTC synchronisation"). Prefers the UTC clock (DP 15); falls back to the local clock (DP 763) with the
 * time zone (DP 705) and daylight saving (DP 706, or DP 548) offsets. Failures never affect the Thing status.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class ClockSynchronizer {

    static final int DP_RTC_TIME = 15;
    static final int DP_SET_RTC_TIME = 270;
    static final int DP_TIME_DAYLIGHT_SAVING = 548;
    static final int DP_TIME_ZONE_OFFSET = 705;
    static final int DP_DAYLIGHT_SAVING_OFFSET = 706;
    static final int DP_LOCAL_TIME = 763;

    static final long TOLERANCE_SECONDS = 60;
    private static final long DAYLIGHT_SAVING_SECONDS = 3600;

    /** What the synchronisation did. */
    public enum Result {
        /** The device has no settable clock, or no clock to compare. */
        NOT_SUPPORTED,
        /** The device clock was within the tolerance. */
        IN_SYNC,
        /** The device clock was set. */
        SET,
        /** Reading or writing a clock data point failed. */
        FAILED
    }

    private final Logger logger = LoggerFactory.getLogger(ClockSynchronizer.class);
    private final Clock clock;

    /**
     * @param clock the reference clock
     */
    public ClockSynchronizer(Clock clock) {
        this.clock = clock;
    }

    /**
     * Compares the device clock with the reference clock and sets it when needed.
     *
     * @param client the data-point client of an open session
     * @param inventory the device inventory
     * @return what was done
     * @throws InterruptedException if interrupted
     */
    public Result synchronize(Ble20Client client, Map<Integer, InventoryEntry> inventory) throws InterruptedException {
        InventoryEntry setEntry = inventory.get(DP_SET_RTC_TIME);
        if (setEntry == null) {
            return Result.NOT_SUPPORTED;
        }
        try {
            long now = clock.instant().getEpochSecond();
            long deviceTime;
            long expected;
            if (inventory.containsKey(DP_RTC_TIME)) {
                deviceTime = readNumber(client, inventory, DP_RTC_TIME);
                expected = now;
            } else if (inventory.containsKey(DP_LOCAL_TIME)) {
                deviceTime = readNumber(client, inventory, DP_LOCAL_TIME);
                expected = now + readNumber(client, inventory, DP_TIME_ZONE_OFFSET)
                        + daylightSavingOffset(client, inventory);
            } else {
                return Result.NOT_SUPPORTED;
            }
            long drift = deviceTime - expected;
            if (Math.abs(drift) <= TOLERANCE_SECONDS) {
                logger.debug("Device clock is {} s off, within tolerance", drift);
                return Result.IN_SYNC;
            }
            if (!ValueCodec.isInRange(setEntry, now)) {
                logger.debug("Current time {} is outside the range of the set-clock data point", now);
                return Result.FAILED;
            }
            client.write(DataPointAddress.of(DP_SET_RTC_TIME), ValueCodec.encode(setEntry, now, 4));
            logger.debug("Device clock was {} s off, set to {}", drift, clock.instant());
            return Result.SET;
        } catch (GeberitProtocolException e) {
            logger.debug("Clock synchronisation failed: {}", e.getMessage());
            return Result.FAILED;
        }
    }

    /**
     * DP 706 when it is a scalar; when it has instances (one per year) the scalar value is not available, so DP 548
     * (daylight saving on/off) selects one hour or none.
     */
    private long daylightSavingOffset(Ble20Client client, Map<Integer, InventoryEntry> inventory)
            throws GeberitProtocolException, InterruptedException {
        InventoryEntry offset = inventory.get(DP_DAYLIGHT_SAVING_OFFSET);
        if (offset != null && !offset.instanced()) {
            return readNumber(client, inventory, DP_DAYLIGHT_SAVING_OFFSET);
        }
        if (inventory.containsKey(DP_TIME_DAYLIGHT_SAVING)) {
            return readNumber(client, inventory, DP_TIME_DAYLIGHT_SAVING) == 1 ? DAYLIGHT_SAVING_SECONDS : 0;
        }
        return 0;
    }

    private static long readNumber(Ble20Client client, Map<Integer, InventoryEntry> inventory, int dataPoint)
            throws GeberitProtocolException, InterruptedException {
        InventoryEntry entry = inventory.get(dataPoint);
        if (entry == null) {
            throw new GeberitProtocolException("Data point " + dataPoint + " not in inventory");
        }
        @Nullable
        Object value = ValueCodec.decode(entry.dataType(), client.read(DataPointAddress.of(dataPoint)));
        if (value instanceof Long number) {
            return number;
        }
        throw new GeberitProtocolException("Data point " + dataPoint + " has no numeric value");
    }
}
