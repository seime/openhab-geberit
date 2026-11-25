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

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * HDLC-style link layer of the Geberit protocol: frames are {@code 0x00 | COBS(control | payload | CRC) | 0x00}.
 * Handles send/receive sequence numbers and acknowledgements. There is no retransmission.
 *
 * <p>
 * Receiving runs on the Bluetooth notification thread and never blocks; sending only enqueues to the
 * {@link ByteSink}.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class LinkLayer {

    /** U-frame type of SABM (set asynchronous balanced mode), the link setup request. */
    public static final int U_TYPE_SABM = 7;
    /** U-frame type of UA (unnumbered acknowledgement), the link setup answer. */
    public static final int U_TYPE_UA = 12;

    private static final int MIN_FRAME_LENGTH = 3;

    /**
     * Receiver of decoded frames.
     */
    public interface Listener {
        /**
         * Called for every received U-frame.
         *
         * @param control the control byte
         */
        void onUFrame(int control);

        /**
         * Called for every accepted (in-sequence) I-frame.
         *
         * @param payload the frame payload
         */
        void onIFrame(byte[] payload);
    }

    private final Logger logger = LoggerFactory.getLogger(LinkLayer.class);
    private final ByteSink sink;
    private final Listener listener;
    private final ByteArrayOutputStream rxBuffer = new ByteArrayOutputStream();

    private int txSeq;
    private int rxAck;
    private int rxSeqExpected;
    private volatile boolean autoAck;

    public LinkLayer(ByteSink sink, Listener listener) {
        this.sink = sink;
        this.listener = listener;
    }

    /**
     * Resets sequence numbers and disables automatic acknowledgements, as done before a link setup.
     */
    public synchronized void reset() {
        txSeq = 0;
        rxAck = 0;
        rxSeqExpected = 0;
        autoAck = false;
        synchronized (rxBuffer) {
            rxBuffer.reset();
        }
    }

    /**
     * Enables or disables sending an RR acknowledgement after each received I-frame.
     *
     * @param autoAck true to acknowledge received I-frames
     */
    public void setAutoAck(boolean autoAck) {
        this.autoAck = autoAck;
    }

    /**
     * Returns the control byte of a U-frame type.
     *
     * @param type the U-frame type
     * @return the control byte
     */
    public static int uControl(int type) {
        return ((type << 3) & 0xE0) | ((type << 2) & 0x0C) | 0x03;
    }

    /**
     * Sends a U-frame.
     *
     * @param type the U-frame type
     * @return the write future
     */
    public CompletableFuture<@Nullable Void> sendUFrame(int type) {
        return sink.write(encodeFrame(uControl(type), new byte[0]));
    }

    /**
     * Sends an I-frame with the next send sequence number.
     *
     * @param payload the payload
     * @return the write future
     */
    public synchronized CompletableFuture<@Nullable Void> sendIFrame(byte[] payload) {
        int control = ((rxAck << 5) & 0xE0) | ((txSeq << 1) & 0x0E);
        txSeq = (txSeq + 1) % 8;
        return sink.write(encodeFrame(control, payload));
    }

    /**
     * Sends an RR (receive ready) S-frame acknowledging all I-frames received so far.
     *
     * @return the write future
     */
    public synchronized CompletableFuture<@Nullable Void> sendReceiveReady() {
        return sink.write(encodeFrame(((rxAck << 5) & 0xE0) | 0x01, new byte[0]));
    }

    /**
     * Encodes a link frame including delimiters.
     *
     * @param control the control byte
     * @param payload the payload
     * @return the encoded frame
     */
    public static byte[] encodeFrame(int control, byte[] payload) {
        byte[] raw = new byte[payload.length + 1];
        raw[0] = (byte) control;
        System.arraycopy(payload, 0, raw, 1, payload.length);
        byte[] encoded = Cobs.encode(Crc16Kermit.append(raw));
        byte[] frame = new byte[encoded.length + 2];
        System.arraycopy(encoded, 0, frame, 1, encoded.length);
        return frame;
    }

    /**
     * Processes received bytes. Frames may span several calls, and one call may contain several frames.
     *
     * @param data received bytes
     */
    public void onBytes(byte[] data) {
        synchronized (rxBuffer) {
            rxBuffer.write(data, 0, data.length);
            byte[] buffer = rxBuffer.toByteArray();
            int consumed = extractFrames(buffer);
            rxBuffer.reset();
            rxBuffer.write(buffer, consumed, buffer.length - consumed);
        }
    }

    /**
     * Extracts all complete frames. A frame is the content between two delimiters; the closing delimiter of one frame
     * may serve as the opening delimiter of the next.
     *
     * @return number of bytes consumed from the buffer
     */
    private int extractFrames(byte[] buffer) {
        int start = indexOfZero(buffer, 0);
        if (start < 0) {
            // no delimiter at all: nothing usable
            return buffer.length;
        }
        while (true) {
            int end = indexOfZero(buffer, start + 1);
            if (end < 0) {
                return start;
            }
            if (end > start + 1) {
                processFrame(Arrays.copyOfRange(buffer, start + 1, end));
            }
            start = end;
        }
    }

    private static int indexOfZero(byte[] buffer, int from) {
        for (int i = from; i < buffer.length; i++) {
            if (buffer[i] == 0) {
                return i;
            }
        }
        return -1;
    }

    private void processFrame(byte[] encoded) {
        byte[] decoded;
        try {
            decoded = Cobs.decode(encoded);
        } catch (IllegalArgumentException e) {
            logger.trace("Dropping link frame with COBS error: {}", e.getMessage());
            return;
        }
        if (decoded.length < MIN_FRAME_LENGTH) {
            logger.trace("Dropping short link frame {}", HexFormat.of().formatHex(decoded));
            return;
        }
        byte[] content = Crc16Kermit.verifyAndStrip(decoded);
        if (content == null) {
            logger.trace("Dropping link frame with CRC mismatch {}", HexFormat.of().formatHex(decoded));
            return;
        }
        int control = content[0] & 0xFF;
        byte[] payload = Arrays.copyOfRange(content, 1, content.length);
        if ((control & 0x01) == 0) {
            handleIFrame(control, payload);
        } else if ((control & 0x03) == 0x03) {
            listener.onUFrame(control);
        } else {
            logger.trace("Ignoring S-frame 0x{}", Integer.toHexString(control));
        }
    }

    private void handleIFrame(int control, byte[] payload) {
        int sequence = (control >> 1) & 0x07;
        boolean accepted;
        synchronized (this) {
            accepted = sequence == rxSeqExpected;
            if (accepted) {
                rxSeqExpected = (sequence + 1) % 8;
                rxAck = rxSeqExpected;
            }
        }
        if (accepted) {
            listener.onIFrame(payload);
        } else {
            logger.trace("Dropping out-of-sequence I-frame {} (expected {})", sequence, rxSeqExpected);
        }
        if (autoAck) {
            sendReceiveReady();
        }
    }
}
