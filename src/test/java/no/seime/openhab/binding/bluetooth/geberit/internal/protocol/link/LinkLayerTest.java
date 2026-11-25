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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link LinkLayer} (Protocol spec, Requirements "Link frame encoding", "Link control" and "GATT
 * transport").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class LinkLayerTest {

    private final List<byte[]> written = new ArrayList<>();
    private final List<byte[]> iFrames = new ArrayList<>();
    private final List<Integer> uFrames = new ArrayList<>();
    private LinkLayer link = createLink();

    private LinkLayer createLink() {
        return new LinkLayer(data -> {
            written.add(data);
            return CompletableFuture.completedFuture(null);
        }, new LinkLayer.Listener() {
            @Override
            public void onUFrame(int control) {
                uFrames.add(control);
            }

            @Override
            public void onIFrame(byte[] payload) {
                iFrames.add(payload);
            }
        });
    }

    @BeforeEach
    void setUp() {
        link = createLink();
    }

    /** Decodes a written frame into control byte and payload. */
    private static byte[] decode(byte[] frame) {
        assertEquals(0, frame[0]);
        assertEquals(0, frame[frame.length - 1]);
        byte[] content = Crc16Kermit.verifyAndStrip(Cobs.decode(Arrays.copyOfRange(frame, 1, frame.length - 1)));
        assertNotNull(content);
        return content;
    }

    private static byte[] iFrame(int sequence, byte[] payload) {
        return LinkLayer.encodeFrame((sequence << 1) & 0x0E, payload);
    }

    @Test
    void whenUFrameControlBytesAreComputedThenSabmIs0x2FAndUaIs0x63() {
        assertEquals(0x2F, LinkLayer.uControl(LinkLayer.U_TYPE_SABM));
        assertEquals(0x63, LinkLayer.uControl(LinkLayer.U_TYPE_UA));
    }

    @Test
    void whenIFramesAreSentThenSendSequenceIncreasesModulo8() {
        // Act
        for (int i = 0; i < 9; i++) {
            link.sendIFrame(new byte[] { (byte) i });
        }

        // Assert
        for (int i = 0; i < 9; i++) {
            int control = decode(written.get(i))[0] & 0xFF;
            assertEquals(0, control & 0x01);
            assertEquals(i % 8, (control >> 1) & 0x07);
        }
    }

    @Test
    void whenIFrameIsReceivedThenNextFramesAcknowledgeIt() {
        // Arrange
        link.onBytes(iFrame(0, new byte[] { 0x42 }));

        // Act
        link.sendIFrame(new byte[] { 0x01 });
        link.sendReceiveReady();

        // Assert
        assertEquals(1, (decode(written.get(0))[0] & 0xE0) >> 5);
        assertEquals(0x21, decode(written.get(1))[0] & 0xFF);
    }

    @Test
    void whenFrameIsSplitAcrossNotificationsThenExactlyOneFrameIsDecoded() {
        // Arrange
        byte[] frame = iFrame(0, new byte[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 });

        // Act
        link.onBytes(Arrays.copyOfRange(frame, 0, 5));
        link.onBytes(Arrays.copyOfRange(frame, 5, frame.length));

        // Assert
        assertEquals(1, iFrames.size());
        assertArrayEquals(new byte[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 }, iFrames.get(0));
    }

    @Test
    void whenTwoFramesArriveInOneNotificationThenBothAreDecoded() {
        byte[] first = iFrame(0, new byte[] { 1 });
        byte[] second = iFrame(1, new byte[] { 2 });
        byte[] combined = new byte[first.length + second.length];
        System.arraycopy(first, 0, combined, 0, first.length);
        System.arraycopy(second, 0, combined, first.length, second.length);

        link.onBytes(combined);

        assertEquals(2, iFrames.size());
    }

    @Test
    void whenDuplicateIFrameIsReceivedThenItIsDiscarded() {
        // Arrange
        link.onBytes(iFrame(0, new byte[] { 1 }));
        link.onBytes(iFrame(1, new byte[] { 2 }));
        link.onBytes(iFrame(2, new byte[] { 3 }));

        // Act
        link.onBytes(iFrame(2, new byte[] { 3 }));

        // Assert
        assertEquals(3, iFrames.size());
    }

    @Test
    void whenFrameHasWrongCrcThenItIsDiscardedAndNextFrameIsProcessed() {
        // Arrange
        byte[] corrupted = iFrame(0, new byte[] { 1, 2, 3 });
        corrupted[2] ^= 0x01;

        // Act
        link.onBytes(corrupted);
        link.onBytes(iFrame(0, new byte[] { 4 }));

        // Assert
        assertEquals(1, iFrames.size());
        assertArrayEquals(new byte[] { 4 }, iFrames.get(0));
    }

    @Test
    void whenUFrameIsReceivedThenListenerGetsControlByte() {
        link.onBytes(LinkLayer.encodeFrame(0x63, new byte[0]));

        assertEquals(List.of(0x63), uFrames);
    }

    @Test
    void whenAutoAckIsEnabledThenReceivedIFrameIsAcknowledged() {
        link.setAutoAck(true);

        link.onBytes(iFrame(0, new byte[] { 1 }));

        assertEquals(1, written.size());
        assertEquals(0x21, decode(written.get(0))[0] & 0xFF);
    }
}
