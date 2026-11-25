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

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Configuration of a Geberit DuoFresh Thing.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class GeberitConfiguration {

    /** Lowest allowed poll interval in seconds. */
    public static final int MIN_POLL_INTERVAL = 5;
    /** Highest allowed poll interval in seconds. */
    public static final int MAX_POLL_INTERVAL = 3600;

    /** MAC address of the device. */
    public String address = "";
    /** Optional PIN set in the official Geberit app. */
    public String pin = "";
    /** Poll interval in seconds. */
    public int pollInterval = 60;

    /**
     * @return true if the poll interval is within the allowed range
     */
    public boolean isPollIntervalValid() {
        return pollInterval >= MIN_POLL_INTERVAL && pollInterval <= MAX_POLL_INTERVAL;
    }
}
