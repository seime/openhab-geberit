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

import static org.junit.jupiter.api.Assertions.*;

import java.util.HexFormat;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests for {@link DataPointAddress}, {@link InventoryEntry} and {@link ValueCodec} (Protocol spec, Requirements
 * "Ble20 frames and addressing", "Inventory entries" and "Value decoding").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class Ble20CodecTest {

    private static final HexFormat HEX = HexFormat.of();

    @ParameterizedTest
    @CsvSource({ "405, 2, 958102", "0, -1, 0000", "236, -1, ec00", "32767, -1, ff7f", "763, 255, fb82ff" })
    void whenAddressIsEncodedThenBytesMatchSpecification(int dataPoint, int instance, String expected) {
        DataPointAddress address = new DataPointAddress(dataPoint, instance);

        assertEquals(expected, HEX.formatHex(address.encode()));
        assertEquals(address, DataPointAddress.decode(HEX.parseHex("10" + expected), 1).address());
    }

    @Test
    void whenDataPointIsOutOfRangeThenAddressIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> DataPointAddress.of(32768));
    }

    @Test
    void whenInventoryEntryIsParsedThenAllFieldsAreDecoded() {
        // Arrange: DP 27, version 2, Enum, min 0, max 4, behavior Nvm
        byte[] frame = HEX.parseHex("021b00" + "02" + "0a" + "00000000" + "04000000" + "03");

        // Act
        InventoryEntry entry = InventoryEntry.parse(frame);

        // Assert
        assertNotNull(entry);
        assertEquals(27, entry.dataPoint());
        assertFalse(entry.instanced());
        assertEquals(1, entry.instanceCount());
        assertEquals(2, entry.version());
        assertEquals(DataType.ENUM, entry.dataType());
        assertEquals(Behavior.NVM, entry.behavior());
        assertEquals(0, entry.minUnsigned());
        assertEquals(4, entry.maxUnsigned());
        assertFalse(entry.internal());
    }

    @Test
    void whenInventoryEntryHasInstancesThenInstanceCountIsTaken() {
        // DP 28 with 5 instances, Percent, min -1 signed, internal flag set, behavior Info
        byte[] frame = HEX.parseHex("021c8005" + "01" + "07" + "ffffffff" + "64000000" + "80");

        InventoryEntry entry = InventoryEntry.parse(frame);

        assertNotNull(entry);
        assertTrue(entry.instanced());
        assertEquals(5, entry.instanceCount());
        assertEquals(-1, entry.minSigned());
        assertEquals(0xFFFFFFFFL, entry.minUnsigned());
        assertTrue(entry.internal());
        assertEquals(Behavior.INFO, entry.behavior());
    }

    @Test
    void whenInventoryEntryIsTooShortThenItIsSkipped() {
        assertNull(InventoryEntry.parse(HEX.parseHex("021b000207")));
    }

    @ParameterizedTest
    @CsvSource({ "7, 3c, 60", "15, feffffff, -2", "13, 00e1f505, 100000000", "9, 01020304, 67305985", "1, 01, 1",
            "1, 0102, 0102", "8, 41424300ff, ABC", "0, 0500, 5" })
    void whenValueIsDecodedThenResultMatchesDatatype(int dataType, String raw, String expected) {
        Object value = ValueCodec.decode(DataType.fromCode(dataType), HEX.parseHex(raw));

        assertNotNull(value);
        assertEquals(expected, value.toString());
    }

    @Test
    void whenValueIsEmptyThenDecodedValueIsNull() {
        assertNull(ValueCodec.decode(DataType.PERCENT, new byte[0]));
    }
}
