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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security;

import java.security.GeneralSecurityException;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * AES-CMAC (RFC 4493) with a 128-bit key.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class AesCmac {

    private static final int BLOCK_SIZE = 16;
    private static final int RB = 0x87;

    private AesCmac() {
    }

    /**
     * Computes the 16-byte CMAC of a message.
     *
     * @param key 16-byte AES key
     * @param message the message
     * @return the MAC
     * @throws GeneralSecurityException if AES is not available or the key is invalid
     */
    public static byte[] compute(byte[] key, byte[] message) throws GeneralSecurityException {
        Cipher aes = Cipher.getInstance("AES/ECB/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));

        byte[] k1 = shiftLeftAndXor(aes.doFinal(new byte[BLOCK_SIZE]));
        byte[] k2 = shiftLeftAndXor(k1);

        int blocks = Math.max(1, (message.length + BLOCK_SIZE - 1) / BLOCK_SIZE);
        boolean lastComplete = message.length > 0 && message.length % BLOCK_SIZE == 0;

        byte[] last = new byte[BLOCK_SIZE];
        int lastOffset = (blocks - 1) * BLOCK_SIZE;
        if (lastComplete) {
            for (int i = 0; i < BLOCK_SIZE; i++) {
                last[i] = (byte) (message[lastOffset + i] ^ k1[i]);
            }
        } else {
            int remaining = message.length - lastOffset;
            System.arraycopy(message, lastOffset, last, 0, remaining);
            last[remaining] = (byte) 0x80;
            for (int i = 0; i < BLOCK_SIZE; i++) {
                last[i] ^= k2[i];
            }
        }

        byte[] x = new byte[BLOCK_SIZE];
        byte[] y = new byte[BLOCK_SIZE];
        for (int block = 0; block < blocks - 1; block++) {
            for (int i = 0; i < BLOCK_SIZE; i++) {
                y[i] = (byte) (x[i] ^ message[block * BLOCK_SIZE + i]);
            }
            x = aes.doFinal(y);
        }
        for (int i = 0; i < BLOCK_SIZE; i++) {
            y[i] = (byte) (x[i] ^ last[i]);
        }
        return aes.doFinal(y);
    }

    private static byte[] shiftLeftAndXor(byte[] input) {
        byte[] output = new byte[BLOCK_SIZE];
        int carry = 0;
        for (int i = BLOCK_SIZE - 1; i >= 0; i--) {
            int value = input[i] & 0xFF;
            output[i] = (byte) ((value << 1) | carry);
            carry = (value >>> 7) & 1;
        }
        if ((input[0] & 0x80) != 0) {
            output[BLOCK_SIZE - 1] ^= (byte) RB;
        }
        return output;
    }
}
