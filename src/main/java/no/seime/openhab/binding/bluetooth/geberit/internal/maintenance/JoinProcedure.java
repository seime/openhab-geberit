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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20Client;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20StatusException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.ValueCodec;

/**
 * Joins the device as the last session initialization step (Pairing spec): writes DP 543 with series, variant,
 * unique device number and, on a protected device, the PIN, and waits for the join progress.
 *
 * <p>
 * The first attempt is sent without PIN; a device that answers "protected" gets one retry with the configured PIN.
 * The PIN is never logged; {@link Ble20Client} leaves the value of DP 543 writes out of its trace log.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class JoinProcedure {

    public static final int DP_JOIN = 543;
    public static final int DP_JOIN_PROGRESS = 545;
    public static final int DP_JOIN_ERROR = 546;
    static final int DP_UNIQUE_DEVICE_NUMBER = 236;

    static final int PROGRESS_DONE = 3;
    static final int PROGRESS_FAILED = 4;

    static final int ERROR_PROTECTED = 0x02;
    static final int ERROR_WRONG_PIN = 0x04;
    static final int ERROR_TOO_MANY_DEVICES = 0x08;
    static final int ERROR_NOT_SUPPORTED = 0x10;
    static final int ERROR_UNKNOWN = -1;

    static final int PIN_LENGTH = 4;

    /** Status texts of the OFFLINE CONFIGURATION_ERROR reasons. */
    public static final String PIN_REQUIRED = "PIN required: configure the PIN printed inside the unit";
    public static final String WRONG_PIN = "Wrong PIN: use the PIN printed inside the unit";
    public static final String TOO_MANY_DEVICES = "Too many devices registered: remove one in the Geberit app";
    public static final String NOT_SUPPORTED = "Join not supported by the device";

    /** How the join ended when it did not fail. */
    public enum Outcome {
        /** The device accepted the join. */
        JOINED,
        /** The device has no join data point, or rejected the write: nothing to do. */
        SKIPPED
    }

    private final Logger logger = LoggerFactory.getLogger(JoinProcedure.class);
    private final Duration progressTimeout;

    /**
     * @param progressTimeout maximum wait for the join progress after each attempt
     */
    public JoinProcedure(Duration progressTimeout) {
        this.progressTimeout = progressTimeout;
    }

    /**
     * Joins the device. Uses the client's notification listener while running and clears it afterwards.
     *
     * @param client the data-point client of an open session
     * @param inventory the device inventory
     * @param series device series (DP 0)
     * @param variant device variant (DP 1)
     * @param pin configured PIN, may be empty
     * @return the outcome
     * @throws JoinRejectedException if the device refuses the join for a reason the user must fix
     * @throws GeberitProtocolException if the join fails for another reason
     * @throws InterruptedException if interrupted
     */
    public Outcome join(Ble20Client client, Map<Integer, InventoryEntry> inventory, int series, int variant, String pin)
            throws JoinRejectedException, GeberitProtocolException, InterruptedException {
        InventoryEntry joinEntry = inventory.get(DP_JOIN);
        if (joinEntry == null) {
            logger.debug("Device has no join data point, join skipped");
            return Outcome.SKIPPED;
        }
        Long uniqueNumber = readNumber(client, inventory, DP_UNIQUE_DEVICE_NUMBER);
        if (uniqueNumber == null) {
            logger.debug("Unique device number unavailable, join skipped");
            return Outcome.SKIPPED;
        }
        enableNotification(client, inventory, DP_JOIN_PROGRESS);
        enableNotification(client, inventory, DP_JOIN_ERROR);

        int version = joinEntry.version();
        try {
            Integer progress = attempt(client, payload(version, series, variant, uniqueNumber, null));
            if (progress == null) {
                return Outcome.SKIPPED;
            }
            if (progress == PROGRESS_DONE) {
                logger.debug("Joined the device");
                return Outcome.JOINED;
            }
            int error = readError(client);
            if (error != ERROR_PROTECTED) {
                fail(error);
            }
            if (pin.isEmpty() || version < 1) {
                throw new JoinRejectedException(PIN_REQUIRED);
            }
            logger.debug("Device is protected, joining with the configured PIN");
            Integer retryProgress = attempt(client, payload(version, series, variant, uniqueNumber, pin));
            if (retryProgress != null && retryProgress == PROGRESS_DONE) {
                logger.debug("Joined the device with PIN");
                return Outcome.JOINED;
            }
            int retryError = retryProgress == null ? ERROR_UNKNOWN : readError(client);
            if (retryError == ERROR_PROTECTED) {
                throw new JoinRejectedException(PIN_REQUIRED);
            }
            fail(retryError);
            return Outcome.SKIPPED; // not reached
        } finally {
            client.setNotificationListener(null);
        }
    }

    /**
     * Writes one join payload and waits for the progress.
     *
     * @return the final progress ({@link #PROGRESS_DONE} or another value for failure), or {@code null} if the device
     *         rejected the write
     */
    private @Nullable Integer attempt(Ble20Client client, byte[] payload)
            throws GeberitProtocolException, InterruptedException {
        CompletableFuture<Integer> result = new CompletableFuture<>();
        client.setNotificationListener((address, value) -> {
            if (address.dataPoint() == DP_JOIN_PROGRESS && value.length > 0) {
                int progress = value[0] & 0xFF;
                if (progress == PROGRESS_DONE || progress == PROGRESS_FAILED) {
                    result.complete(progress);
                }
            }
        });
        try {
            client.write(DataPointAddress.of(DP_JOIN), payload);
        } catch (Ble20StatusException e) {
            logger.debug("Device rejected the join write ({}), join skipped", e.getStatus());
            return null;
        }
        try {
            return result.get(progressTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // no notification: ask once
            byte[] progress = client.read(DataPointAddress.of(DP_JOIN_PROGRESS));
            int value = progress.length > 0 ? progress[0] & 0xFF : PROGRESS_FAILED;
            logger.debug("No join progress notification, read progress {}", value);
            return value == PROGRESS_DONE ? PROGRESS_DONE : PROGRESS_FAILED;
        } catch (ExecutionException e) {
            throw new GeberitProtocolException("Join failed", e);
        }
    }

    private int readError(Ble20Client client) throws InterruptedException {
        try {
            byte[] error = client.read(DataPointAddress.of(DP_JOIN_ERROR));
            return error.length > 0 ? error[0] & 0xFF : ERROR_UNKNOWN;
        } catch (GeberitProtocolException e) {
            logger.debug("Reading the join error failed: {}", e.getMessage());
            return ERROR_UNKNOWN;
        }
    }

    /**
     * Throws the exception matching a join error code: a {@link JoinRejectedException} for errors the user must fix,
     * else a {@link GeberitProtocolException}.
     */
    private static void fail(int error) throws JoinRejectedException, GeberitProtocolException {
        switch (error) {
            case ERROR_WRONG_PIN -> throw new JoinRejectedException(WRONG_PIN);
            case ERROR_TOO_MANY_DEVICES -> throw new JoinRejectedException(TOO_MANY_DEVICES);
            case ERROR_NOT_SUPPORTED -> throw new JoinRejectedException(NOT_SUPPORTED);
            default -> throw new GeberitProtocolException(
                    "Join failed" + (error == ERROR_UNKNOWN ? "" : " (error 0x" + Integer.toHexString(error) + ")"));
        }
    }

    private void enableNotification(Ble20Client client, Map<Integer, InventoryEntry> inventory, int dataPoint)
            throws InterruptedException {
        if (!inventory.containsKey(dataPoint)) {
            return;
        }
        try {
            client.enableNotification(DataPointAddress.of(dataPoint));
        } catch (GeberitProtocolException e) {
            logger.debug("Enabling notifications for data point {} failed: {}", dataPoint, e.getMessage());
        }
    }

    private static @Nullable Long readNumber(Ble20Client client, Map<Integer, InventoryEntry> inventory, int dataPoint)
            throws InterruptedException {
        InventoryEntry entry = inventory.get(dataPoint);
        if (entry == null) {
            return null;
        }
        try {
            return ValueCodec.decode(entry.dataType(), client.read(DataPointAddress.of(dataPoint))) instanceof Long l
                    ? l
                    : null;
        } catch (GeberitProtocolException e) {
            return null;
        }
    }

    /**
     * Builds the join payload.
     *
     * @param version inventory version of DP 543
     * @param series device series
     * @param variant device variant
     * @param uniqueNumber unique device number (u32)
     * @param pin PIN, or {@code null} for none
     * @return the payload: series, variant, unique number (LE); from version 1 four PIN bytes; from version 2 a
     *         trailing zero byte
     */
    static byte[] payload(int version, int series, int variant, long uniqueNumber, @Nullable String pin) {
        int length = 6 + (version >= 1 ? PIN_LENGTH : 0) + (version >= 2 ? 1 : 0);
        byte[] payload = new byte[length];
        payload[0] = (byte) series;
        payload[1] = (byte) variant;
        for (int i = 0; i < 4; i++) {
            payload[2 + i] = (byte) (uniqueNumber >>> (8 * i));
        }
        if (version >= 1 && pin != null) {
            byte[] pinBytes = pin.getBytes(StandardCharsets.UTF_8);
            System.arraycopy(pinBytes, 0, payload, 6, Math.min(PIN_LENGTH, pinBytes.length));
        }
        return payload;
    }
}
