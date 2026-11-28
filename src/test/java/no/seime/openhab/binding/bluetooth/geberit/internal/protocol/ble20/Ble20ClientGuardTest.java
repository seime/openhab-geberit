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

import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.Test;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * Tests for the destructive-command guard and the secret redaction of {@link Ble20Client} (Maintenance spec,
 * Requirement "No destructive commands"; Pairing spec: the PIN is never logged).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class Ble20ClientGuardTest {

    private final List<byte[]> sent = new CopyOnWriteArrayList<>();
    private final Ble20Client client = new Ble20Client(frame -> {
        sent.add(frame);
        return CompletableFuture.<@Nullable Void> completedFuture(null);
    }, Duration.ofMillis(100), Duration.ofMillis(100));

    @Test
    void whenWritingADestructiveDataPointThenNothingIsSent() {
        for (int dataPoint : Ble20Client.DESTRUCTIVE_DATA_POINTS) {
            assertThrows(GeberitProtocolException.class,
                    () -> client.write(DataPointAddress.of(dataPoint), new byte[] { 1 }));
        }
        assertTrue(sent.isEmpty());
    }

    @Test
    void whenJoinIsWrittenThenTheValueIsNotLogged() {
        byte[] frame = HexFormat.of().parseHex("201f02" + "fc014c070700" + "31323334");

        String logged = Ble20Client.describeForLog(frame);

        assertFalse(logged.contains("31323334"), logged);
        assertTrue(logged.startsWith("201f02"), logged);
        assertTrue(logged.contains("10 bytes not logged"), logged);
    }

    @Test
    void whenOrdinaryDataPointIsWrittenThenTheFrameIsLoggedInFull() {
        byte[] frame = HexFormat.of().parseHex("201b0001");

        assertEquals("201b0001", Ble20Client.describeForLog(frame));
    }

    @Test
    void whenThePairingSecretIsReadThenTheAnswerValueIsNotLogged() {
        byte[] answer = HexFormat.of().parseHex("110c00" + "34313236");

        String logged = Ble20Client.describeForLog(answer);

        assertFalse(logged.contains("34313236"), logged);
        assertTrue(logged.contains("4 bytes not logged"), logged);
    }
}
