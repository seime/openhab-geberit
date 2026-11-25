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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.builder.BridgeBuilder;

import no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.LinkLayer;

/**
 * Tests for {@link OrderedGattWriter} (ADR-003).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
@Timeout(value = 20, unit = TimeUnit.SECONDS)
class OrderedGattWriterTest {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    /** Device that, like the ESPHome proxy, takes one lock for writes and while delivering notifications. */
    private static class LockingDevice extends FakeBluetoothDevice {
        final Object stackLock = new Object();
        final List<byte[]> written = new CopyOnWriteArrayList<>();
        volatile @Nullable CountDownLatch writeEntered;

        LockingDevice(FakeBluetoothAdapter adapter) {
            super(adapter, new BluetoothAddress("AA:BB:CC:DD:EE:FF"));
        }

        @Override
        public CompletableFuture<@Nullable Void> writeCharacteristic(BluetoothCharacteristic characteristic,
                byte[] value) {
            CountDownLatch entered = writeEntered;
            if (entered != null) {
                entered.countDown();
            }
            synchronized (stackLock) {
                written.add(value.clone());
                return CompletableFuture.completedFuture(null);
            }
        }
    }

    private LockingDevice createDevice() {
        ThingTypeUID bridgeType = new ThingTypeUID("bluetooth", "esphome");
        Bridge bridge = BridgeBuilder.create(bridgeType, new ThingUID(bridgeType, "proxy")).build();
        return new LockingDevice(new FakeBluetoothAdapter(bridge, new BluetoothAddress("00:00:00:00:00:01")));
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
        threads.shutdownNow();
    }

    @Test
    void whenMessageIsLongerThanChunkSizeThenItIsWrittenInOrderedChunks() throws Exception {
        // Arrange
        LockingDevice device = createDevice();
        OrderedGattWriter writer = new OrderedGattWriter(device,
                new BluetoothCharacteristic(GeberitBindingConstants.CHARACTERISTIC_WRITE, 46), 20,
                Duration.ofSeconds(1), executor);
        byte[] message = new byte[45];
        for (int i = 0; i < message.length; i++) {
            message[i] = (byte) i;
        }

        // Act
        writer.write(message).get(2, TimeUnit.SECONDS);

        // Assert
        assertEquals(List.of(20, 20, 5), device.written.stream().map(w -> w.length).toList());
        assertEquals(20, device.written.get(1)[0]);
    }

    @Test
    void whenNotificationArrivesWhileSendingThenNoDeadlockOccurs() throws Exception {
        // Arrange: the notification thread holds the stack lock; the sender holds the link lock and writes
        LockingDevice device = createDevice();
        OrderedGattWriter writer = new OrderedGattWriter(device,
                new BluetoothCharacteristic(GeberitBindingConstants.CHARACTERISTIC_WRITE, 46), 20,
                Duration.ofSeconds(1), executor);
        LinkLayer link = new LinkLayer(writer, new LinkLayer.Listener() {
            @Override
            public void onUFrame(int control) {
            }

            @Override
            public void onIFrame(byte[] payload) {
            }
        });
        link.setAutoAck(true);
        CountDownLatch notificationHoldsLock = new CountDownLatch(1);
        CountDownLatch writeEntered = new CountDownLatch(1);
        device.writeEntered = writeEntered;

        // Act
        var notification = threads.submit(() -> {
            synchronized (device.stackLock) {
                notificationHoldsLock.countDown();
                writeEntered.await(2, TimeUnit.SECONDS);
                // the received I-frame makes the link layer send an acknowledgement
                link.onBytes(LinkLayer.encodeFrame(0x00, new byte[] { 0x42 }));
            }
            return null;
        });
        assertTrue(notificationHoldsLock.await(2, TimeUnit.SECONDS));
        var sender = threads.submit(() -> link.sendIFrame(new byte[] { 0x01 }));

        // Assert
        notification.get(5, TimeUnit.SECONDS);
        sender.get(5, TimeUnit.SECONDS);
    }
}
