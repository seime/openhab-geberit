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

import static no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BaseBluetoothDevice;
import org.openhab.binding.bluetooth.BluetoothAdapter;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.binding.bluetooth.BluetoothDescriptor;
import org.openhab.binding.bluetooth.BluetoothService;
import org.openhab.binding.bluetooth.notification.BluetoothConnectionStatusNotification;

import no.seime.openhab.binding.bluetooth.geberit.internal.simulator.DeviceSimulator;

/**
 * Bluetooth device backed by a {@link DeviceSimulator}. Writes and notifications run on separate single threads, as
 * with a real Bluetooth bridge.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class FakeBluetoothDevice extends BaseBluetoothDevice {

    private final BluetoothCharacteristic writeCharacteristic = new BluetoothCharacteristic(CHARACTERISTIC_WRITE, 1);
    private final BluetoothCharacteristic notifyCharacteristic = new BluetoothCharacteristic(CHARACTERISTIC_NOTIFY, 2);
    private final ExecutorService toDevice = Executors.newSingleThreadExecutor();
    private final ExecutorService toClient = Executors.newSingleThreadExecutor();
    private final DeviceSimulator simulator = new DeviceSimulator(this::deliverToClient);
    private final AtomicInteger connectCount = new AtomicInteger();
    private final AtomicInteger disconnectCount = new AtomicInteger();
    private final List<byte[]> writes = new CopyOnWriteArrayList<>();

    /** Like the ESPHome proxy: one lock taken both for writes and while delivering notifications. */
    private final Object stackLock = new Object();
    private volatile boolean reachable = true;
    private volatile boolean provideDataChannel = true;
    private volatile @Nullable CountDownLatch connectGate;

    public FakeBluetoothDevice(BluetoothAdapter adapter, BluetoothAddress address) {
        super(adapter, address);
    }

    public DeviceSimulator getSimulator() {
        return simulator;
    }

    public int getConnectCount() {
        return connectCount.get();
    }

    public int getDisconnectCount() {
        return disconnectCount.get();
    }

    public List<byte[]> getWrites() {
        return writes;
    }

    public void setReachable(boolean reachable) {
        this.reachable = reachable;
    }

    public void setProvideDataChannel(boolean provide) {
        this.provideDataChannel = provide;
    }

    /** Makes {@link #connect()} block until the latch is released. */
    public void setConnectGate(@Nullable CountDownLatch gate) {
        this.connectGate = gate;
    }

    /** Simulates the device dropping the connection. */
    public void dropConnection() {
        toClient.execute(() -> changeState(ConnectionState.DISCONNECTED));
    }

    public void shutdown() {
        toDevice.shutdownNow();
        toClient.shutdownNow();
    }

    private void changeState(ConnectionState state) {
        connectionState = state;
        notifyListeners(BluetoothEventType.CONNECTION_STATE, new BluetoothConnectionStatusNotification(state));
    }

    private void deliverToClient(byte[] data) {
        toClient.execute(() -> {
            synchronized (stackLock) {
                notifyListeners(BluetoothEventType.CHARACTERISTIC_UPDATED, notifyCharacteristic, data);
            }
        });
    }

    @Override
    public boolean connect() {
        connectCount.incrementAndGet();
        CountDownLatch gate = connectGate;
        if (gate != null) {
            try {
                gate.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        if (!reachable) {
            return false;
        }
        toClient.execute(() -> changeState(ConnectionState.CONNECTED));
        return true;
    }

    @Override
    public boolean disconnect() {
        disconnectCount.incrementAndGet();
        toClient.execute(() -> changeState(ConnectionState.DISCONNECTED));
        return true;
    }

    @Override
    public boolean discoverServices() {
        toClient.execute(() -> {
            if (provideDataChannel) {
                BluetoothService service = new BluetoothService(SERVICE_DATA_CHANNEL);
                service.addCharacteristic(writeCharacteristic);
                service.addCharacteristic(notifyCharacteristic);
                addService(service);
            }
            notifyListeners(BluetoothEventType.SERVICES_DISCOVERED);
        });
        return true;
    }

    @Override
    public CompletableFuture<byte[]> readCharacteristic(BluetoothCharacteristic characteristic) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("read not simulated"));
    }

    @Override
    public CompletableFuture<@Nullable Void> writeCharacteristic(BluetoothCharacteristic characteristic, byte[] value) {
        byte[] copy = value.clone();
        synchronized (stackLock) {
            writes.add(copy);
            return CompletableFuture.runAsync(() -> simulator.onBytesFromClient(copy), toDevice);
        }
    }

    @Override
    public boolean isNotifying(BluetoothCharacteristic characteristic) {
        return false;
    }

    @Override
    public CompletableFuture<@Nullable Void> enableNotifications(BluetoothCharacteristic characteristic) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<@Nullable Void> disableNotifications(BluetoothCharacteristic characteristic) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public boolean enableNotifications(BluetoothDescriptor descriptor) {
        return false;
    }

    @Override
    public boolean disableNotifications(BluetoothDescriptor descriptor) {
        return false;
    }
}
