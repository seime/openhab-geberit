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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * HKDF with HMAC-SHA256 (RFC 5869).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class Hkdf {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final int HASH_LENGTH = 32;

    private Hkdf() {
    }

    /**
     * Derives key material.
     *
     * @param ikm input key material
     * @param salt salt; an empty salt is replaced by 32 zero bytes as defined by RFC 5869
     * @param info context information
     * @param length number of output bytes, at most 255 * 32
     * @return the output key material
     * @throws GeneralSecurityException if HMAC-SHA256 is not available
     */
    public static byte[] derive(byte[] ikm, byte[] salt, byte[] info, int length) throws GeneralSecurityException {
        if (length < 0 || length > 255 * HASH_LENGTH) {
            throw new IllegalArgumentException("Invalid HKDF output length " + length);
        }
        byte[] effectiveSalt = salt.length == 0 ? new byte[HASH_LENGTH] : salt;
        Mac mac = Mac.getInstance(HMAC_SHA256);
        mac.init(new SecretKeySpec(effectiveSalt, HMAC_SHA256));
        byte[] prk = mac.doFinal(ikm);

        mac.init(new SecretKeySpec(prk, HMAC_SHA256));
        byte[] result = new byte[length];
        byte[] previous = new byte[0];
        int offset = 0;
        for (int counter = 1; offset < length; counter++) {
            mac.update(previous);
            mac.update(info);
            mac.update((byte) counter);
            previous = mac.doFinal();
            int toCopy = Math.min(previous.length, length - offset);
            System.arraycopy(previous, 0, result, offset, toCopy);
            offset += toCopy;
        }
        return result;
    }
}
