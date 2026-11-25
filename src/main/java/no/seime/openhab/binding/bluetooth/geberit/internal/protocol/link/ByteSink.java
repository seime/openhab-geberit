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
package no.seime.openhab.binding.bluetooth.geberit.internal.protocol.link;

import java.util.concurrent.CompletableFuture;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;

/**
 * Ordered, non-blocking byte transport towards the device. Calls are sent in the order they are made.
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public interface ByteSink {

    /**
     * Queues bytes for sending. Must not block.
     *
     * @param data the bytes to send
     * @return a future completed when all bytes were written, or completed exceptionally on failure
     */
    CompletableFuture<@Nullable Void> write(byte[] data);
}
