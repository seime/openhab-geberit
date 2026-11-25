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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20Client;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link.ByteSink;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.security.SecureChannel;

/**
 * One protocol session with a Geberit device: secure handshake plus data-point session initialization.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class GeberitSession {

    /** Data point holding the device series. */
    public static final int DP_DEVICE_SERIES = 0;
    /** Data point holding the device variant. */
    public static final int DP_DEVICE_VARIANT = 1;

    private final Logger logger = LoggerFactory.getLogger(GeberitSession.class);
    private final SecureChannel channel;
    private final Ble20Client client;
    private final Timeouts timeouts;

    /**
     * Timeouts used by the session.
     *
     * @param handshakeStep maximum wait for each handshake answer
     * @param request maximum wait for single requests
     * @param inventory maximum wait for the inventory and event storage inventory
     */
    public record Timeouts(Duration handshakeStep, Duration request, Duration inventory) {
        /** Timeouts from the protocol specification. */
        public static final Timeouts DEFAULT = new Timeouts(Duration.ofSeconds(5), Duration.ofSeconds(5),
                Duration.ofSeconds(30));
    }

    /**
     * Result of the session initialization.
     *
     * @param series device series (252 = DuoFresh)
     * @param variant device variant
     * @param inventory supported data points
     * @param capabilities capability flags
     */
    public record SessionInfo(int series, int variant, Map<Integer, InventoryEntry> inventory, int capabilities) {
    }

    public GeberitSession(ByteSink sink, Timeouts timeouts) {
        this.timeouts = timeouts;
        this.client = new Ble20Client(this::sendFrame, timeouts.request(), timeouts.inventory());
        this.channel = new SecureChannel(sink, client::onFrame);
    }

    private CompletableFuture<@Nullable Void> sendFrame(byte[] frame) {
        return channel.send(frame);
    }

    /**
     * Feeds bytes received from the device notify characteristic. Never blocks.
     *
     * @param data received bytes
     */
    public void onBytes(byte[] data) {
        channel.onBytes(data);
    }

    /**
     * @return the data-point client, usable after {@link #open()} returned
     */
    public Ble20Client getClient() {
        return client;
    }

    /**
     * Performs the handshake and initializes the data-point session: series and variant, inventory, capabilities,
     * event storage inventory. Blocks the calling thread.
     *
     * @return the session information
     * @throws GeberitProtocolException if any step fails
     * @throws InterruptedException if interrupted
     */
    public SessionInfo open() throws GeberitProtocolException, InterruptedException {
        channel.handshake(timeouts.handshakeStep());
        int series = readByte(DP_DEVICE_SERIES);
        int variant = readByte(DP_DEVICE_VARIANT);
        logger.debug("Device series {} variant {}", series, variant);
        Map<Integer, InventoryEntry> inventory = client.readInventory();
        int capabilities = client.readCapabilities();
        client.drainEventStorageInventory(capabilities);
        return new SessionInfo(series, variant, inventory, capabilities);
    }

    private int readByte(int dataPoint) throws GeberitProtocolException, InterruptedException {
        byte[] value = client.read(DataPointAddress.of(dataPoint));
        if (value.length == 0) {
            throw new GeberitProtocolException("Empty value for data point " + dataPoint);
        }
        return value[0] & 0xFF;
    }

    /**
     * Ends the session; pending and future requests fail.
     */
    public void close() {
        client.close();
    }
}
