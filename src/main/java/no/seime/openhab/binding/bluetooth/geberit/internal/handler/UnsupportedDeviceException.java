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

/**
 * The connected device belongs to a Geberit series this Thing type does not support.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class UnsupportedDeviceException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int series;

    public UnsupportedDeviceException(int series) {
        super("Device series " + series + " is not supported");
        this.series = series;
    }

    /**
     * @return the series reported by the device
     */
    public int getSeries() {
        return series;
    }
}
