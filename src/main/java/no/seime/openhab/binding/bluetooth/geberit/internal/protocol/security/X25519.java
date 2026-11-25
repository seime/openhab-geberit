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

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.XECPublicKey;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPrivateKeySpec;
import java.security.spec.XECPublicKeySpec;

import javax.crypto.KeyAgreement;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * X25519 key agreement (RFC 7748) on top of the JDK, with conversion between JDK keys and the raw 32-byte
 * little-endian wire format.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class X25519 {

    /** Length of raw keys and shared secrets. */
    public static final int KEY_LENGTH = 32;
    private static final String ALGORITHM = "X25519";

    private X25519() {
    }

    /**
     * A key pair with the public key in wire format.
     *
     * @param privateKey the private key
     * @param publicKey the raw 32-byte public key
     */
    public record RawKeyPair(PrivateKey privateKey, byte[] publicKey) {
    }

    /**
     * Generates an ephemeral key pair.
     *
     * @return the key pair
     * @throws GeneralSecurityException if X25519 is not available
     */
    public static RawKeyPair generate() throws GeneralSecurityException {
        KeyPair pair = KeyPairGenerator.getInstance(ALGORITHM).generateKeyPair();
        return new RawKeyPair(pair.getPrivate(), encodePublicKey((XECPublicKey) pair.getPublic()));
    }

    /**
     * Creates a private key from a raw 32-byte scalar.
     *
     * @param scalar the raw private key
     * @return the private key
     * @throws GeneralSecurityException if X25519 is not available
     */
    public static PrivateKey privateKeyFromRaw(byte[] scalar) throws GeneralSecurityException {
        return KeyFactory.getInstance(ALGORITHM)
                .generatePrivate(new XECPrivateKeySpec(NamedParameterSpec.X25519, scalar.clone()));
    }

    /**
     * Computes the shared secret.
     *
     * @param privateKey own private key
     * @param peerPublicKey raw 32-byte public key of the peer
     * @return the raw 32-byte shared secret
     * @throws GeneralSecurityException if the key is invalid
     */
    public static byte[] sharedSecret(PrivateKey privateKey, byte[] peerPublicKey) throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance(ALGORITHM);
        agreement.init(privateKey);
        agreement.doPhase(decodePublicKey(peerPublicKey), true);
        return agreement.generateSecret();
    }

    /**
     * Converts a JDK public key to the raw 32-byte little-endian format.
     *
     * @param key the public key
     * @return raw public key
     */
    public static byte[] encodePublicKey(XECPublicKey key) {
        byte[] bigEndian = key.getU().toByteArray();
        byte[] result = new byte[KEY_LENGTH];
        // toByteArray may add a leading sign byte or be shorter than 32 bytes
        for (int i = 0; i < KEY_LENGTH && i < bigEndian.length; i++) {
            result[i] = bigEndian[bigEndian.length - 1 - i];
        }
        return result;
    }

    /**
     * Converts a raw 32-byte little-endian public key to a JDK public key. The most significant bit is masked as
     * required by RFC 7748.
     *
     * @param raw raw public key
     * @return the public key
     * @throws GeneralSecurityException if X25519 is not available
     */
    public static PublicKey decodePublicKey(byte[] raw) throws GeneralSecurityException {
        if (raw.length != KEY_LENGTH) {
            throw new IllegalArgumentException("X25519 public key must be 32 bytes");
        }
        byte[] bigEndian = new byte[KEY_LENGTH];
        for (int i = 0; i < KEY_LENGTH; i++) {
            bigEndian[i] = raw[KEY_LENGTH - 1 - i];
        }
        bigEndian[0] &= 0x7F;
        BigInteger u = new BigInteger(1, bigEndian);
        return KeyFactory.getInstance(ALGORITHM).generatePublic(new XECPublicKeySpec(NamedParameterSpec.X25519, u));
    }
}
