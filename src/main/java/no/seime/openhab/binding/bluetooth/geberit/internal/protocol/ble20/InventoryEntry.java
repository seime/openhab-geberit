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
import org.eclipse.jdt.annotation.Nullable;

/**
 * One entry of the device inventory: a data point the device supports, with its type information.
 *
 * @param dataPoint data point id
 * @param instanced true if the data point is addressed with instances
 * @param instanceCount number of instances (1 for data points without instances)
 * @param version data point version
 * @param dataType datatype
 * @param behavior behavior
 * @param minSigned minimum, interpreted as signed 32-bit
 * @param maxSigned maximum, interpreted as signed 32-bit
 * @param minUnsigned minimum, interpreted as unsigned 32-bit
 * @param maxUnsigned maximum, interpreted as unsigned 32-bit
 * @param internal true if the device marks the data point as internal
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public record InventoryEntry(int dataPoint, boolean instanced, int instanceCount, int version, DataType dataType,
        Behavior behavior, int minSigned, int maxSigned, long minUnsigned, long maxUnsigned, boolean internal) {

    /** Command code of inventory entries. */
    public static final int COMMAND = 0x02;

    private static final int BODY_LENGTH = 11;
    private static final int INTERNAL_FLAG = 0x80;
    private static final int BEHAVIOR_MASK = 0x7F;

    /**
     * Parses an inventory entry frame {@code [0x02][address][version][datatype][min:4][max:4][flags]}.
     *
     * @param frame the frame
     * @return the entry, or {@code null} if the frame does not match the layout
     */
    public static @Nullable InventoryEntry parse(byte[] frame) {
        if (frame.length < 1 || (frame[0] & 0xFF) != COMMAND) {
            return null;
        }
        DataPointAddress.Decoded decoded;
        try {
            decoded = DataPointAddress.decode(frame, 1);
        } catch (IllegalArgumentException e) {
            return null;
        }
        int offset = decoded.nextOffset();
        if (frame.length < offset + BODY_LENGTH) {
            return null;
        }
        DataPointAddress address = decoded.address();
        int flags = frame[offset + 10] & 0xFF;
        return new InventoryEntry(address.dataPoint(), address.hasInstance(),
                address.hasInstance() ? address.instance() : 1, frame[offset] & 0xFF,
                DataType.fromCode(frame[offset + 1] & 0xFF), Behavior.fromCode(flags & BEHAVIOR_MASK),
                (int) ValueCodec.readUnsigned(frame, offset + 2, 4),
                (int) ValueCodec.readUnsigned(frame, offset + 6, 4), ValueCodec.readUnsigned(frame, offset + 2, 4),
                ValueCodec.readUnsigned(frame, offset + 6, 4), (flags & INTERNAL_FLAG) != 0);
    }
}
