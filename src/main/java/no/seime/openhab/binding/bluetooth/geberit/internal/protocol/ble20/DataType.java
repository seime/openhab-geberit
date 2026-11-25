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

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Data point datatype as reported in the device inventory.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public enum DataType {
    UNUSED(0),
    BINARY(1),
    MILLISECONDS(2),
    SECONDS(3),
    MINUTES(4),
    HOURS(5),
    PERMILL(6),
    PERCENT(7),
    STRING(8),
    COUNTER(9),
    ENUM(10),
    OFF_ON(11),
    OFF_ON_AUTO(12),
    TIMESTAMP_UTC(13),
    TIMESTAMP_LOCAL(14),
    SIGNED(15),
    UNKNOWN(-1);

    private final int code;

    DataType(int code) {
        this.code = code;
    }

    /**
     * @return the protocol code
     */
    public int getCode() {
        return code;
    }

    /**
     * Looks up a datatype by protocol code.
     *
     * @param code the protocol code
     * @return the datatype, or {@link #UNKNOWN}
     */
    public static DataType fromCode(int code) {
        for (DataType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return UNKNOWN;
    }

    /**
     * @return true if values of this type are unsigned integers
     */
    public boolean isUnsignedInteger() {
        return switch (this) {
            case MILLISECONDS, SECONDS, MINUTES, HOURS, PERMILL, PERCENT, COUNTER, ENUM, OFF_ON, OFF_ON_AUTO,
                    TIMESTAMP_UTC, TIMESTAMP_LOCAL ->
                true;
            default -> false;
        };
    }

    /**
     * @return true if values of this type are timestamps in seconds
     */
    public boolean isTimestamp() {
        return this == TIMESTAMP_UTC || this == TIMESTAMP_LOCAL;
    }
}
