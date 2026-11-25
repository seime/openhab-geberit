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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession.SessionInfo;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20StatusException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataType;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Status;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;
import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.LoopbackTransport;

/**
 * End-to-end tests of handshake, encryption and data-point requests against {@link DeviceSimulator} (Protocol spec,
 * Requirements "Secure handshake", "Session encryption", "Ble20 frames and addressing"; Connection spec,
 * Requirement "Establish a secure session").
 *
 * <p>
 * {@code @SuppressWarnings("null")}: JUnit's {@code assertThrows} is not designed with null type annotations in mind,
 * so combining it with this {@code @NonNullByDefault} test class produces "unsafe interpretation" compiler advisories
 * with no null-safety benefit.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
@Timeout(value = 20, unit = TimeUnit.SECONDS)
class GeberitSessionTest {

    private static final GeberitSession.Timeouts FAST = new GeberitSession.Timeouts(Duration.ofMillis(500),
            Duration.ofMillis(500), Duration.ofSeconds(2));

    private LoopbackTransport transport = new LoopbackTransport();
    private GeberitSession session = new GeberitSession(transport, FAST);

    @BeforeEach
    void setUp() {
        transport = new LoopbackTransport();
        session = new GeberitSession(transport, FAST);
        transport.setClientReceiver(session::onBytes);
        transport.getSimulator().withDataPoint(0, 10, 0, new byte[] { (byte) 252 })
                .withDataPoint(1, 10, 0, new byte[] { 1 }).withDataPoint(20, 7, 1, new byte[] { 60 })
                .withDataPoint(16, 8, 3, "Bathroom".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() {
        session.close();
        transport.close();
    }

    @Test
    void whenDeviceIsReachableThenSessionIsEstablishedAndInventoryIsRead() throws Exception {
        // Act
        SessionInfo info = session.open();

        // Assert
        assertEquals(252, info.series());
        assertEquals(1, info.variant());
        assertEquals(4, info.inventory().size());
        assertEquals(DataType.PERCENT, info.inventory().get(20).dataType());
    }

    @Test
    void whenTwoRequestsAreSentThenKeyStreamContinuesAndBothAreAnswered() throws Exception {
        // Arrange
        session.open();

        // Act
        byte[] fan = session.getClient().read(DataPointAddress.of(20));
        byte[] name = session.getClient().read(DataPointAddress.of(16));

        // Assert
        assertArrayEquals(new byte[] { 60 }, fan);
        assertEquals("Bathroom", new String(name, StandardCharsets.UTF_8));
    }

    @Test
    void whenDataPointIsUnknownThenReadFailsWithInvalidId() throws Exception {
        session.open();

        Ble20StatusException e = assertThrows(Ble20StatusException.class,
                () -> session.getClient().read(DataPointAddress.of(999)));

        assertEquals(Status.INVALID_ID, e.getStatus());
    }

    @Test
    void whenNonceResponseIsTooShortThenHandshakeFails() {
        transport.getSimulator().setShortNonceResponse(true);

        GeberitProtocolException e = assertThrows(GeberitProtocolException.class, () -> session.open());

        assertTrue(e.getMessage().contains("Nonce response too short"), e.getMessage());
    }

    @Test
    void whenServerCmacIsWrongThenHandshakeFailsAndNoDataPointRequestIsSent() {
        transport.getSimulator().setCorruptServerCmac(true);

        GeberitProtocolException e = assertThrows(GeberitProtocolException.class, () -> session.open());

        assertTrue(e.getMessage().contains("authentication failed"), e.getMessage());
        assertTrue(transport.getSimulator().getReceivedRequests().isEmpty());
    }

    @Test
    void whenKeyExchangeIsNotAnsweredThenHandshakeTimesOutNamingTheStep() {
        transport.getSimulator().setSilentOnSecurityType(0x12);

        GeberitProtocolException e = assertThrows(GeberitProtocolException.class, () -> session.open());

        assertTrue(e.getMessage().contains("key exchange"), e.getMessage());
    }

    @Test
    void whenCapabilitiesAreNotAnsweredThenSessionStillOpens() throws Exception {
        transport.getSimulator().setAnswerCapabilities(false);

        SessionInfo info = session.open();

        assertEquals(0, info.capabilities());
    }

    @Test
    void whenDeviceSendsNotificationThenListenerReceivesAddressAndValue() throws Exception {
        // Arrange
        session.open();
        CopyOnWriteArrayList<String> received = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(1);
        session.getClient().setNotificationListener((address, value) -> {
            received.add(address + "=" + HexFormat.of().formatHex(value));
            latch.countDown();
        });

        // Act
        transport.getSimulator().sendFrame(new byte[] { 0x34, 0x22, 0x00, 0x01 });

        // Assert
        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals(List.of("34=01"), received);
    }

    @Test
    void whenSessionIsClosedThenRequestsFail() throws Exception {
        session.open();

        session.close();

        assertThrows(GeberitProtocolException.class, () -> session.getClient().read(DataPointAddress.of(20)));
    }
}
