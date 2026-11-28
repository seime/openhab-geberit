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
package no.seime.openhab.binding.bluetooth.geberit.internal.maintenance;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HexFormat;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;

/**
 * Tests for the join payload of {@link JoinProcedure} (Pairing spec, Requirement "Join during session
 * initialization").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class JoinPayloadTest {

    private static String hex(byte[] value) {
        return HexFormat.of().formatHex(value);
    }

    @Test
    void whenVersionIsZeroThenPayloadHasNoPinBytes() {
        assertEquals("fc01" + "4c070700", hex(JoinProcedure.payload(0, 252, 1, 460620, "1234")));
    }

    @Test
    void whenVersionIsOneWithoutPinThenPinBytesAreZero() {
        assertEquals("fc01" + "4c070700" + "00000000", hex(JoinProcedure.payload(1, 252, 1, 460620, null)));
    }

    @Test
    void whenVersionIsTwoThenATrailingZeroByteFollowsThePin() {
        assertEquals("fc01" + "4c070700" + "31323334" + "00", hex(JoinProcedure.payload(2, 252, 1, 460620, "1234")));
    }

    @Test
    void whenPinIsLongerThanFourBytesThenOnlyTheFirstFourAreUsed() {
        assertEquals("31323334", hex(JoinProcedure.payload(1, 252, 1, 460620, "123456")).substring(12));
    }

    @Test
    void whenPinIsShorterThanFourBytesThenItIsPaddedWithZeros() {
        assertEquals("39390000", hex(JoinProcedure.payload(1, 252, 1, 460620, "99")).substring(12));
    }
}
