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
package no.seime.openhab.binding.bluetooth.geberit.internal.maintenance;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * The device refused the join for a reason the user must fix (missing or wrong PIN, too many devices, join not
 * supported). The Thing goes OFFLINE CONFIGURATION_ERROR and does not reconnect until it is re-initialized.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class JoinRejectedException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * @param message status text shown to the user; never contains the PIN
     */
    public JoinRejectedException(String message) {
        super(message);
    }
}
