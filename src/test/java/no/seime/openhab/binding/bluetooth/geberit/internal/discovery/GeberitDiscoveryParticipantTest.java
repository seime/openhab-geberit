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

import static org.junit.jupiter.api.Assertions.*;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link GeberitDiscoveryParticipant} (Discovery spec, Requirement "Discover DuoFresh modules").
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
class GeberitDiscoveryParticipantTest {

    @Test
    void whenDeviceAdvertisesOnlyAGeberitNameThenItIsDiscovered() {
        assertTrue(GeberitDiscoveryParticipant.isGeberitDevice("Geberit 252", null));
    }

    @Test
    void whenDeviceIsUnrelatedThenItIsNotDiscovered() {
        assertFalse(GeberitDiscoveryParticipant.isGeberitDevice("SBHT-003C", 76));
    }

    @Test
    void whenDeviceHasNeitherNameNorManufacturerDataThenItIsNotDiscovered() {
        assertFalse(GeberitDiscoveryParticipant.isGeberitDevice(null, null));
    }

    @Test
    void whenDeviceAdvertisesOnlyGeberitManufacturerIdThenItIsDiscovered() {
        assertTrue(GeberitDiscoveryParticipant.isGeberitDevice(null, 1538));
    }
}
