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

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BluetoothAdapter;
import org.openhab.binding.bluetooth.BluetoothAddress;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.BluetoothDiscoveryListener;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.BaseBridgeHandler;
import org.openhab.core.types.Command;

/**
 * Bluetooth bridge handler that hands out a single {@link FakeBluetoothDevice}.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class FakeBluetoothAdapter extends BaseBridgeHandler implements BluetoothAdapter {

    private final FakeBluetoothDevice device;
    private volatile boolean handlerPresent = true;

    public FakeBluetoothAdapter(Bridge bridge, BluetoothAddress deviceAddress) {
        super(bridge);
        this.device = new FakeBluetoothDevice(this, deviceAddress);
    }

    /** Sets the answer of {@link #hasHandlerForDevice(BluetoothAddress)}; true by default. */
    public void setHandlerPresent(boolean present) {
        this.handlerPresent = present;
    }

    public FakeBluetoothDevice getFakeDevice() {
        return device;
    }

    @Override
    public ThingUID getUID() {
        return getThing().getUID();
    }

    @Override
    public void initialize() {
        // status is set directly on the bridge in tests
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        // no channels
    }

    @Override
    public void addDiscoveryListener(BluetoothDiscoveryListener listener) {
    }

    @Override
    public void removeDiscoveryListener(@Nullable BluetoothDiscoveryListener listener) {
    }

    @Override
    public void scanStart() {
    }

    @Override
    public void scanStop() {
    }

    @Override
    public @Nullable BluetoothAddress getAddress() {
        return new BluetoothAddress("00:00:00:00:00:01");
    }

    @Override
    public BluetoothDevice getDevice(BluetoothAddress address) {
        return device;
    }

    @Override
    public @Nullable String getLocation() {
        return "";
    }

    @Override
    public @Nullable String getLabel() {
        return "Fake adapter";
    }

    @Override
    public boolean hasHandlerForDevice(BluetoothAddress address) {
        return handlerPresent;
    }
}
