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

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;

/**
 * The device answered a data-point request with an error status.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class Ble20StatusException extends GeberitProtocolException {

    private static final long serialVersionUID = 1L;

    private final transient DataPointAddress address;
    private final Status status;

    public Ble20StatusException(String operation, DataPointAddress address, Status status) {
        super(operation + " of data point " + address + " failed: " + status);
        this.address = address;
        this.status = status;
    }

    /**
     * @return the address of the failed request
     */
    public DataPointAddress getAddress() {
        return address;
    }

    /**
     * @return the status reported by the device
     */
    public Status getStatus() {
        return status;
    }
}
