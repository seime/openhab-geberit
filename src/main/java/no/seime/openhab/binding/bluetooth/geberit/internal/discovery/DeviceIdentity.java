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
package no.seime.openhab.binding.bluetooth.geberit.internal.discovery;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * Identity of a Geberit device as read by the {@link DeviceIdentityProbe}.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public final class DeviceIdentity {

    private final int series;
    private final int variant;
    private final @Nullable String name;
    private final @Nullable String deviceNumber;
    private final @Nullable String uniqueNumber;

    /**
     * @param series device series (252 = DuoFresh)
     * @param variant device variant
     * @param name user-defined name, if the device stores one
     * @param deviceNumber device number (DP 2)
     * @param uniqueNumber unique device number (DP 236)
     */
    public DeviceIdentity(int series, int variant, @Nullable String name, @Nullable String deviceNumber,
            @Nullable String uniqueNumber) {
        this.series = series;
        this.variant = variant;
        this.name = name;
        this.deviceNumber = deviceNumber;
        this.uniqueNumber = uniqueNumber;
    }

    public int getSeries() {
        return series;
    }

    public int getVariant() {
        return variant;
    }

    public @Nullable String getName() {
        return name;
    }

    public @Nullable String getDeviceNumber() {
        return deviceNumber;
    }

    public @Nullable String getUniqueNumber() {
        return uniqueNumber;
    }

    @Override
    public String toString() {
        return "DeviceIdentity[series=" + series + ", variant=" + variant + ", name=" + name + ", deviceNumber="
                + deviceNumber + ", uniqueNumber=" + uniqueNumber + "]";
    }
}
