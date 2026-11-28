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

import java.util.HexFormat;
import java.util.Locale;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.OpenClosedType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.library.unit.Units;
import org.openhab.core.types.Command;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.ValueCodec;

/**
 * Converts between raw data-point values and openHAB states and commands (channel spec, Requirement "Value
 * mapping").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class ChannelValueMapper {

    private static final String[] MODES = { "OFF", "ON", "AUTO" };
    private static final int DOOR_CLOSED = 0;
    private static final int DOOR_OPEN = 1;

    private ChannelValueMapper() {
    }

    /**
     * Maps a raw value to a state.
     *
     * @param kind the value kind
     * @param raw the raw value (little-endian)
     * @return the state; UNDEF for empty or unknown values
     */
    public static State toState(ValueKind kind, byte[] raw) {
        if (raw.length == 0) {
            return UnDefType.UNDEF;
        }
        if (kind == ValueKind.HEX) {
            return new StringType(HexFormat.of().formatHex(raw));
        }
        long value = ValueCodec.readUnsigned(raw, 0, Math.min(raw.length, 8));
        return switch (kind) {
            case MODE -> value < MODES.length ? new StringType(MODES[(int) value]) : UnDefType.UNDEF;
            case LEVEL -> new DecimalType(value);
            case SWITCH, OVERRIDE -> (value != 0 ? OnOffType.ON : OnOffType.OFF);
            case PERCENT -> new QuantityType<>(value, Units.PERCENT);
            case SECONDS -> new QuantityType<>(value, Units.SECOND);
            case LUX -> new QuantityType<>(value, Units.LUX);
            case DOOR -> value == DOOR_CLOSED ? OpenClosedType.CLOSED
                    : value == DOOR_OPEN ? OpenClosedType.OPEN : UnDefType.UNDEF;
            case BIT0 -> ((value & 0x01) != 0 ? OnOffType.ON : OnOffType.OFF);
            case BIT1 -> ((value & 0x02) != 0 ? OnOffType.ON : OnOffType.OFF);
            default -> UnDefType.UNDEF;
        };
    }

    /**
     * Computes the remaining filter time.
     *
     * @param lifetime raw filter lifetime in operation (seconds), or {@code null} if unknown
     * @param uptime raw filter uptime (seconds), or {@code null} if unknown
     * @return the remaining time, never negative; UNDEF if an input is unknown
     */
    public static State remaining(byte @Nullable [] lifetime, byte @Nullable [] uptime) {
        if (lifetime == null || uptime == null || lifetime.length == 0 || uptime.length == 0) {
            return UnDefType.UNDEF;
        }
        long remaining = ValueCodec.readUnsigned(lifetime, 0, Math.min(lifetime.length, 8))
                - ValueCodec.readUnsigned(uptime, 0, Math.min(uptime.length, 8));
        return new QuantityType<>(Math.max(0, remaining), Units.SECOND);
    }

    /**
     * Maps a command to the raw integer value to write.
     *
     * @param kind the value kind
     * @param command the command
     * @return the raw value
     * @throws IllegalArgumentException if the command is not supported for this kind
     */
    public static long toRaw(ValueKind kind, Command command) {
        switch (kind) {
            case MODE:
                String mode = command.toString().toUpperCase(Locale.ROOT);
                for (int i = 0; i < MODES.length; i++) {
                    if (MODES[i].equals(mode)) {
                        return i;
                    }
                }
                break;
            case LEVEL:
                if (command instanceof DecimalType decimal) {
                    return decimal.longValue();
                }
                if (command instanceof QuantityType<?> quantity) {
                    return quantity.longValue();
                }
                break;
            case SWITCH:
            case OVERRIDE:
            case RESET:
            case PULSE:
                if (command instanceof OnOffType onOff) {
                    return onOff == OnOffType.ON ? 1 : 0;
                }
                break;
            default:
                break;
        }
        throw new IllegalArgumentException("Command " + command + " not supported for " + kind);
    }
}
