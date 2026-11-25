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

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.ByteSink;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.Cobs;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.Crc16Kermit;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.LinkLayer;

/**
 * Secure channel on top of the link layer: performs the handshake (X25519 key exchange authenticated with AES-CMAC
 * under a pre-shared key) and encrypts/decrypts data-point frames with AES-CTR.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class SecureChannel implements LinkLayer.Listener {

    /** Security message types (first payload byte of an I-frame). */
    static final int TYPE_VERSION_REQUEST = 0x00;
    static final int TYPE_VERSION_RESPONSE = 0x01;
    static final int TYPE_NONCE_REQUEST = 0x10;
    static final int TYPE_NONCE_RESPONSE = 0x11;
    static final int TYPE_KEY_EXCHANGE_REQUEST = 0x12;
    static final int TYPE_KEY_EXCHANGE_RESPONSE = 0x13;
    static final int TYPE_ENCRYPTED_DATA = 0x20;

    static final int NONCE_LENGTH = 16;
    static final int CMAC_LENGTH = 16;
    static final int MIN_NONCE_RESPONSE_LENGTH = 1 + 2 * NONCE_LENGTH;
    static final int MIN_KEY_EXCHANGE_RESPONSE_LENGTH = 1 + X25519.KEY_LENGTH + CMAC_LENGTH;
    static final int SESSION_KEY_LENGTH = 16;

    /**
     * Input key material of the pre-shared key, from the protocol specification.
     */
    static final byte[] PSK_IKM = HexFormat.of().parseHex("d1218a89f60ac2942d442079745097be");

    private final Logger logger = LoggerFactory.getLogger(SecureChannel.class);
    private final LinkLayer link;
    private final Consumer<byte[]> frameReceiver;
    private final BlockingQueue<LinkEvent> handshakeEvents = new LinkedBlockingQueue<>();
    private final ByteArrayOutputStream innerBuffer = new ByteArrayOutputStream();
    private final Object txLock = new Object();

    private volatile boolean established;
    private @Nullable AesCtr txCipher;
    private @Nullable AesCtr rxCipher;

    /** A received U-frame (control byte only) or I-frame (payload). */
    private record LinkEvent(boolean uFrame, int control, byte[] payload) {
    }

    /**
     * Creates a channel.
     *
     * @param sink transport towards the device
     * @param frameReceiver receives decrypted data-point frames, called on the receiving thread
     */
    public SecureChannel(ByteSink sink, Consumer<byte[]> frameReceiver) {
        this.link = new LinkLayer(sink, this);
        this.frameReceiver = frameReceiver;
    }

    /**
     * Feeds bytes received from the device.
     *
     * @param data received bytes
     */
    public void onBytes(byte[] data) {
        link.onBytes(data);
    }

    /**
     * @return true once the handshake has completed
     */
    public boolean isEstablished() {
        return established;
    }

    /**
     * Performs the link setup and the secure handshake. Blocks the calling thread.
     *
     * @param stepTimeout maximum wait for each answer
     * @throws GeberitProtocolException on timeout, malformed answers or failed authentication
     * @throws InterruptedException if interrupted while waiting
     */
    public void handshake(Duration stepTimeout) throws GeberitProtocolException, InterruptedException {
        established = false;
        handshakeEvents.clear();
        link.reset();
        synchronized (innerBuffer) {
            innerBuffer.reset();
        }

        link.sendUFrame(LinkLayer.U_TYPE_SABM);
        awaitUFrame(LinkLayer.uControl(LinkLayer.U_TYPE_UA), stepTimeout, "link setup");

        link.sendIFrame(new byte[] { TYPE_VERSION_REQUEST });
        byte[] version = awaitSecurityMessage(TYPE_VERSION_RESPONSE, stepTimeout, "version");
        if (version.length >= 7) {
            logger.debug("Security protocol version {}", (version[6] & 0xFF) + 1);
        }

        link.sendIFrame(new byte[] { TYPE_NONCE_REQUEST });
        byte[] nonceResponse = awaitSecurityMessage(TYPE_NONCE_RESPONSE, stepTimeout, "nonce exchange");
        if (nonceResponse.length < MIN_NONCE_RESPONSE_LENGTH) {
            throw new GeberitProtocolException("Nonce response too short (" + nonceResponse.length + " bytes)");
        }
        byte[] nonce1 = Arrays.copyOfRange(nonceResponse, 1, 1 + NONCE_LENGTH);
        byte[] nonce2 = Arrays.copyOfRange(nonceResponse, 1 + NONCE_LENGTH, 1 + 2 * NONCE_LENGTH);
        if (nonceResponse.length >= MIN_NONCE_RESPONSE_LENGTH + 2) {
            logger.debug("Key set mask 0x{}", Integer.toHexString((nonceResponse[MIN_NONCE_RESPONSE_LENGTH] & 0xFF)
                    | (nonceResponse[MIN_NONCE_RESPONSE_LENGTH + 1] & 0xFF) << 8));
        }

        try {
            byte[] psk = Hkdf.derive(PSK_IKM, nonce1, new byte[0], SESSION_KEY_LENGTH);
            X25519.RawKeyPair keyPair = X25519.generate();
            byte[] request = new byte[1 + X25519.KEY_LENGTH + CMAC_LENGTH + 1];
            request[0] = TYPE_KEY_EXCHANGE_REQUEST;
            System.arraycopy(keyPair.publicKey(), 0, request, 1, X25519.KEY_LENGTH);
            System.arraycopy(AesCmac.compute(psk, keyPair.publicKey()), 0, request, 1 + X25519.KEY_LENGTH, CMAC_LENGTH);
            link.sendIFrame(request);

            byte[] response = awaitSecurityMessage(TYPE_KEY_EXCHANGE_RESPONSE, stepTimeout, "key exchange");
            if (response.length < MIN_KEY_EXCHANGE_RESPONSE_LENGTH) {
                throw new GeberitProtocolException("Key exchange response too short (" + response.length + " bytes)");
            }
            byte[] serverPublic = Arrays.copyOfRange(response, 1, 1 + X25519.KEY_LENGTH);
            byte[] serverCmac = Arrays.copyOfRange(response, 1 + X25519.KEY_LENGTH,
                    1 + X25519.KEY_LENGTH + CMAC_LENGTH);
            if (!MessageDigest.isEqual(serverCmac, AesCmac.compute(psk, serverPublic))) {
                throw new GeberitProtocolException("Key exchange authentication failed");
            }

            byte[] shared = X25519.sharedSecret(keyPair.privateKey(), serverPublic);
            byte[] okm = Hkdf.derive(shared, nonce1, new byte[0], 2 * SESSION_KEY_LENGTH);
            synchronized (txLock) {
                rxCipher = new AesCtr(Arrays.copyOfRange(okm, 0, SESSION_KEY_LENGTH), nonce2);
                txCipher = new AesCtr(Arrays.copyOfRange(okm, SESSION_KEY_LENGTH, 2 * SESSION_KEY_LENGTH), nonce2);
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new GeberitProtocolException("Key exchange failed: " + e.getMessage(), e);
        }

        link.sendReceiveReady();
        link.setAutoAck(true);
        established = true;
        logger.debug("Secure session established");
    }

    /**
     * Encrypts and sends one data-point frame.
     *
     * @param frame the data-point frame
     * @return the write future
     * @throws IllegalStateException if the handshake has not completed
     */
    public CompletableFuture<@Nullable Void> send(byte[] frame) {
        byte[] inner = frameInner(frame);
        synchronized (txLock) {
            AesCtr cipher = txCipher;
            if (!established || cipher == null) {
                throw new IllegalStateException("Secure session not established");
            }
            byte[] encrypted = cipher.process(inner);
            byte[] payload = new byte[encrypted.length + 1];
            payload[0] = TYPE_ENCRYPTED_DATA;
            System.arraycopy(encrypted, 0, payload, 1, encrypted.length);
            // encryption order and link sequence order must match, hence both under txLock
            return link.sendIFrame(payload);
        }
    }

    /**
     * Wraps a data-point frame as {@code 0x00 | COBS(frame | CRC) | 0x00}.
     *
     * @param frame the data-point frame
     * @return the inner framing
     */
    static byte[] frameInner(byte[] frame) {
        byte[] encoded = Cobs.encode(Crc16Kermit.append(frame));
        byte[] result = new byte[encoded.length + 2];
        System.arraycopy(encoded, 0, result, 1, encoded.length);
        return result;
    }

    @Override
    public void onUFrame(int control) {
        handshakeEvents.offer(new LinkEvent(true, control, new byte[0]));
    }

    @Override
    public void onIFrame(byte[] payload) {
        if (!established) {
            handshakeEvents.offer(new LinkEvent(false, 0, payload));
            return;
        }
        if (payload.length == 0 || (payload[0] & 0xFF) != TYPE_ENCRYPTED_DATA) {
            logger.debug("Ignoring unexpected security message after handshake: {}", HexFormat.of().formatHex(payload));
            return;
        }
        AesCtr cipher = rxCipher;
        if (cipher == null) {
            return;
        }
        byte[] plain;
        synchronized (cipher) {
            plain = cipher.process(Arrays.copyOfRange(payload, 1, payload.length));
        }
        for (byte[] frame : extractInnerFrames(plain)) {
            frameReceiver.accept(frame);
        }
    }

    private List<byte[]> extractInnerFrames(byte[] plain) {
        List<byte[]> frames = new ArrayList<>();
        synchronized (innerBuffer) {
            innerBuffer.write(plain, 0, plain.length);
            byte[] buffer = innerBuffer.toByteArray();
            int start = 0;
            for (int i = 0; i < buffer.length; i++) {
                if (buffer[i] != 0) {
                    continue;
                }
                if (i > start) {
                    byte[] decoded;
                    try {
                        decoded = Cobs.decode(Arrays.copyOfRange(buffer, start, i));
                    } catch (IllegalArgumentException e) {
                        logger.debug("Dropping inner frame with COBS error: {}", e.getMessage());
                        start = i + 1;
                        continue;
                    }
                    byte[] frame = Crc16Kermit.verifyAndStrip(decoded);
                    if (frame == null) {
                        logger.debug("Dropping inner frame with CRC mismatch: {}", HexFormat.of().formatHex(decoded));
                    } else {
                        frames.add(frame);
                    }
                }
                start = i + 1;
            }
            innerBuffer.reset();
            innerBuffer.write(buffer, start, buffer.length - start);
        }
        return frames;
    }

    private void awaitUFrame(int expectedControl, Duration timeout, String step)
            throws GeberitProtocolException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            LinkEvent event = pollEvent(deadline, step);
            if (event.uFrame() && event.control() == expectedControl) {
                return;
            }
            logger.debug("Discarding unexpected frame during {}", step);
        }
    }

    private byte[] awaitSecurityMessage(int expectedType, Duration timeout, String step)
            throws GeberitProtocolException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            LinkEvent event = pollEvent(deadline, step);
            byte[] payload = event.payload();
            if (!event.uFrame() && payload.length > 0 && (payload[0] & 0xFF) == expectedType) {
                return payload;
            }
            logger.debug("Discarding unexpected frame during {}", step);
        }
    }

    private LinkEvent pollEvent(long deadline, String step) throws GeberitProtocolException, InterruptedException {
        long remaining = deadline - System.nanoTime();
        LinkEvent event = remaining > 0 ? handshakeEvents.poll(remaining, TimeUnit.NANOSECONDS) : null;
        if (event == null) {
            throw new GeberitProtocolException("Timeout during handshake step: " + step);
        }
        return event;
    }
}
