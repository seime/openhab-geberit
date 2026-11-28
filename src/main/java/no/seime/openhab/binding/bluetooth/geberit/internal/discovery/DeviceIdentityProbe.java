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
package no.seime.openhab.binding.bluetooth.geberit.internal.discovery;

import static no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothAdapter;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.binding.bluetooth.BluetoothCharacteristic.GattCharacteristic;
import org.openhab.binding.bluetooth.BluetoothDescriptor;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.BluetoothDevice.ConnectionState;
import org.openhab.binding.bluetooth.BluetoothDeviceListener;
import org.openhab.binding.bluetooth.notification.BluetoothConnectionStatusNotification;
import org.openhab.binding.bluetooth.notification.BluetoothScanNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.handler.DuoFreshHandler;
import no.seime.openhab.binding.bluetooth.geberit.internal.handler.GattDataChannel;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession.SessionInfo;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession.Timeouts;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20Client;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;

/**
 * Reads the identity of a Geberit device during discovery: connects, opens a secure session, reads series, variant,
 * device numbers and the user-defined name, then disconnects again if it connected.
 *
 * <p>
 * The user-defined name is taken from DP 16 and, failing that, from a non-generic GATT Device Name (0x2A00).
 * DP 16 is read even when the inventory does not list it; a device without it answers with a status error.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class DeviceIdentityProbe {

    /** Session timeouts used during discovery. */
    public static final Timeouts DEFAULT_TIMEOUTS = new Timeouts(Duration.ofSeconds(5), Duration.ofSeconds(5),
            Duration.ofSeconds(20));

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration SERVICE_DISCOVERY_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration NOTIFY_ENABLE_TIMEOUT = Duration.ofSeconds(10);
    private static final long GAP_READ_TIMEOUT_SECONDS = 3;

    private final Logger logger = LoggerFactory.getLogger(DeviceIdentityProbe.class);
    private final Executor executor;
    private final Timeouts timeouts;

    /**
     * @param executor executor for GATT writes
     * @param timeouts session timeouts
     */
    public DeviceIdentityProbe(Executor executor, Timeouts timeouts) {
        this.executor = executor;
        this.timeouts = timeouts;
    }

    /**
     * Reads the identity of a device. Blocks the calling thread.
     *
     * @param device the device
     * @return the identity
     * @throws GeberitProtocolException if connecting or the session fails
     * @throws InterruptedException if interrupted
     */
    public DeviceIdentity probe(BluetoothDevice device) throws GeberitProtocolException, InterruptedException {
        boolean wasConnected = device.getConnectionState() == ConnectionState.CONNECTED;
        GeberitSession session = null;
        SessionListener listener = null;
        try {
            GattDataChannel.connect(device, CONNECT_TIMEOUT, SERVICE_DISCOVERY_TIMEOUT);
            String gapName = readGapName(device);
            GattDataChannel channel = GattDataChannel.find(device);
            session = new GeberitSession(channel.createWriter(device, executor), timeouts);
            listener = new SessionListener(session);
            device.addListener(listener);
            channel.enableNotifications(device, NOTIFY_ENABLE_TIMEOUT);

            SessionInfo info = session.open();
            Ble20Client client = session.getClient();
            Map<Integer, InventoryEntry> inventory = info.inventory();
            String name = readName(client, inventory);
            if (name == null) {
                name = usableGapName(gapName);
            }
            DeviceIdentity identity = new DeviceIdentity(info.series(), info.variant(), name,
                    readProperty(client, inventory, DP_DEVICE_NUMBER),
                    readProperty(client, inventory, DP_UNIQUE_DEVICE_NUMBER));
            logger.debug("Identity of {}: {} (GATT device name '{}', DP {} in inventory: {})", device.getAddress(),
                    identity, gapName, DP_NAME, inventory.containsKey(DP_NAME));
            return identity;
        } finally {
            if (listener != null) {
                device.removeListener(listener);
            }
            if (session != null) {
                session.close();
            }
            if (!wasConnected) {
                device.disconnect();
            }
        }
    }

    /**
     * Returns a GATT device name if it can tell devices apart, i.e. it is neither blank nor a generic Geberit name.
     *
     * @param gapName the GATT device name
     * @return the name, or {@code null}
     */
    static @Nullable String usableGapName(@Nullable String gapName) {
        if (gapName == null) {
            return null;
        }
        String trimmed = gapName.trim();
        return trimmed.isEmpty() || trimmed.startsWith(NAME_PREFIX) ? null : trimmed;
    }

    private @Nullable String readGapName(BluetoothDevice device) throws InterruptedException {
        BluetoothCharacteristic characteristic = device.getCharacteristic(GattCharacteristic.DEVICE_NAME.getUUID());
        if (characteristic == null) {
            logger.debug("{} has no GATT device name characteristic", device.getAddress());
            return null;
        }
        try {
            byte[] value = device.readCharacteristic(characteristic).get(GAP_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return decodeString(value);
        } catch (ExecutionException | TimeoutException e) {
            logger.debug("Reading GATT device name of {} failed: {}", device.getAddress(), e.getMessage());
            return null;
        }
    }

    private @Nullable String readName(Ble20Client client, Map<Integer, InventoryEntry> inventory)
            throws InterruptedException {
        try {
            byte[] raw = client.read(DataPointAddress.of(DP_NAME));
            InventoryEntry entry = inventory.get(DP_NAME);
            return entry != null ? DuoFreshHandler.formatPropertyValue(entry, raw) : decodeString(raw);
        } catch (GeberitProtocolException e) {
            logger.debug("No user-defined name (DP {}): {}", DP_NAME, e.getMessage());
            return null;
        }
    }

    private @Nullable String readProperty(Ble20Client client, Map<Integer, InventoryEntry> inventory, int dataPoint)
            throws InterruptedException {
        InventoryEntry entry = inventory.get(dataPoint);
        if (entry == null) {
            return null;
        }
        try {
            return DuoFreshHandler.formatPropertyValue(entry, client.read(DataPointAddress.of(dataPoint)));
        } catch (GeberitProtocolException e) {
            logger.debug("Reading DP {} failed: {}", dataPoint, e.getMessage());
            return null;
        }
    }

    /**
     * Decodes a UTF-8 string padded with NUL bytes.
     *
     * @param raw raw bytes
     * @return the string, or {@code null} if empty
     */
    static @Nullable String decodeString(byte[] raw) {
        int length = 0;
        while (length < raw.length && raw[length] != 0) {
            length++;
        }
        String text = new String(raw, 0, length, StandardCharsets.UTF_8).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * Feeds notify characteristic bytes into the session.
     */
    private static class SessionListener implements BluetoothDeviceListener {
        private final GeberitSession session;

        SessionListener(GeberitSession session) {
            this.session = session;
        }

        @Override
        public void onCharacteristicUpdate(BluetoothCharacteristic characteristic, byte[] value) {
            if (GattDataChannel.isNotifyCharacteristic(characteristic)) {
                session.onBytes(value);
            }
        }

        @Override
        public void onScanRecordReceived(BluetoothScanNotification scanNotification) {
        }

        @Override
        public void onConnectionStateChange(BluetoothConnectionStatusNotification connectionNotification) {
            if (connectionNotification.getConnectionState() == ConnectionState.DISCONNECTED) {
                session.close();
            }
        }

        @Override
        public void onServicesDiscovered() {
        }

        @Override
        public void onDescriptorUpdate(BluetoothDescriptor bluetoothDescriptor, byte[] value) {
        }

        @Override
        public void onAdapterChanged(BluetoothAdapter adapter) {
        }
    }
}
