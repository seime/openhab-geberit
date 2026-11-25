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
 * Status code of a data-point error answer.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public enum Status {
    OK(0),
    INVALID_ID(1),
    INVALID_INSTANCE(2),
    OUT_OF_RANGE(3),
    INVALID_STORAGE(4),
    LOCKED(5),
    NOT_NOTIFIABLE(6),
    OPTION_NOT_SUPPORTED(7),
    INVALID_LENGTH(8),
    INVALID_TYPE(9),
    INVALID_BEHAVIOR(10),
    ALREADY_IN_USE(11),
    UNKNOWN(-1);

    private final int code;

    Status(int code) {
        this.code = code;
    }

    /**
     * @return the protocol code
     */
    public int getCode() {
        return code;
    }

    /**
     * Looks up a status by protocol code.
     *
     * @param code the protocol code
     * @return the status, or {@link #UNKNOWN}
     */
    public static Status fromCode(int code) {
        for (Status status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return UNKNOWN;
    }

    /**
     * @return true if the error will not go away by retrying within the same session
     */
    public boolean isPermanent() {
        return this == INVALID_ID || this == INVALID_INSTANCE || this == INVALID_BEHAVIOR;
    }
}
