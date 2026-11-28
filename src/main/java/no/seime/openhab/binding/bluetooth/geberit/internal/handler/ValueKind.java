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
 * How a data-point value is presented on a channel.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public enum ValueKind {
    /** OffOnAuto as String OFF/ON/AUTO. */
    MODE,
    /** Enum level as plain number. */
    LEVEL,
    /** OffOn as Switch. */
    SWITCH,
    /** Percent as Number:Dimensionless. */
    PERCENT,
    /** Seconds as Number:Time. */
    SECONDS,
    /** Lux as Number:Illuminance. */
    LUX,
    /** Door status as Contact. */
    DOOR,
    /** Bit 0 of a bit field as Switch. */
    BIT0,
    /** Bit 1 of a bit field as Switch. */
    BIT1,
    /** Binary value as hex String. */
    HEX,
    /** Filter lifetime minus filter uptime as Number:Time. */
    REMAINING,
    /** Command-only Switch writing 1 / 0. */
    OVERRIDE,
    /** Command-only Switch triggering a command on ON. */
    RESET,
    /** Command-only Switch writing 1 on ON and returning to OFF. */
    PULSE
}
