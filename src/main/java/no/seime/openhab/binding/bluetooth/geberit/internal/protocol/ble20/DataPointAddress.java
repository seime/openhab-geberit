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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Address of a data point, optionally with an instance index.
 *
 * @param dataPoint data point id, 0-32767
 * @param instance instance index 0-255, or {@link #NO_INSTANCE}
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public record DataPointAddress(int dataPoint, int instance) {

    /** Marker for addresses without instance. */
    public static final int NO_INSTANCE = -1;
    /** Highest valid data point id. */
    public static final int MAX_DATA_POINT = 0x7FFF;

    private static final int INSTANCE_FLAG = 0x80;

    /**
     * Result of decoding an address from a frame.
     *
     * @param address the address
     * @param nextOffset offset of the first byte after the address
     */
    public record Decoded(DataPointAddress address, int nextOffset) {
    }

    public DataPointAddress {
        if (dataPoint < 0 || dataPoint > MAX_DATA_POINT) {
            throw new IllegalArgumentException("Invalid data point " + dataPoint);
        }
        if (instance < NO_INSTANCE || instance > 0xFF) {
            throw new IllegalArgumentException("Invalid instance " + instance);
        }
    }

    /**
     * Creates an address without instance.
     *
     * @param dataPoint data point id
     * @return the address
     */
    public static DataPointAddress of(int dataPoint) {
        return new DataPointAddress(dataPoint, NO_INSTANCE);
    }

    /**
     * Creates an address with instance.
     *
     * @param dataPoint data point id
     * @param instance instance index
     * @return the address
     */
    public static DataPointAddress of(int dataPoint, int instance) {
        return new DataPointAddress(dataPoint, instance);
    }

    /**
     * @return true if the address carries an instance index
     */
    public boolean hasInstance() {
        return instance != NO_INSTANCE;
    }

    /**
     * @return the wire encoding: 2 bytes without instance, 3 bytes with instance
     */
    public byte[] encode() {
        int low = dataPoint & 0xFF;
        int high = (dataPoint >> 8) & 0x7F;
        if (hasInstance()) {
            return new byte[] { (byte) low, (byte) (high | INSTANCE_FLAG), (byte) instance };
        }
        return new byte[] { (byte) low, (byte) high };
    }

    /**
     * Decodes an address from a frame.
     *
     * @param frame the frame
     * @param offset offset of the address
     * @return the address and the offset after it
     * @throws IllegalArgumentException if the frame is too short
     */
    public static Decoded decode(byte[] frame, int offset) {
        if (frame.length < offset + 2) {
            throw new IllegalArgumentException("Frame too short for address");
        }
        int low = frame[offset] & 0xFF;
        int high = frame[offset + 1] & 0xFF;
        int dataPoint = ((high & 0x7F) << 8) | low;
        if ((high & INSTANCE_FLAG) != 0) {
            if (frame.length < offset + 3) {
                throw new IllegalArgumentException("Frame too short for address with instance");
            }
            return new Decoded(new DataPointAddress(dataPoint, frame[offset + 2] & 0xFF), offset + 3);
        }
        return new Decoded(new DataPointAddress(dataPoint, NO_INSTANCE), offset + 2);
    }

    @Override
    public String toString() {
        return hasInstance() ? dataPoint + "." + instance : Integer.toString(dataPoint);
    }
}
