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

import java.io.ByteArrayOutputStream;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Consistent Overhead Byte Stuffing. The encoded form never contains {@code 0x00}, which the Geberit protocol uses
 * as frame delimiter.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class Cobs {

    private static final int MAX_CODE = 0xFF;

    private Cobs() {
    }

    /**
     * Encodes data. A full block of 254 non-zero bytes is followed by a new code byte, also at the end of the data.
     *
     * @param data the raw data
     * @return the encoded data, without delimiters
     */
    public static byte[] encode(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + data.length / 254 + 2);
        byte[] block = new byte[MAX_CODE];
        int code = 1;
        for (byte b : data) {
            if (b == 0) {
                writeBlock(out, block, code);
                code = 1;
            } else {
                block[code] = b;
                code++;
                if (code == MAX_CODE) {
                    writeBlock(out, block, code);
                    code = 1;
                }
            }
        }
        writeBlock(out, block, code);
        return out.toByteArray();
    }

    private static void writeBlock(ByteArrayOutputStream out, byte[] block, int code) {
        block[0] = (byte) code;
        out.write(block, 0, code);
    }

    /**
     * Decodes data.
     *
     * @param encoded the encoded data, without delimiters
     * @return the raw data
     * @throws IllegalArgumentException if the data contains {@code 0x00} or is truncated
     */
    public static byte[] decode(byte[] encoded) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(encoded.length);
        int index = 0;
        while (index < encoded.length) {
            int code = encoded[index] & 0xFF;
            if (code == 0) {
                throw new IllegalArgumentException("Unexpected 0x00 in COBS data");
            }
            index++;
            for (int i = 1; i < code; i++) {
                if (index >= encoded.length) {
                    throw new IllegalArgumentException("Truncated COBS data");
                }
                out.write(encoded[index]);
                index++;
            }
            if (code != MAX_CODE && index < encoded.length) {
                out.write(0);
            }
        }
        return out.toByteArray();
    }
}
