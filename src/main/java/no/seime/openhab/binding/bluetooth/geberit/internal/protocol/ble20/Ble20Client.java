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

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * Client for the Geberit data-point protocol ("Ble20"). One request is outstanding at a time; the calling thread
 * blocks until the answer arrives or the timeout expires. Notifications are routed to a listener.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class Ble20Client {

    static final int CMD_INVENTORY = 0x00;
    static final int CMD_INVENTORY_COUNT = 0x01;
    static final int CMD_READ = 0x10;
    static final int CMD_READ_ANSWER = 0x11;
    static final int CMD_READ_ERROR = 0x12;
    static final int CMD_WRITE = 0x20;
    static final int CMD_WRITE_ACK = 0x21;
    static final int CMD_WRITE_ERROR = 0x22;
    static final int CMD_NOTIFY_ENABLE = 0x30;
    static final int CMD_NOTIFY_ACK = 0x32;
    static final int CMD_NOTIFY_ERROR = 0x33;
    static final int CMD_NOTIFY_DATA = 0x34;
    static final int CMD_EVENT_STORAGE_INVENTORY = 0x50;
    static final int CMD_EVENT_STORAGE_INVENTORY_COUNT = 0x51;
    static final int CMD_EVENT_STORAGE_INVENTORY_DATA = 0x52;
    static final int CMD_CAPABILITIES = 0xFD;
    static final int CMD_CAPABILITIES_ACK = 0xFE;

    /** Capability flag selecting the extended event storage inventory request. */
    static final int CAPABILITY_EXTENDED_EVENT_STORAGE = 0x04;

    /** Unlocks protected writes; never sent by this binding. */
    static final int CMD_UNLOCK = 0x40;

    /**
     * Data points that are never written: reset (62), factory reset (63), test mode (64), start bootloader (83),
     * restart
     * (153) and disable radio interfaces (373).
     */
    public static final Set<Integer> DESTRUCTIVE_DATA_POINTS = Set.of(62, 63, 64, 83, 153, 373);

    /**
     * Data points whose values are secrets and never logged: the pairing secret (the PIN printed inside the unit), the
     * access code, and the join, which carries the pairing secret.
     */
    static final Set<Integer> SECRET_DATA_POINTS = Set.of(12, 13, 543);

    private final Logger logger = LoggerFactory.getLogger(Ble20Client.class);
    private final Function<byte[], CompletableFuture<@Nullable Void>> sender;
    private final Duration requestTimeout;
    private final Duration inventoryTimeout;
    private final BlockingQueue<byte[]> responses = new LinkedBlockingQueue<>();
    private final ReentrantLock requestLock = new ReentrantLock();

    private volatile @Nullable BiConsumer<DataPointAddress, byte[]> notificationListener;
    private volatile boolean closed;

    /**
     * Creates a client.
     *
     * @param sender sends one frame to the device (encryption and framing included)
     * @param requestTimeout timeout of single requests
     * @param inventoryTimeout overall timeout of the inventory and event storage requests
     */
    public Ble20Client(Function<byte[], CompletableFuture<@Nullable Void>> sender, Duration requestTimeout,
            Duration inventoryTimeout) {
        this.sender = sender;
        this.requestTimeout = requestTimeout;
        this.inventoryTimeout = inventoryTimeout;
    }

    /**
     * Sets the listener for data-point notifications. It is called on the receiving thread and must not block.
     *
     * @param listener the listener, or {@code null} to remove it
     */
    public void setNotificationListener(@Nullable BiConsumer<DataPointAddress, byte[]> listener) {
        this.notificationListener = listener;
    }

    /**
     * Feeds a received frame. Called on the receiving thread.
     *
     * @param frame a decrypted data-point frame
     */
    public void onFrame(byte[] frame) {
        if (frame.length == 0) {
            return;
        }
        if (logger.isTraceEnabled()) {
            logger.trace("Ble20 <- {}", describeForLog(frame));
        }
        if ((frame[0] & 0xFF) == CMD_NOTIFY_DATA) {
            BiConsumer<DataPointAddress, byte[]> listener = notificationListener;
            try {
                DataPointAddress.Decoded decoded = DataPointAddress.decode(frame, 1);
                if (listener != null) {
                    listener.accept(decoded.address(), Arrays.copyOfRange(frame, decoded.nextOffset(), frame.length));
                }
            } catch (IllegalArgumentException e) {
                logger.debug("Dropping malformed notification {}", HexFormat.of().formatHex(frame));
            }
            return;
        }
        responses.offer(frame);
    }

    /**
     * Fails the current and all future requests.
     */
    public void close() {
        closed = true;
        // wake up a waiting request
        responses.offer(new byte[0]);
    }

    /**
     * Reads the device inventory.
     *
     * @return the inventory entries by data point id, in the order received
     * @throws GeberitProtocolException on timeout
     * @throws InterruptedException if interrupted
     */
    public Map<Integer, InventoryEntry> readInventory() throws GeberitProtocolException, InterruptedException {
        requestLock.lockInterruptibly();
        try {
            long deadline = deadline(inventoryTimeout);
            send(new byte[] { CMD_INVENTORY, 0x00 });
            byte[] countFrame = awaitFrame(f -> (f[0] & 0xFF) == CMD_INVENTORY_COUNT && f.length >= 3, deadline,
                    "inventory");
            int count = (int) ValueCodec.readUnsigned(countFrame, 1, 2);
            Map<Integer, InventoryEntry> inventory = new LinkedHashMap<>();
            for (int received = 0; received < count; received++) {
                byte[] frame = awaitFrame(f -> (f[0] & 0xFF) == InventoryEntry.COMMAND, deadline, "inventory");
                InventoryEntry entry = InventoryEntry.parse(frame);
                if (entry == null) {
                    logger.debug("Skipping malformed inventory entry {}", HexFormat.of().formatHex(frame));
                } else {
                    inventory.put(entry.dataPoint(), entry);
                }
            }
            logger.debug("Inventory complete: {} data points", inventory.size());
            return Collections.unmodifiableMap(inventory);
        } finally {
            requestLock.unlock();
        }
    }

    /**
     * Reads a data point.
     *
     * @param address the address
     * @return the raw value
     * @throws Ble20StatusException if the device answers with an error status
     * @throws GeberitProtocolException on timeout
     * @throws InterruptedException if interrupted
     */
    public byte[] read(DataPointAddress address) throws GeberitProtocolException, InterruptedException {
        requestLock.lockInterruptibly();
        try {
            long deadline = deadline(requestTimeout);
            send(concat(new byte[] { CMD_READ }, address.encode()));
            byte[] frame = awaitFrame(f -> isAnswerFor(f, address, CMD_READ_ANSWER, CMD_READ_ERROR), deadline,
                    "read of data point " + address);
            int valueOffset = DataPointAddress.decode(frame, 1).nextOffset();
            if ((frame[0] & 0xFF) == CMD_READ_ERROR) {
                int code = valueOffset < frame.length ? frame[valueOffset] & 0xFF : -1;
                throw new Ble20StatusException("Read", address, Status.fromCode(code));
            }
            return Arrays.copyOfRange(frame, valueOffset, frame.length);
        } finally {
            requestLock.unlock();
        }
    }

    /**
     * Reads the capability flags. A device that does not answer is treated as having no capabilities.
     *
     * @return the capability flags
     * @throws InterruptedException if interrupted
     * @throws GeberitProtocolException if the client is closed or sending fails
     */
    public int readCapabilities() throws GeberitProtocolException, InterruptedException {
        requestLock.lockInterruptibly();
        try {
            long deadline = deadline(requestTimeout);
            send(new byte[] { (byte) CMD_CAPABILITIES });
            try {
                byte[] frame = awaitFrame(f -> (f[0] & 0xFF) == CMD_CAPABILITIES_ACK, deadline, "capabilities");
                return frame.length > 1 ? frame[1] & 0xFF : 0;
            } catch (RequestTimeoutException e) {
                logger.debug("Capabilities request timed out, assuming none");
                return 0;
            }
        } finally {
            requestLock.unlock();
        }
    }

    /**
     * Requests the event storage inventory and discards its entries; the device expects this during session setup.
     * A timeout is logged and otherwise ignored.
     *
     * @param capabilities the capability flags
     * @throws InterruptedException if interrupted
     * @throws GeberitProtocolException if the client is closed or sending fails
     */
    public void drainEventStorageInventory(int capabilities) throws GeberitProtocolException, InterruptedException {
        requestLock.lockInterruptibly();
        try {
            long deadline = deadline(inventoryTimeout);
            send((capabilities & CAPABILITY_EXTENDED_EVENT_STORAGE) != 0
                    ? new byte[] { CMD_EVENT_STORAGE_INVENTORY, 0x01 }
                    : new byte[] { CMD_EVENT_STORAGE_INVENTORY });
            try {
                byte[] countFrame = awaitFrame(f -> (f[0] & 0xFF) == CMD_EVENT_STORAGE_INVENTORY_COUNT, deadline,
                        "event storage inventory");
                int count = countFrame.length >= 3 ? (int) ValueCodec.readUnsigned(countFrame, 1, 2) : 0;
                for (int i = 0; i < count; i++) {
                    awaitFrame(f -> (f[0] & 0xFF) == CMD_EVENT_STORAGE_INVENTORY_DATA, deadline,
                            "event storage inventory");
                }
                logger.debug("Event storage inventory drained ({} entries)", count);
            } catch (RequestTimeoutException e) {
                logger.debug("Event storage inventory timed out, continuing");
            }
        } finally {
            requestLock.unlock();
        }
    }

    /**
     * Writes a data point.
     *
     * @param address the address
     * @param value the encoded value
     * @throws Ble20StatusException if the device answers with an error status
     * @throws GeberitProtocolException on timeout
     * @throws InterruptedException if interrupted
     */
    public void write(DataPointAddress address, byte[] value) throws GeberitProtocolException, InterruptedException {
        if (DESTRUCTIVE_DATA_POINTS.contains(address.dataPoint())) {
            throw new GeberitProtocolException("Refusing to write destructive data point " + address.dataPoint());
        }
        byte[] answer = request(concat(new byte[] { CMD_WRITE }, concat(address.encode(), value)), address,
                CMD_WRITE_ACK, CMD_WRITE_ERROR, "write");
        if ((answer[0] & 0xFF) == CMD_WRITE_ERROR) {
            throw new Ble20StatusException("Write", address, statusOf(answer));
        }
    }

    /**
     * Enables notifications for a data point.
     *
     * @param address the address
     * @throws Ble20StatusException if the device answers with an error status
     * @throws GeberitProtocolException on timeout
     * @throws InterruptedException if interrupted
     */
    public void enableNotification(DataPointAddress address) throws GeberitProtocolException, InterruptedException {
        byte[] answer = request(concat(new byte[] { CMD_NOTIFY_ENABLE }, address.encode()), address, CMD_NOTIFY_ACK,
                CMD_NOTIFY_ERROR, "notify enable");
        if ((answer[0] & 0xFF) == CMD_NOTIFY_ERROR) {
            throw new Ble20StatusException("Notify enable", address, statusOf(answer));
        }
    }

    private byte[] request(byte[] frame, DataPointAddress address, int successCommand, int errorCommand,
            String operation) throws GeberitProtocolException, InterruptedException {
        requestLock.lockInterruptibly();
        try {
            long deadline = deadline(requestTimeout);
            send(frame);
            return awaitFrame(f -> isAnswerFor(f, address, successCommand, errorCommand), deadline,
                    operation + " of data point " + address);
        } finally {
            requestLock.unlock();
        }
    }

    private static Status statusOf(byte[] errorFrame) {
        int offset = DataPointAddress.decode(errorFrame, 1).nextOffset();
        return Status.fromCode(offset < errorFrame.length ? errorFrame[offset] & 0xFF : -1);
    }

    private static boolean isAnswerFor(byte[] frame, DataPointAddress address, int successCommand, int errorCommand) {
        int command = frame[0] & 0xFF;
        if (command != successCommand && command != errorCommand) {
            return false;
        }
        try {
            return DataPointAddress.decode(frame, 1).address().equals(address);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void send(byte[] frame) throws GeberitProtocolException {
        if (closed) {
            throw new GeberitProtocolException("Session closed");
        }
        if ((frame[0] & 0xFF) == CMD_UNLOCK) {
            throw new GeberitProtocolException("Refusing to send the unlock command");
        }
        responses.clear();
        if (logger.isTraceEnabled()) {
            logger.trace("Ble20 -> {}", describeForLog(frame));
        }
        try {
            sender.apply(frame);
        } catch (IllegalStateException e) {
            throw new GeberitProtocolException("Sending failed: " + e.getMessage(), e);
        }
    }

    /**
     * Formats a frame for the log, leaving out the value of writes, read answers and notifications of
     * {@link #SECRET_DATA_POINTS}.
     *
     * @param frame the frame
     * @return hex text
     */
    static String describeForLog(byte[] frame) {
        int command = frame[0] & 0xFF;
        if ((command == CMD_WRITE || command == CMD_READ_ANSWER || command == CMD_NOTIFY_DATA) && frame.length > 1) {
            DataPointAddress.Decoded decoded = DataPointAddress.decode(frame, 1);
            if (SECRET_DATA_POINTS.contains(decoded.address().dataPoint())) {
                return HexFormat.of().formatHex(frame, 0, decoded.nextOffset()) + " <"
                        + (frame.length - decoded.nextOffset()) + " bytes not logged>";
            }
        }
        return HexFormat.of().formatHex(frame);
    }

    private byte[] awaitFrame(Predicate<byte[]> matcher, long deadline, String operation)
            throws GeberitProtocolException, InterruptedException {
        while (true) {
            if (closed) {
                throw new GeberitProtocolException("Session closed");
            }
            long remaining = deadline - System.nanoTime();
            byte[] frame = remaining > 0 ? responses.poll(remaining, TimeUnit.NANOSECONDS) : null;
            if (frame == null) {
                throw new RequestTimeoutException("Timeout waiting for " + operation);
            }
            if (frame.length > 0 && matcher.test(frame)) {
                return frame;
            }
            if (frame.length > 0) {
                logger.trace("Skipping unrelated frame {}", HexFormat.of().formatHex(frame));
            }
        }
    }

    private static long deadline(Duration timeout) {
        return System.nanoTime() + timeout.toNanos();
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    /**
     * A request was not answered in time.
     */
    public static class RequestTimeoutException extends GeberitProtocolException {
        private static final long serialVersionUID = 1L;

        public RequestTimeoutException(String message) {
            super(message);
        }
    }
}
