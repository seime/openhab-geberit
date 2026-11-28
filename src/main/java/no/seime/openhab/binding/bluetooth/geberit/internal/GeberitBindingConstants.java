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
package no.seime.openhab.binding.bluetooth.geberit.internal;

import java.util.UUID;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.openhab.binding.bluetooth.BluetoothBindingConstants;
import org.openhab.core.thing.ThingTypeUID;

/**
 * The {@link GeberitBindingConstants} class defines common constants, which are used across the whole binding.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class GeberitBindingConstants {

    /** Thing type of the DuoFresh odour extraction / orientation light module. */
    public static final ThingTypeUID THING_TYPE_DUOFRESH = new ThingTypeUID(BluetoothBindingConstants.BINDING_ID,
            "duofresh");

    /** Bluetooth SIG company identifier of Geberit. */
    public static final int GEBERIT_MANUFACTURER_ID = 1538;
    /** Prefix of the advertised name of Geberit devices. */
    public static final String NAME_PREFIX = "Geberit";

    /** GATT service carrying the data channel of current Geberit devices ("Variant A"). */
    public static final UUID SERVICE_DATA_CHANNEL = UUID.fromString("0000fd48-0000-1000-8000-00805f9b34fb");
    /** Characteristic for outgoing bytes. */
    public static final UUID CHARACTERISTIC_WRITE = UUID.fromString("559eb001-2390-11e8-b467-0ed5f89f718b");
    /** Characteristic for incoming bytes (notifications). */
    public static final UUID CHARACTERISTIC_NOTIFY = UUID.fromString("559eb002-2390-11e8-b467-0ed5f89f718b");

    /** Device series reported by DuoFresh modules. */
    public static final int SERIES_DUOFRESH = 252;

    // Configuration parameters
    public static final String CONFIG_PIN = "pin";
    public static final String CONFIG_POLL_INTERVAL = "pollInterval";

    // Thing properties (in addition to the openHAB standard property names)
    public static final String PROPERTY_DEVICE_NUMBER = "deviceNumber";
    public static final String PROPERTY_PRODUCTION_DATE = "productionDate";
    public static final String PROPERTY_SAP_NUMBER = "sapNumber";
    public static final String PROPERTY_FIRMWARE_RS_VERSION = "firmwareRsVersion";
    public static final String PROPERTY_UNIQUE_DEVICE_NUMBER = "uniqueDeviceNumber";
    /** User-defined product name (DP 16), if the device stores one. */
    public static final String PROPERTY_NAME = "name";

    // Identity data points
    public static final int DP_DEVICE_NUMBER = 2;
    public static final int DP_DEVICE_PRODUCTION_DATE = 3;
    public static final int DP_DEVICE_SAP_NUMBER = 4;
    public static final int DP_PCB_SERIAL_NUMBER = 5;
    public static final int DP_FW_RS_VERSION = 8;
    public static final int DP_FW_TS_VERSION = 9;
    public static final int DP_HW_RS_VERSION = 10;
    /** User-defined name of the product, String 0..32 (not stored by every device). */
    public static final int DP_NAME = 16;
    public static final int DP_UNIQUE_DEVICE_NUMBER = 236;

    private GeberitBindingConstants() {
    }
}
