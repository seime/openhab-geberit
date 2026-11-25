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

import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.ByteSink;

/**
 * Writes byte streams to a GATT characteristic in chunks, strictly one write at a time and in call order, without
 * blocking the caller. Each message is chained after the previous one; a failed message does not stop later ones.
 *
 * <p>
 * GATT writes always run on the given executor, never on the calling thread: callers hold protocol locks, and
 * Bluetooth bridges such as the ESPHome proxy take their own lock both when writing and when delivering
 * notifications. Calling the bridge while holding a protocol lock deadlocks (observed on hardware, see ADR-003).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class OrderedGattWriter implements ByteSink {

    private final Logger logger = LoggerFactory.getLogger(OrderedGattWriter.class);
    private final BluetoothDevice device;
    private final BluetoothCharacteristic characteristic;
    private final int chunkSize;
    private final Duration chunkTimeout;
    private final Executor executor;

    private CompletableFuture<@Nullable Void> tail = CompletableFuture.completedFuture(null);

    public OrderedGattWriter(BluetoothDevice device, BluetoothCharacteristic characteristic, int chunkSize,
            Duration chunkTimeout, Executor executor) {
        this.executor = executor;
        this.device = device;
        this.characteristic = characteristic;
        this.chunkSize = chunkSize;
        this.chunkTimeout = chunkTimeout;
    }

    @Override
    public synchronized CompletableFuture<@Nullable Void> write(byte[] data) {
        // start after the previous message, regardless of its outcome
        if (logger.isTraceEnabled()) {
            logger.trace("TX {}", HexFormat.of().formatHex(data));
        }
        CompletableFuture<@Nullable Void> message = tail.handle((result, error) -> null);
        for (int offset = 0; offset < data.length; offset += chunkSize) {
            byte[] chunk = Arrays.copyOfRange(data, offset, Math.min(data.length, offset + chunkSize));
            message = message.thenComposeAsync(ignored -> device.writeCharacteristic(characteristic, chunk)
                    .orTimeout(chunkTimeout.toMillis(), TimeUnit.MILLISECONDS), executor);
        }
        message = message.whenComplete((result, error) -> {
            if (error != null) {
                logger.debug("GATT write of {} bytes to {} failed: {}", data.length, characteristic.getUuid(),
                        error.toString());
            }
        });
        tail = message;
        return message;
    }
}
