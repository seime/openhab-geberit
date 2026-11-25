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
package no.seime.openhab.binding.bluetooth.geberit.internal.handler;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.util.HexFormat;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.StringType;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Behavior;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataType;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.ValueCodec;

/**
 * Tests for {@link ChannelValueMapper}, value encoding and the consistency of {@link DuoFreshChannel} with the Thing
 * type XML (channel spec, Requirements "Value mapping" and "Write settings"; ADR-006).
 *
 * <p>
 * {@code @SuppressWarnings("null")}: the JDK XML API is not designed with null type annotations in mind.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
class ChannelMappingTest {

    private static final HexFormat HEX = HexFormat.of();

    @ParameterizedTest
    @CsvSource({ "MODE, 00, OFF", "MODE, 01, ON", "MODE, 02, AUTO", "MODE, 03, UNDEF", "LEVEL, 03, 3",
            "SWITCH, 00, OFF", "SWITCH, 01, ON", "PERCENT, 28, 40 %", "SECONDS, 10270000, 10000 s", "LUX, 7800, 120 lx",
            "DOOR, 00, CLOSED", "DOOR, 01, OPEN", "DOOR, 02, UNDEF", "BIT0, 01000000, ON", "BIT0, 02000000, OFF",
            "BIT1, 02000000, ON", "BIT1, 01000000, OFF", "HEX, 00000000, 00000000", "LEVEL, '', UNDEF" })
    void whenRawValueIsMappedThenStateMatchesSpec(ValueKind kind, String raw, String expected) {
        assertEquals(expected, ChannelValueMapper.toState(kind, HEX.parseHex(raw)).toFullString());
    }

    @Test
    void whenFilterTimesAreKnownThenRemainingIsLifetimeMinusUptime() {
        assertEquals("612000 s",
                ChannelValueMapper.remaining(HEX.parseHex("40e30900"), HEX.parseHex("a08c0000")).toFullString());
    }

    @Test
    void whenUptimeExceedsLifetimeThenRemainingIsZero() {
        assertEquals("0 s",
                ChannelValueMapper.remaining(HEX.parseHex("0a000000"), HEX.parseHex("14000000")).toFullString());
    }

    @Test
    void whenFilterTimeIsUnknownThenRemainingIsUndef() {
        assertEquals("UNDEF", ChannelValueMapper.remaining(null, HEX.parseHex("14000000")).toFullString());
    }

    @Test
    void whenCommandsAreMappedThenRawValuesMatch() {
        assertEquals(2, ChannelValueMapper.toRaw(ValueKind.MODE, new StringType("auto")));
        assertEquals(3, ChannelValueMapper.toRaw(ValueKind.LEVEL, new DecimalType(3)));
        assertEquals(1, ChannelValueMapper.toRaw(ValueKind.OVERRIDE, OnOffType.ON));
        assertEquals(0, ChannelValueMapper.toRaw(ValueKind.SWITCH, OnOffType.OFF));
    }

    @Test
    void whenCommandDoesNotFitTheKindThenItIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ChannelValueMapper.toRaw(ValueKind.MODE, new StringType("TURBO")));
        assertThrows(IllegalArgumentException.class, () -> ChannelValueMapper.toRaw(ValueKind.LEVEL, OnOffType.ON));
    }

    private static InventoryEntry entry(DataType type, long min, long max) {
        return new InventoryEntry(1, false, 1, 0, type, Behavior.NVM, (int) min, (int) max, min, max, false);
    }

    @ParameterizedTest
    @CsvSource({ "ENUM, 0, 4, 4, true", "ENUM, 0, 4, 5, false", "ENUM, 0, 4, -1, false", "COUNTER, 0, 0, 70000, true",
            "PERCENT, 0, 0, 256, false", "UNUSED, 0, 0, 0, true" })
    void whenRangeIsCheckedThenInventoryOrDatatypeLimitsApply(DataType type, long min, long max, long value,
            boolean expected) {
        assertEquals(expected, ValueCodec.isInRange(entry(type, min, max), value));
    }

    @ParameterizedTest
    @CsvSource({ "ENUM, 3, -1, 03", "COUNTER, 3, -1, 03000000", "PERMILL, 3, -1, 0300", "ENUM, 3, 2, 0300",
            "UNUSED, 0, -1, ''" })
    void whenValueIsEncodedThenLengthFollowsKnownLengthOrDatatype(DataType type, long value, int knownLength,
            String expected) {
        assertEquals(expected, HEX.formatHex(ValueCodec.encode(entry(type, 0, 4), value, knownLength)));
    }

    @Test
    void whenThingTypeXmlIsLoadedThenEveryChannelIsDefinedWithItsType() throws Exception {
        // Arrange
        Document document;
        try (InputStream in = getClass().getResourceAsStream("/OH-INF/thing/things.xml")) {
            assertNotNull(in);
            document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
        }
        NodeList groupTypes = document.getElementsByTagName("channel-group-type");

        // Act + Assert
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            boolean found = false;
            for (int i = 0; i < groupTypes.getLength(); i++) {
                Element groupType = (Element) groupTypes.item(i);
                if (!groupType.getAttribute("id").equals("geberit-" + channel.getGroup().getId())) {
                    continue;
                }
                NodeList channels = groupType.getElementsByTagName("channel");
                for (int j = 0; j < channels.getLength(); j++) {
                    Element element = (Element) channels.item(j);
                    if (element.getAttribute("id").equals(channel.getChannelId())) {
                        assertEquals(channel.getChannelTypeUID().getId(), element.getAttribute("typeId"),
                                channel.toString());
                        found = true;
                    }
                }
            }
            assertTrue(found, channel + " missing in things.xml");
        }
    }
}
