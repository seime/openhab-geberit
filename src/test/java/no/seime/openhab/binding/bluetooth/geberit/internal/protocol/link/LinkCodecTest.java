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

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests for {@link Crc16Kermit} and {@link Cobs} (Protocol spec, Requirement "Link frame encoding").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class LinkCodecTest {

    private static final HexFormat HEX = HexFormat.of();

    @Test
    void whenCrcOfCheckStringIsComputedThenResultIs0x2189() {
        // Arrange
        byte[] input = "123456789".getBytes(StandardCharsets.US_ASCII);

        // Act
        int crc = Crc16Kermit.compute(input);

        // Assert
        assertEquals(0x2189, crc);
    }

    @Test
    void whenCrcIsAppendedThenLowByteComesFirst() {
        byte[] result = Crc16Kermit.append("123456789".getBytes(StandardCharsets.US_ASCII));

        assertEquals(0x89, result[9] & 0xFF);
        assertEquals(0x21, result[10] & 0xFF);
    }

    @Test
    void whenCrcDoesNotMatchThenVerifyReturnsNull() {
        byte[] data = Crc16Kermit.append(new byte[] { 1, 2, 3 });
        data[1] ^= 0x01;

        assertNull(Crc16Kermit.verifyAndStrip(data));
    }

    @ParameterizedTest
    @CsvSource({ "'', 01", "00, 0101", "0000, 010101", "11220033, 0311220233", "112233, 04112233" })
    void whenDataIsCobsEncodedThenKnownVectorsMatch(String raw, String encoded) {
        assertEquals(encoded, HEX.formatHex(Cobs.encode(HEX.parseHex(raw))));
        assertEquals(raw, HEX.formatHex(Cobs.decode(HEX.parseHex(encoded))));
    }

    @Test
    void whenBlockOf254NonZeroBytesIsEncodedThenANewCodeByteFollows() {
        // Arrange
        byte[] raw = new byte[254];
        Arrays.fill(raw, (byte) 0x42);

        // Act
        byte[] encoded = Cobs.encode(raw);

        // Assert
        assertEquals(256, encoded.length);
        assertEquals(0xFF, encoded[0] & 0xFF);
        assertEquals(0x01, encoded[255] & 0xFF);
        assertArrayEquals(raw, Cobs.decode(encoded));
    }

    @Test
    void whenRandomDataIsRoundTrippedThenItIsUnchanged() {
        Random random = new Random(42);
        for (int length = 0; length < 700; length += 7) {
            byte[] raw = new byte[length];
            random.nextBytes(raw);
            byte[] encoded = Cobs.encode(raw);
            for (byte b : encoded) {
                assertNotEquals(0, b);
            }
            assertArrayEquals(raw, Cobs.decode(encoded));
        }
    }

    @Test
    void whenCobsDataContainsZeroThenDecodingFails() {
        assertThrows(IllegalArgumentException.class, () -> Cobs.decode(new byte[] { 0x01, 0x00 }));
    }

    @Test
    void whenCobsDataIsTruncatedThenDecodingFails() {
        assertThrows(IllegalArgumentException.class, () -> Cobs.decode(new byte[] { 0x05, 0x11 }));
    }
}
