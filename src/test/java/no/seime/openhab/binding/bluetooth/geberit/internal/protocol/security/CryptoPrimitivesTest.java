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

import static org.junit.jupiter.api.Assertions.*;

import java.security.GeneralSecurityException;
import java.security.interfaces.XECPublicKey;
import java.util.Arrays;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests for {@link Hkdf}, {@link AesCmac}, {@link AesCtr} and {@link X25519} against published test vectors
 * (ADR-002).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class CryptoPrimitivesTest {

    private static final HexFormat HEX = HexFormat.of();

    @Test
    void whenHkdfIsComputedThenRfc5869TestCase1Matches() throws GeneralSecurityException {
        byte[] ikm = HEX.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b");
        byte[] salt = HEX.parseHex("000102030405060708090a0b0c");
        byte[] info = HEX.parseHex("f0f1f2f3f4f5f6f7f8f9");

        byte[] okm = Hkdf.derive(ikm, salt, info, 42);

        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
                HEX.formatHex(okm));
    }

    @Test
    void whenHkdfIsComputedWithoutSaltAndInfoThenRfc5869TestCase3Matches() throws GeneralSecurityException {
        byte[] ikm = HEX.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b");

        byte[] okm = Hkdf.derive(ikm, new byte[0], new byte[0], 42);

        assertEquals("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
                HEX.formatHex(okm));
    }

    @ParameterizedTest
    @CsvSource({ "'', bb1d6929e95937287fa37d129b756746",
            "6bc1bee22e409f96e93d7e117393172a, 070a16b46b4d4144f79bdd9dd04a287c",
            "6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e5130c81c46a35ce411, dfa66747de9ae63030ca32611497c827",
            "6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e5130c81c46a35ce411e5fbc1191a0a52eff69f2445df4f9b17ad2b417be66c3710, 51f0bebf7e3b9d92fc49741779363cfe" })
    void whenCmacIsComputedThenRfc4493VectorsMatch(String message, String expectedMac) throws GeneralSecurityException {
        byte[] key = HEX.parseHex("2b7e151628aed2a6abf7158809cf4f3c");

        byte[] mac = AesCmac.compute(key, HEX.parseHex(message));

        assertEquals(expectedMac, HEX.formatHex(mac));
    }

    @Test
    void whenCtrStreamIsProcessedInPiecesThenItEqualsStandardCtr() throws Exception {
        // Arrange
        byte[] key = HEX.parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        byte[] counter = HEX.parseHex("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff".replace("fcfdfeff", "00000001"));
        byte[] plain = new byte[100];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = (byte) i;
        }
        Cipher reference = Cipher.getInstance("AES/CTR/NoPadding");
        reference.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(counter));
        byte[] expected = reference.doFinal(plain);
        AesCtr cipher = new AesCtr(key, counter);

        // Act
        byte[] first = cipher.process(Arrays.copyOfRange(plain, 0, 7));
        byte[] second = cipher.process(Arrays.copyOfRange(plain, 7, 40));
        byte[] third = cipher.process(Arrays.copyOfRange(plain, 40, 100));

        // Assert
        byte[] actual = new byte[100];
        System.arraycopy(first, 0, actual, 0, 7);
        System.arraycopy(second, 0, actual, 7, 33);
        System.arraycopy(third, 0, actual, 40, 60);
        assertArrayEquals(expected, actual);
    }

    @Test
    void whenCtrCounterWrapsThenOnlyLowFourBytesChange() throws Exception {
        // Arrange: counter low word at 0xFFFFFFFF wraps to 0 without carry into byte 11
        byte[] key = HEX.parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        byte[] counter = HEX.parseHex("000102030405060708090a0bffffffff");
        AesCtr cipher = new AesCtr(key, counter);
        Cipher ecb = Cipher.getInstance("AES/ECB/NoPadding");
        ecb.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        byte[] expectedSecondBlock = ecb.doFinal(HEX.parseHex("000102030405060708090a0b00000000"));

        // Act
        cipher.process(new byte[16]);
        byte[] secondBlock = cipher.process(new byte[16]);

        // Assert
        assertArrayEquals(expectedSecondBlock, secondBlock);
    }

    @Test
    void whenX25519SharedSecretIsComputedThenRfc7748VectorMatches() throws GeneralSecurityException {
        byte[] alicePrivate = HEX.parseHex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a");
        byte[] bobPublic = HEX.parseHex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f");

        byte[] shared = X25519.sharedSecret(X25519.privateKeyFromRaw(alicePrivate), bobPublic);

        assertEquals("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742", HEX.formatHex(shared));
    }

    @Test
    void whenPublicKeyIsDecodedAndEncodedThenRawBytesAreUnchanged() throws GeneralSecurityException {
        byte[] alicePublic = HEX.parseHex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a");

        byte[] roundTrip = X25519.encodePublicKey((XECPublicKey) X25519.decodePublicKey(alicePublic));

        assertArrayEquals(alicePublic, roundTrip);
    }

    @Test
    void whenTwoGeneratedKeyPairsAgreeThenBothSidesGetTheSameSecret() throws GeneralSecurityException {
        X25519.RawKeyPair a = X25519.generate();
        X25519.RawKeyPair b = X25519.generate();

        assertArrayEquals(X25519.sharedSecret(a.privateKey(), b.publicKey()),
                X25519.sharedSecret(b.privateKey(), a.publicKey()));
    }
}
