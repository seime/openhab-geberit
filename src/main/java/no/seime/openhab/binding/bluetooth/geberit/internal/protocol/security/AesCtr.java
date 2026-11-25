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
 * AES-CTR stream cipher as used by the Geberit session. Only bytes 12-15 of the counter block are incremented
 * (big-endian), and the key stream position continues across calls for the lifetime of the instance.
 *
 * <p>
 * Not thread-safe; callers serialize access.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class AesCtr {

    private static final int BLOCK_SIZE = 16;

    private final Cipher aes;
    private final byte[] counter;
    private byte[] keyStream = new byte[BLOCK_SIZE];
    private int position = BLOCK_SIZE;

    /**
     * Creates a cipher.
     *
     * @param key 16-byte AES key
     * @param initialCounter 16-byte initial counter block
     * @throws GeneralSecurityException if AES is not available or the key is invalid
     */
    public AesCtr(byte[] key, byte[] initialCounter) throws GeneralSecurityException {
        if (initialCounter.length != BLOCK_SIZE) {
            throw new IllegalArgumentException("Counter block must be 16 bytes");
        }
        aes = Cipher.getInstance("AES/ECB/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        counter = initialCounter.clone();
    }

    /**
     * Encrypts or decrypts data, continuing the key stream.
     *
     * @param data input
     * @return output of the same length
     */
    public byte[] process(byte[] data) {
        byte[] result = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            if (position >= BLOCK_SIZE) {
                nextBlock();
            }
            result[i] = (byte) (data[i] ^ keyStream[position]);
            position++;
        }
        return result;
    }

    private void nextBlock() {
        try {
            keyStream = aes.doFinal(counter);
        } catch (GeneralSecurityException e) {
            // cannot happen for a 16-byte block with an initialized NoPadding cipher
            throw new IllegalStateException("AES block encryption failed", e);
        }
        position = 0;
        for (int i = BLOCK_SIZE - 1; i >= 12; i--) {
            counter[i]++;
            if (counter[i] != 0) {
                break;
            }
        }
    }
}
