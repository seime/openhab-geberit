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

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.ByteSink;

/**
 * Connects a client to a {@link DeviceSimulator} asynchronously, with one ordered thread per direction, like a
 * Bluetooth stack delivering writes and notifications on its own threads. Notifications are split into chunks of
 * 20 bytes to exercise reassembly.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class LoopbackTransport implements ByteSink, AutoCloseable {

    private static final int NOTIFICATION_SIZE = 20;

    private final ExecutorService toDevice = Executors.newSingleThreadExecutor();
    private final ExecutorService toClient = Executors.newSingleThreadExecutor();
    private final DeviceSimulator simulator;
    private volatile Consumer<byte[]> clientReceiver = data -> {
    };

    public LoopbackTransport() {
        this.simulator = new DeviceSimulator(this::deliverToClient);
    }

    /**
     * @return the simulated device
     */
    public DeviceSimulator getSimulator() {
        return simulator;
    }

    /**
     * Sets where notifications to the client go.
     *
     * @param receiver the client receiver
     */
    public void setClientReceiver(Consumer<byte[]> receiver) {
        this.clientReceiver = receiver;
    }

    @Override
    public CompletableFuture<@Nullable Void> write(byte[] data) {
        byte[] copy = data.clone();
        return CompletableFuture.runAsync(() -> simulator.onBytesFromClient(copy), toDevice);
    }

    private void deliverToClient(byte[] data) {
        for (int offset = 0; offset < data.length; offset += NOTIFICATION_SIZE) {
            byte[] chunk = Arrays.copyOfRange(data, offset, Math.min(data.length, offset + NOTIFICATION_SIZE));
            toClient.execute(() -> clientReceiver.accept(chunk));
        }
    }

    @Override
    public void close() {
        toDevice.shutdownNow();
        toClient.shutdownNow();
    }
}
