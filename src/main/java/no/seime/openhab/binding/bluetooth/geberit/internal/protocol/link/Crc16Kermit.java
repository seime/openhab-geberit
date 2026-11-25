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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * CRC-16/KERMIT (reflected polynomial 0x8408, initial value 0, no final XOR) as used by the Geberit link layer and
 * the inner data-point framing.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class Crc16Kermit {

    private static final int POLYNOMIAL_REFLECTED = 0x8408;

    private Crc16Kermit() {
    }

    /**
     * Computes the checksum over a byte range.
     *
     * @param data the data
     * @param offset start offset
     * @param length number of bytes
     * @return the 16-bit checksum
     */
    public static int compute(byte[] data, int offset, int length) {
        int crc = 0;
        for (int i = offset; i < offset + length; i++) {
            crc ^= data[i] & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 1) != 0) {
                    crc = (crc >>> 1) ^ POLYNOMIAL_REFLECTED;
                } else {
                    crc >>>= 1;
                }
            }
        }
        return crc;
    }

    /**
     * Computes the checksum over a whole array.
     *
     * @param data the data
     * @return the 16-bit checksum
     */
    public static int compute(byte[] data) {
        return compute(data, 0, data.length);
    }

    /**
     * Returns the data followed by its checksum, low byte first.
     *
     * @param data the data
     * @return data and checksum
     */
    public static byte[] append(byte[] data) {
        int crc = compute(data);
        byte[] result = new byte[data.length + 2];
        System.arraycopy(data, 0, result, 0, data.length);
        result[data.length] = (byte) (crc & 0xFF);
        result[data.length + 1] = (byte) ((crc >>> 8) & 0xFF);
        return result;
    }

    /**
     * Verifies and strips a trailing checksum (low byte first).
     *
     * @param dataWithCrc data followed by two checksum bytes
     * @return the data without checksum, or {@code null} if the data is too short or the checksum does not match
     */
    public static byte @Nullable [] verifyAndStrip(byte[] dataWithCrc) {
        if (dataWithCrc.length < 2) {
            return null;
        }
        int length = dataWithCrc.length - 2;
        int received = (dataWithCrc[length] & 0xFF) | ((dataWithCrc[length + 1] & 0xFF) << 8);
        if (compute(dataWithCrc, 0, length) != received) {
            return null;
        }
        byte[] result = new byte[length];
        System.arraycopy(dataWithCrc, 0, result, 0, length);
        return result;
    }
}
