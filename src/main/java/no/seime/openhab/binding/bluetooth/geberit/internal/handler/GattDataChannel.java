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

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.BluetoothDevice.ConnectionState;
import org.openhab.binding.bluetooth.BluetoothService;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * GATT plumbing of the Geberit data channel, shared by the Thing handler and the discovery probe: connecting,
 * locating the write and notify characteristics, enabling notifications and creating the ordered writer.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class GattDataChannel {

    private static final int WRITE_CHUNK_SIZE = 20;
    private static final Duration WRITE_CHUNK_TIMEOUT = Duration.ofSeconds(5);

    private final BluetoothCharacteristic writeCharacteristic;
    private final BluetoothCharacteristic notifyCharacteristic;

    private GattDataChannel(BluetoothCharacteristic writeCharacteristic, BluetoothCharacteristic notifyCharacteristic) {
        this.writeCharacteristic = writeCharacteristic;
        this.notifyCharacteristic = notifyCharacteristic;
    }

    /**
     * Connects to the device and discovers its services, unless already done.
     *
     * @param device the device
     * @param connectTimeout maximum wait for the connection
     * @param discoveryTimeout maximum wait for service discovery
     * @throws GeberitProtocolException if connecting or service discovery fails
     * @throws InterruptedException if interrupted
     */
    public static void connect(BluetoothDevice device, Duration connectTimeout, Duration discoveryTimeout)
            throws GeberitProtocolException, InterruptedException {
        if (device.getConnectionState() != ConnectionState.CONNECTED) {
            if (!device.connect()) {
                throw new GeberitProtocolException("Failed to start connecting");
            }
            if (!device.awaitConnection(connectTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new GeberitProtocolException("Connection timeout");
            }
        }
        if (!device.isServicesDiscovered()) {
            device.discoverServices();
            if (!device.awaitServiceDiscovery(discoveryTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new GeberitProtocolException("Service discovery timeout");
            }
        }
    }

    /**
     * Locates the data channel characteristics of a connected device.
     *
     * @param device the device, with services discovered
     * @return the data channel
     * @throws GeberitProtocolException if the device has no Geberit data channel
     */
    public static GattDataChannel find(BluetoothDevice device) throws GeberitProtocolException {
        BluetoothService service = device.getServices(SERVICE_DATA_CHANNEL);
        BluetoothCharacteristic write = service == null ? null : service.getCharacteristic(CHARACTERISTIC_WRITE);
        BluetoothCharacteristic notify = service == null ? null : service.getCharacteristic(CHARACTERISTIC_NOTIFY);
        if (write == null || notify == null) {
            throw new GeberitProtocolException("Geberit data channel service not found");
        }
        return new GattDataChannel(write, notify);
    }

    /**
     * @param characteristic a characteristic that reported a value
     * @return true if it is the data channel notify characteristic
     */
    public static boolean isNotifyCharacteristic(BluetoothCharacteristic characteristic) {
        return CHARACTERISTIC_NOTIFY.equals(characteristic.getUuid());
    }

    /**
     * Creates the writer that sends session bytes to the device.
     *
     * @param device the device
     * @param executor executor running the GATT writes, see {@link OrderedGattWriter}
     * @return the writer
     */
    public OrderedGattWriter createWriter(BluetoothDevice device, Executor executor) {
        return new OrderedGattWriter(device, writeCharacteristic, WRITE_CHUNK_SIZE, WRITE_CHUNK_TIMEOUT, executor);
    }

    /**
     * Enables notifications on the notify characteristic.
     *
     * @param device the device
     * @param timeout maximum wait
     * @throws GeberitProtocolException if enabling fails
     * @throws InterruptedException if interrupted
     */
    public void enableNotifications(BluetoothDevice device, Duration timeout)
            throws GeberitProtocolException, InterruptedException {
        try {
            device.enableNotifications(notifyCharacteristic).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new GeberitProtocolException("Enabling notifications failed", e);
        }
    }

    /**
     * @return the notify characteristic
     */
    public BluetoothCharacteristic getNotifyCharacteristic() {
        return notifyCharacteristic;
    }
}
