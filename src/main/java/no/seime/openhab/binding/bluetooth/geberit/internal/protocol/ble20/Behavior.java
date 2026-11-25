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
 * Data point behavior as reported in the device inventory.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public enum Behavior {
    INFO(0),
    STATUS(1),
    COMMAND(2),
    NVM(3),
    PROTECTED(4),
    COMMAND_LOCKED(5),
    UNKNOWN(-1);

    private final int code;

    Behavior(int code) {
        this.code = code;
    }

    /**
     * @return the protocol code
     */
    public int getCode() {
        return code;
    }

    /**
     * Looks up a behavior by protocol code.
     *
     * @param code the protocol code
     * @return the behavior, or {@link #UNKNOWN}
     */
    public static Behavior fromCode(int code) {
        for (Behavior behavior : values()) {
            if (behavior.code == code) {
                return behavior;
            }
        }
        return UNKNOWN;
    }

    /**
     * @return true if data points with this behavior can be read
     */
    public boolean isReadable() {
        return this == INFO || this == STATUS || this == NVM || this == PROTECTED;
    }

    /**
     * @return true if data points with this behavior can be written
     */
    public boolean isWritable() {
        return this == COMMAND || this == NVM || this == COMMAND_LOCKED || this == PROTECTED;
    }

    /**
     * @return true if the device can notify changes of data points with this behavior
     */
    public boolean isNotifiable() {
        return this == STATUS;
    }
}
