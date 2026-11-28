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
package no.seime.openhab.binding.bluetooth.geberit.internal.simulator;

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.Cobs;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.Crc16Kermit;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.LinkLayer;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security.AesCmac;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security.AesCtr;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security.Hkdf;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security.X25519;

/**
 * Simulates the device side of the Geberit protocol: link setup, secure handshake, encryption and a data-point store
 * with inventory. Bytes from the client are fed with {@link #onBytesFromClient(byte[])}; answers go to the
 * configured consumer. Built from the protocol specification, independent of the client-side classes except the
 * shared primitives.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class DeviceSimulator implements LinkLayer.Listener {

    private static final byte[] PSK_IKM = HexFormat.of().parseHex("d1218a89f60ac2942d442079745097be");

    private final LinkLayer link;
    private final Map<DataPointAddress, byte[]> values = new ConcurrentHashMap<>();
    private final List<byte[]> inventoryEntries = new ArrayList<>();
    private final List<byte[]> receivedRequests = new CopyOnWriteArrayList<>();
    private final SecureRandom random = new SecureRandom();

    private volatile int silentOnSecurityType = -1;
    private volatile boolean corruptServerCmac;
    private volatile boolean shortNonceResponse;
    private volatile boolean answerCapabilities = true;
    private volatile boolean answerReads = true;
    private final Map<Integer, Integer> writeErrors = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> notifyErrors = new ConcurrentHashMap<>();
    private final Map<Integer, WriteReaction> writeReactions = new ConcurrentHashMap<>();

    /** Reaction of the simulated device to an accepted write, e.g. notifying a progress data point. */
    @FunctionalInterface
    public interface WriteReaction {
        void accept(byte[] value) throws GeneralSecurityException;
    }

    private final List<DataPointAddress> notificationsEnabled = new CopyOnWriteArrayList<>();
    private final List<byte[]> writes = new CopyOnWriteArrayList<>();

    private byte[] nonce1 = new byte[16];
    private byte[] nonce2 = new byte[16];
    private byte @Nullable [] psk;
    private @Nullable AesCtr txCipher;
    private @Nullable AesCtr rxCipher;
    private final ByteArrayOutputStream innerBuffer = new ByteArrayOutputStream();

    /**
     * Creates a simulator.
     *
     * @param toClient receives bytes the device sends
     */
    public DeviceSimulator(Consumer<byte[]> toClient) {
        this.link = new LinkLayer(data -> {
            toClient.accept(data);
            return CompletableFuture.completedFuture(null);
        }, this);
    }

    /**
     * Adds a scalar data point with a value and an inventory entry.
     */
    public DeviceSimulator withDataPoint(int dataPoint, int dataType, int behavior, byte[] value) {
        return withDataPoint(dataPoint, dataType, behavior, 0, 255, value);
    }

    /**
     * Adds a scalar data point with range, value and inventory entry; an empty value makes it write-only.
     */
    public DeviceSimulator withDataPoint(int dataPoint, int dataType, int behavior, long min, long max, byte[] value) {
        if (value.length > 0) {
            values.put(DataPointAddress.of(dataPoint), value);
        }
        byte[] address = DataPointAddress.of(dataPoint).encode();
        byte[] entry = new byte[1 + address.length + 11];
        entry[0] = 0x02;
        System.arraycopy(address, 0, entry, 1, address.length);
        int offset = 1 + address.length;
        entry[offset] = 1; // version
        entry[offset + 1] = (byte) dataType;
        for (int i = 0; i < 4; i++) {
            entry[offset + 2 + i] = (byte) (min >>> (8 * i));
            entry[offset + 6 + i] = (byte) (max >>> (8 * i));
        }
        entry[offset + 10] = (byte) behavior;
        inventoryEntries.add(entry);
        return this;
    }

    /**
     * Adds a value that is readable but not listed in the inventory.
     */
    public DeviceSimulator withValue(int dataPoint, byte[] value) {
        values.put(DataPointAddress.of(dataPoint), value);
        return this;
    }

    /** Whether to answer read requests. */
    public void setAnswerReads(boolean answer) {
        answerReads = answer;
    }

    /** Answer writes of a data point with an error status. */
    public void setWriteError(int dataPoint, int status) {
        writeErrors.put(dataPoint, status);
    }

    /** Runs a reaction after each accepted write to a data point. */
    public void onWrite(int dataPoint, WriteReaction reaction) {
        writeReactions.put(dataPoint, reaction);
    }

    /** Answer notify-enable requests of a data point with an error status. */
    public void setNotifyError(int dataPoint, int status) {
        notifyErrors.put(dataPoint, status);
    }

    /** Changes a stored value without notifying. */
    public void setValue(int dataPoint, byte[] value) {
        values.put(DataPointAddress.of(dataPoint), value);
    }

    /** @return the stored value of a data point */
    public byte @Nullable [] getValue(int dataPoint) {
        return values.get(DataPointAddress.of(dataPoint));
    }

    /** @return the addresses notifications were enabled for */
    public List<DataPointAddress> getNotificationsEnabled() {
        return notificationsEnabled;
    }

    /** @return the write requests received (command byte stripped: address and value) */
    public List<byte[]> getWrites() {
        return writes;
    }

    /** @return the number of read requests received for a data point */
    public long countReads(int dataPoint) {
        byte[] address = DataPointAddress.of(dataPoint).encode();
        return receivedRequests.stream()
                .filter(r -> r.length == 3 && (r[0] & 0xFF) == 0x10 && r[1] == address[0] && r[2] == address[1])
                .count();
    }

    /** Do not answer the security message of the given type. */
    public void setSilentOnSecurityType(int type) {
        silentOnSecurityType = type;
    }

    /** Send a wrong CMAC in the key exchange response. */
    public void setCorruptServerCmac(boolean corrupt) {
        corruptServerCmac = corrupt;
    }

    /** Send a nonce response that is too short. */
    public void setShortNonceResponse(boolean shortResponse) {
        shortNonceResponse = shortResponse;
    }

    /** Whether to answer the capabilities request. */
    public void setAnswerCapabilities(boolean answer) {
        answerCapabilities = answer;
    }

    /**
     * @return the data-point requests received so far (decrypted)
     */
    public List<byte[]> getReceivedRequests() {
        return receivedRequests;
    }

    /**
     * Feeds bytes written by the client.
     */
    public synchronized void onBytesFromClient(byte[] data) {
        link.onBytes(data);
    }

    @Override
    public void onUFrame(int control) {
        if (control == LinkLayer.uControl(LinkLayer.U_TYPE_SABM)) {
            link.reset();
            txCipher = null;
            rxCipher = null;
            link.sendUFrame(LinkLayer.U_TYPE_UA);
        }
    }

    @Override
    public void onIFrame(byte[] payload) {
        if (payload.length == 0) {
            return;
        }
        int type = payload[0] & 0xFF;
        if (type == silentOnSecurityType) {
            return;
        }
        try {
            switch (type) {
                case 0x00 -> link.sendIFrame(new byte[] { 0x01, 0, 0, 0, 0, 0, 0x01 });
                case 0x10 -> sendNonces();
                case 0x12 -> keyExchange(payload);
                case 0x20 -> handleEncrypted(payload);
                default -> {
                    // ignored
                }
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private void sendNonces() throws GeneralSecurityException {
        random.nextBytes(nonce1);
        random.nextBytes(nonce2);
        psk = Hkdf.derive(PSK_IKM, nonce1, new byte[0], 16);
        if (shortNonceResponse) {
            byte[] shortResponse = new byte[20];
            shortResponse[0] = 0x11;
            link.sendIFrame(shortResponse);
            return;
        }
        byte[] response = new byte[35];
        response[0] = 0x11;
        System.arraycopy(nonce1, 0, response, 1, 16);
        System.arraycopy(nonce2, 0, response, 17, 16);
        response[33] = 0x01;
        link.sendIFrame(response);
    }

    private void keyExchange(byte[] request) throws GeneralSecurityException {
        byte[] key = psk;
        if (key == null || request.length < 49) {
            return;
        }
        byte[] clientPublic = Arrays.copyOfRange(request, 1, 33);
        byte[] clientCmac = Arrays.copyOfRange(request, 33, 49);
        if (!MessageDigest.isEqual(clientCmac, AesCmac.compute(key, clientPublic))) {
            return;
        }
        X25519.RawKeyPair serverKeys = X25519.generate();
        byte[] cmac = AesCmac.compute(key, serverKeys.publicKey());
        if (corruptServerCmac) {
            cmac[0] ^= 0x01;
        }
        byte[] response = new byte[49];
        response[0] = 0x13;
        System.arraycopy(serverKeys.publicKey(), 0, response, 1, 32);
        System.arraycopy(cmac, 0, response, 33, 16);

        byte[] shared = X25519.sharedSecret(serverKeys.privateKey(), clientPublic);
        byte[] okm = Hkdf.derive(shared, nonce1, new byte[0], 32);
        // the device encrypts with the client's receive key and decrypts with the client's transmit key
        txCipher = new AesCtr(Arrays.copyOfRange(okm, 0, 16), nonce2);
        rxCipher = new AesCtr(Arrays.copyOfRange(okm, 16, 32), nonce2);
        link.sendIFrame(response);
        link.setAutoAck(true);
    }

    private void handleEncrypted(byte[] payload) throws GeneralSecurityException {
        AesCtr cipher = rxCipher;
        if (cipher == null) {
            return;
        }
        innerBuffer.write(cipher.process(Arrays.copyOfRange(payload, 1, payload.length)), 0, payload.length - 1);
        byte[] buffer = innerBuffer.toByteArray();
        int start = 0;
        for (int i = 0; i < buffer.length; i++) {
            if (buffer[i] == 0) {
                if (i > start) {
                    byte[] frame = Crc16Kermit.verifyAndStrip(Cobs.decode(Arrays.copyOfRange(buffer, start, i)));
                    if (frame != null) {
                        receivedRequests.add(frame);
                        handleRequest(frame);
                    }
                }
                start = i + 1;
            }
        }
        innerBuffer.reset();
        innerBuffer.write(buffer, start, buffer.length - start);
    }

    private void handleRequest(byte[] frame) throws GeneralSecurityException {
        int command = frame[0] & 0xFF;
        switch (command) {
            case 0x00 -> {
                int count = inventoryEntries.size();
                sendFrame(new byte[] { 0x01, (byte) (count & 0xFF), (byte) (count >> 8) });
                for (byte[] entry : inventoryEntries) {
                    sendFrame(entry);
                }
            }
            case 0x10 -> {
                if (!answerReads && (frame[1] != 0 || frame[2] != 0) && (frame[1] != 1 || frame[2] != 0)) {
                    return;
                }
                DataPointAddress.Decoded decoded = DataPointAddress.decode(frame, 1);
                byte[] address = Arrays.copyOfRange(frame, 1, decoded.nextOffset());
                byte[] value = values.get(decoded.address());
                if (value == null) {
                    sendFrame(concat(new byte[] { 0x12 }, address, new byte[] { 0x01 }));
                } else {
                    sendFrame(concat(new byte[] { 0x11 }, address, value));
                }
            }
            case 0x20 -> {
                DataPointAddress.Decoded decoded = DataPointAddress.decode(frame, 1);
                byte[] address = Arrays.copyOfRange(frame, 1, decoded.nextOffset());
                writes.add(Arrays.copyOfRange(frame, 1, frame.length));
                Integer error = writeErrors.get(decoded.address().dataPoint());
                if (error != null) {
                    sendFrame(concat(new byte[] { 0x22 }, address, new byte[] { error.byteValue() }));
                } else {
                    byte[] value = Arrays.copyOfRange(frame, decoded.nextOffset(), frame.length);
                    if (value.length > 0) {
                        values.put(decoded.address(), value);
                    }
                    sendFrame(concat(new byte[] { 0x21 }, address));
                    WriteReaction reaction = writeReactions.get(decoded.address().dataPoint());
                    if (reaction != null) {
                        reaction.accept(value);
                    }
                }
            }
            case 0x30 -> {
                DataPointAddress.Decoded decoded = DataPointAddress.decode(frame, 1);
                byte[] address = Arrays.copyOfRange(frame, 1, decoded.nextOffset());
                Integer error = notifyErrors.get(decoded.address().dataPoint());
                if (error != null) {
                    sendFrame(concat(new byte[] { 0x33 }, address, new byte[] { error.byteValue() }));
                } else {
                    notificationsEnabled.add(decoded.address());
                    sendFrame(concat(new byte[] { 0x32 }, address));
                }
            }
            case 0xFD -> {
                if (answerCapabilities) {
                    sendFrame(new byte[] { (byte) 0xFE, 0x00 });
                }
            }
            case 0x50 -> sendFrame(new byte[] { 0x51, 0x00, 0x00 });
            default -> {
                // ignored
            }
        }
    }

    /**
     * Changes a value and sends a notification for it.
     */
    public void notifyValue(int dataPoint, byte[] value) throws GeneralSecurityException {
        values.put(DataPointAddress.of(dataPoint), value);
        // like the real device, address scalar data points with instance 0 in notifications
        sendFrame(concat(new byte[] { 0x34 }, DataPointAddress.of(dataPoint, 0).encode(), value));
    }

    /**
     * Sends a data-point frame to the client, e.g. a notification.
     */
    public synchronized void sendFrame(byte[] frame) throws GeneralSecurityException {
        AesCtr cipher = txCipher;
        if (cipher == null) {
            throw new IllegalStateException("No session");
        }
        byte[] encoded = Cobs.encode(Crc16Kermit.append(frame));
        byte[] inner = new byte[encoded.length + 2];
        System.arraycopy(encoded, 0, inner, 1, encoded.length);
        link.sendIFrame(concat(new byte[] { 0x20 }, cipher.process(inner)));
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }
}
