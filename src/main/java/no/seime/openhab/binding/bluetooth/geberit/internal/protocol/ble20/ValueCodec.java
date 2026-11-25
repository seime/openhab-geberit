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

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * Decoding of data-point values. All integers are little-endian.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class ValueCodec {

    /** Marker for an unknown byte length. */
    public static final int UNKNOWN_LENGTH = -1;

    private static final long UINT32_MAX = 0xFFFFFFFFL;

    private ValueCodec() {
    }

    /**
     * Reads an unsigned little-endian integer of up to 8 bytes.
     *
     * @param data the data
     * @param offset start offset
     * @param length number of bytes
     * @return the value
     */
    public static long readUnsigned(byte[] data, int offset, int length) {
        long value = 0;
        for (int i = length - 1; i >= 0; i--) {
            value = (value << 8) | (data[offset + i] & 0xFFL);
        }
        return value;
    }

    /**
     * Reads a signed little-endian integer of 1 to 8 bytes.
     *
     * @param data the data
     * @return the value
     */
    public static long readSigned(byte[] data) {
        if (data.length == 0) {
            return 0;
        }
        long value = readUnsigned(data, 0, Math.min(data.length, 8));
        int bits = Math.min(data.length, 8) * 8;
        if (bits < 64 && (value & (1L << (bits - 1))) != 0) {
            value -= 1L << bits;
        }
        return value;
    }

    /**
     * Checks a value against the range of a data point: the inventory minimum and maximum, or the datatype range
     * when the inventory gives 0 for both.
     *
     * @param entry inventory entry
     * @param value the value
     * @return true if the value may be written
     */
    public static boolean isInRange(InventoryEntry entry, long value) {
        DataType type = entry.dataType();
        if (type == DataType.SIGNED) {
            if (entry.minSigned() == 0 && entry.maxSigned() == 0) {
                return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE;
            }
            return value >= entry.minSigned() && value <= entry.maxSigned();
        }
        if (entry.minUnsigned() == 0 && entry.maxUnsigned() == 0) {
            return value >= 0 && value <= defaultMaximum(type);
        }
        return value >= entry.minUnsigned() && value <= entry.maxUnsigned();
    }

    private static long defaultMaximum(DataType type) {
        return switch (type) {
            case ENUM, OFF_ON, OFF_ON_AUTO, PERCENT -> 0xFF;
            case PERMILL -> 0xFFFF;
            default -> UINT32_MAX;
        };
    }

    /**
     * Encodes an integer value for writing, little-endian.
     *
     * @param entry inventory entry of the data point
     * @param value the value
     * @param knownLength byte length of the last value read from the device, or {@link #UNKNOWN_LENGTH}
     * @return the encoded value; empty for datatype Unused
     */
    public static byte[] encode(InventoryEntry entry, long value, int knownLength) {
        if (entry.dataType() == DataType.UNUSED) {
            return new byte[0];
        }
        int length = knownLength > 0 && knownLength <= 8 ? knownLength : defaultLength(entry, value);
        byte[] result = new byte[length];
        for (int i = 0; i < length; i++) {
            result[i] = (byte) (value >>> (8 * i));
        }
        return result;
    }

    private static int defaultLength(InventoryEntry entry, long value) {
        return switch (entry.dataType()) {
            case ENUM, OFF_ON, OFF_ON_AUTO, PERCENT -> 1;
            case PERMILL -> 2;
            case MILLISECONDS, SECONDS, MINUTES, HOURS, COUNTER, TIMESTAMP_UTC, TIMESTAMP_LOCAL, SIGNED -> 4;
            default -> {
                long max = Math.max(value, entry.maxUnsigned());
                yield max <= 0xFF ? 1 : max <= 0xFFFF ? 2 : 4;
            }
        };
    }

    /**
     * Decodes a value according to its datatype.
     *
     * @param dataType the datatype from the inventory
     * @param value the raw value
     * @return a {@link Long} for numeric values, a {@link String} for strings and for binary values longer than one
     *         byte (hex), or {@code null} for an empty value
     */
    public static @Nullable Object decode(DataType dataType, byte[] value) {
        if (value.length == 0) {
            return null;
        }
        if (dataType == DataType.BINARY && value.length > 1) {
            return HexFormat.of().formatHex(value);
        }
        if (dataType == DataType.SIGNED) {
            return readSigned(value);
        }
        if (dataType.isUnsignedInteger()) {
            return readUnsigned(value, 0, Math.min(value.length, 8));
        }
        if (dataType != DataType.STRING && (value.length == 1 || value.length == 2 || value.length == 4)) {
            return readUnsigned(value, 0, value.length);
        }
        return decodeString(value);
    }

    /**
     * Decodes a UTF-8 string terminated by the first {@code 0x00} or the end of the data.
     *
     * @param value the raw value
     * @return the string
     */
    public static String decodeString(byte[] value) {
        int end = 0;
        while (end < value.length && value[end] != 0) {
            end++;
        }
        return new String(value, 0, end, StandardCharsets.UTF_8);
    }
}
