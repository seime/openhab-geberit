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

import static no.seime.openhab.binding.bluetooth.geberit.internal.GeberitBindingConstants.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jdt.annotation.Nullable;
import org.openhab.binding.bluetooth.BeaconBluetoothHandler;
import org.openhab.binding.bluetooth.BluetoothCharacteristic;
import org.openhab.binding.bluetooth.BluetoothDevice;
import org.openhab.binding.bluetooth.BluetoothDevice.ConnectionState;
import org.openhab.binding.bluetooth.BluetoothService;
import org.openhab.binding.bluetooth.notification.BluetoothConnectionStatusNotification;
import org.openhab.binding.bluetooth.notification.BluetoothScanNotification;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.seime.openhab.binding.bluetooth.geberit.internal.GeberitConfiguration;
import no.seime.openhab.binding.bluetooth.geberit.internal.maintenance.ClockSynchronizer;
import no.seime.openhab.binding.bluetooth.geberit.internal.maintenance.JoinProcedure;
import no.seime.openhab.binding.bluetooth.geberit.internal.maintenance.JoinRejectedException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitProtocolException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.GeberitSession.SessionInfo;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Behavior;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20Client;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.Ble20StatusException;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.DataPointAddress;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.InventoryEntry;
import no.seime.openhab.binding.bluetooth.geberit.internal.protocol.ble20.ValueCodec;

/**
 * Handler for Geberit DuoFresh modules. Owns the Bluetooth connection and the secure protocol session; the Thing is
 * ONLINE only while a session is established (see ADR-003).
 *
 * @author Arne Seime - Initial contribution
 */
@NonNullByDefault
public class DuoFreshHandler extends BeaconBluetoothHandler {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration SERVICE_DISCOVERY_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration NOTIFY_ENABLE_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_RECONNECT_DELAY = Duration.ofSeconds(10);
    private static final Duration DEFAULT_GRACE_PERIOD = Duration.ofSeconds(45);
    private static final Duration DEFAULT_GRACE_RETRY_DELAY = Duration.ofSeconds(2);
    private static final Duration JOIN_PROGRESS_TIMEOUT = Duration.ofSeconds(15);
    private static final String VENDOR = "Geberit";
    private static final int VARIANT_MANUAL = 0;
    private static final int VARIANT_AUTOMATIC = 1;

    private final Logger logger = LoggerFactory.getLogger(DuoFreshHandler.class);
    private final Object lifecycleLock = new Object();

    private GeberitConfiguration config = new GeberitConfiguration();
    private GeberitSession.Timeouts timeouts = GeberitSession.Timeouts.DEFAULT;
    private Duration reconnectDelay = DEFAULT_RECONNECT_DELAY;
    private Duration gracePeriod = DEFAULT_GRACE_PERIOD;
    private Duration graceRetryDelay = DEFAULT_GRACE_RETRY_DELAY;
    private Duration joinProgressTimeout = JOIN_PROGRESS_TIMEOUT;
    private Clock clock = Clock.systemUTC();

    private @Nullable ScheduledFuture<?> connectJob;
    private @Nullable ScheduledFuture<?> pollJob;
    private @Nullable ScheduledFuture<?> graceJob;
    private volatile boolean inGrace;
    private volatile boolean sessionEstablished;
    /** Set once the device answered in the current session; only such a session earns a reconnect grace period. */
    private volatile boolean sessionProven;
    private volatile @Nullable String lastFailure;
    private volatile @Nullable GeberitSession session;
    private volatile Map<Integer, InventoryEntry> inventory = Map.of();
    private final Map<Integer, byte[]> lastValues = new ConcurrentHashMap<>();
    private final Set<Integer> unreadable = ConcurrentHashMap.newKeySet();
    private volatile boolean dataPointNotificationsEnabled;
    private @Nullable Duration pollIntervalOverride;
    private volatile boolean connecting;
    private volatile boolean disposed;
    private volatile boolean stopped;
    private boolean failureLogged;

    public DuoFreshHandler(Thing thing) {
        super(thing);
    }

    /**
     * Overrides protocol timeouts and the reconnect delay; for tests.
     */
    void setTimings(GeberitSession.Timeouts timeouts, Duration reconnectDelay) {
        this.timeouts = timeouts;
        this.reconnectDelay = reconnectDelay;
        this.joinProgressTimeout = timeouts.request();
    }

    /**
     * Overrides the reconnect grace period and the retry delay within it; for tests.
     */
    void setGraceTimings(Duration gracePeriod, Duration graceRetryDelay) {
        this.gracePeriod = gracePeriod;
        this.graceRetryDelay = graceRetryDelay;
    }

    /**
     * Sets the reference clock for the device clock synchronisation; for tests.
     */
    void setClock(Clock clock) {
        this.clock = clock;
    }

    /**
     * Overrides the configured poll interval, which is at least 5 s; for tests.
     */
    void setPollIntervalOverride(Duration pollInterval) {
        this.pollIntervalOverride = pollInterval;
    }

    @Override
    public void initialize() {
        disposed = false;
        stopped = false;
        failureLogged = false;
        config = getConfigAs(GeberitConfiguration.class);
        if (!config.isPollIntervalValid()) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR,
                    "Poll interval must be between " + GeberitConfiguration.MIN_POLL_INTERVAL + " and "
                            + GeberitConfiguration.MAX_POLL_INTERVAL + " seconds");
            return;
        }

        super.initialize();
        if (getThing().getStatus() == ThingStatus.OFFLINE) {
            // invalid address or bridge, status already set
            return;
        }
        if (!isBridgeOnline()) {
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
            return;
        }
        startGrace(null);
        scheduleConnect(Duration.ZERO);
    }

    @Override
    public void dispose() {
        synchronized (lifecycleLock) {
            disposed = true;
            cancelConnectJob();
            endGrace();
        }
        closeSession();
        super.dispose();
    }

    @Override
    public void bridgeStatusChanged(ThingStatusInfo bridgeStatusInfo) {
        if (bridgeStatusInfo.getStatus() == ThingStatus.ONLINE) {
            ThingStatusInfo own = getThing().getStatusInfo();
            if (own.getStatus() == ThingStatus.OFFLINE && own.getStatusDetail() == ThingStatusDetail.BRIDGE_OFFLINE) {
                updateStatus(ThingStatus.UNKNOWN);
                startGrace(null);
                scheduleConnect(Duration.ZERO);
            }
        } else if (bridgeStatusInfo.getStatus() == ThingStatus.OFFLINE) {
            synchronized (lifecycleLock) {
                cancelConnectJob();
                endGrace();
            }
            closeSession();
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
        }
    }

    @Override
    public void handleCommand(ChannelUID channelUID, Command command) {
        DuoFreshChannel channel = DuoFreshChannel.fromUID(channelUID);
        if (channel == null) {
            // RSSI and adapter channels of the base class
            super.handleCommand(channelUID, command);
            return;
        }
        if (command instanceof RefreshType) {
            if (!channel.getReadDataPoints().isEmpty()) {
                scheduler.execute(() -> refresh(channel));
            }
            return;
        }
        if (getThing().getStatus() != ThingStatus.ONLINE) {
            logger.debug("Ignoring command {} for {}: Thing is not ONLINE", command, channelUID);
            return;
        }
        scheduler.execute(() -> write(channel, command));
    }

    @Override
    protected void updateStatusBasedOnRssi(boolean receivedSignal) {
        // the Thing status follows the protocol session, not the advertisement signal
    }

    @Override
    public void onScanRecordReceived(BluetoothScanNotification scanNotification) {
        if (scanNotification.getRssi() != Integer.MIN_VALUE) {
            super.onScanRecordReceived(scanNotification);
        } else {
            // the base class would set the Thing ONLINE here
            onActivity();
        }
    }

    @Override
    public void onCharacteristicUpdate(BluetoothCharacteristic characteristic, byte[] value) {
        super.onCharacteristicUpdate(characteristic, value);
        if (logger.isTraceEnabled()) {
            logger.trace("RX {} {}", characteristic.getUuid(), HexFormat.of().formatHex(value));
        }
        if (GattDataChannel.isNotifyCharacteristic(characteristic)) {
            GeberitSession current = session;
            if (current != null) {
                current.onBytes(value);
            }
        }
    }

    @Override
    public void onConnectionStateChange(BluetoothConnectionStatusNotification connectionNotification) {
        super.onConnectionStateChange(connectionNotification);
        if (connectionNotification.getConnectionState() == ConnectionState.DISCONNECTED) {
            GeberitSession current = session;
            if (current != null) {
                boolean proven = sessionProven;
                closeSession();
                reconnectWithinGracePeriod("Connection lost", proven);
            }
        }
    }

    /*
     * Status updates are dropped once the handler is disposed: connection attempts and Bluetooth callbacks can still
     * finish on other threads after dispose(), and the framework warns about updates from disposed handlers.
     */

    @Override
    protected void updateStatus(ThingStatus status, ThingStatusDetail statusDetail, @Nullable String description) {
        if (isDetached()) {
            logger.debug("Ignoring status {} for disposed handler of {}", status, address);
            return;
        }
        super.updateStatus(status, statusDetail, description);
    }

    @Override
    protected void updateStatus(ThingStatus status, ThingStatusDetail statusDetail) {
        updateStatus(status, statusDetail, null);
    }

    @Override
    protected void updateStatus(ThingStatus status) {
        updateStatus(status, ThingStatusDetail.NONE, null);
    }

    /*
     * Channel updates are dropped once the handler is disposed, for the same reason as status updates: pushed values
     * (ambient light several times per second) can still arrive on the notification thread during dispose().
     */

    @Override
    protected void updateState(ChannelUID channelUID, State state) {
        if (isDetached()) {
            return;
        }
        super.updateState(channelUID, state);
    }

    @Override
    protected void updateState(String channelID, State state) {
        if (isDetached()) {
            return;
        }
        super.updateState(channelID, state);
    }

    @Override
    protected boolean isLinked(ChannelUID channelUID) {
        return !isDetached() && super.isLinked(channelUID);
    }

    @Override
    protected boolean isLinked(String channelId) {
        return !isDetached() && super.isLinked(channelId);
    }

    /**
     * @return true once the handler is disposed or the framework has removed its callback; status and channel updates
     *         are then dropped instead of being logged as warnings by the framework
     */
    private boolean isDetached() {
        return disposed || getCallback() == null;
    }

    private boolean isBridgeOnline() {
        Bridge bridge = getBridge();
        return bridge != null && bridge.getStatus() == ThingStatus.ONLINE;
    }

    private void scheduleConnect(Duration delay) {
        synchronized (lifecycleLock) {
            if (disposed || stopped || connecting || connectJob != null) {
                return;
            }
            connectJob = scheduler.schedule(this::runConnect, delay.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void cancelConnectJob() {
        ScheduledFuture<?> job = connectJob;
        if (job != null) {
            job.cancel(true);
            connectJob = null;
        }
    }

    private void runConnect() {
        synchronized (lifecycleLock) {
            if (disposed || stopped) {
                connectJob = null;
                return;
            }
            // connectJob stays set while connecting, so dispose() can interrupt a blocked connection attempt
            connecting = true;
        }
        boolean retry = false;
        try {
            if (!isBridgeOnline()) {
                endGrace();
                updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE);
                return;
            }
            establishSession();
        } catch (UnsupportedDeviceException e) {
            stopped = true;
            endGrace();
            closeSessionAndDisconnect();
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, e.getMessage());
        } catch (JoinRejectedException e) {
            // no reconnect until the configuration changes, which re-initializes the Thing
            stopped = true;
            endGrace();
            closeSessionAndDisconnect();
            logFailure("Join of {} rejected: {}", address, e.getMessage());
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, e.getMessage());
        } catch (GeberitProtocolException e) {
            closeSessionAndDisconnect();
            onSetupFailure("Session setup with {} failed: {}", e.getMessage());
            retry = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            closeSession();
        } catch (RuntimeException e) {
            logger.warn("Unexpected error during session setup with {}", address, e);
            closeSessionAndDisconnect();
            onSetupFailure("Session setup with {} failed: {}", e.getMessage());
            retry = true;
        } finally {
            synchronized (lifecycleLock) {
                connecting = false;
                connectJob = null;
            }
        }
        if (retry) {
            scheduleConnect(inGrace ? graceRetryDelay : reconnectDelay);
        }
    }

    /**
     * Records a failed connection attempt; the Thing only goes OFFLINE when no grace period is running.
     */
    private void onSetupFailure(String message, @Nullable String reason) {
        String text = reason != null ? reason : "Session setup failed";
        lastFailure = text;
        if (inGrace) {
            logger.debug(message + ", retrying", address, text);
        } else {
            logFailure(message, address, text);
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, text);
        }
    }

    /**
     * Reconnects after an unexpected loss of the session without changing the Thing status, unless no session is
     * established within the grace period. Short Bluetooth link drops (supervision timeouts at the proxy) are thereby
     * not visible as OFFLINE. A session in which the device never answered gets no grace period, so a device that
     * connects but does not answer still goes OFFLINE.
     *
     * @param proven whether the device answered in the lost session
     */
    private void reconnectWithinGracePeriod(String reason, boolean proven) {
        if (disposed || stopped) {
            return;
        }
        if (proven) {
            logger.debug("Connection to {} lost ({}), reconnecting", address, reason);
            startGrace(reason);
        } else if (!inGrace) {
            // the session failed before the device answered once, e.g. a device that connects but never answers
            lastFailure = reason;
            logFailure("Connection to {} lost: {}", address, reason);
            updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, reason);
        }
        scheduleConnect(inGrace ? graceRetryDelay : reconnectDelay);
    }

    /**
     * @param reason status text if the grace period ends before an attempt failed; {@code null} for a generic text
     */
    private void startGrace(@Nullable String reason) {
        synchronized (lifecycleLock) {
            if (disposed || stopped || inGrace) {
                return;
            }
            inGrace = true;
            lastFailure = reason;
            graceJob = scheduler.schedule(this::expireGrace, gracePeriod.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void endGrace() {
        synchronized (lifecycleLock) {
            inGrace = false;
            ScheduledFuture<?> job = graceJob;
            if (job != null) {
                job.cancel(false);
                graceJob = null;
            }
        }
    }

    private void expireGrace() {
        String reason;
        synchronized (lifecycleLock) {
            if (!inGrace) {
                // a session was established in the meantime
                return;
            }
            inGrace = false;
            graceJob = null;
            if (disposed || stopped || connecting) {
                // a running attempt sets the status itself: ONLINE on success, OFFLINE with its error on failure
                return;
            }
            String failure = lastFailure;
            reason = failure != null ? failure : "No connection within " + gracePeriod.toSeconds() + " s";
        }
        if (sessionEstablished) {
            return;
        }
        logFailure("No session with {} within {} s: {}", address, gracePeriod.toSeconds(), reason);
        updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, reason);
        if (sessionEstablished) {
            // a session setup completed concurrently and its ONLINE may have been overwritten
            updateStatus(ThingStatus.ONLINE);
        }
    }

    private void establishSession()
            throws GeberitProtocolException, UnsupportedDeviceException, JoinRejectedException, InterruptedException {
        BluetoothDevice dev = device;
        GattDataChannel.connect(dev, CONNECT_TIMEOUT, SERVICE_DISCOVERY_TIMEOUT);

        logDeviceInfo(dev);
        GattDataChannel channel = GattDataChannel.find(dev);
        GeberitSession newSession = new GeberitSession(channel.createWriter(dev, scheduler), timeouts);
        session = newSession;
        channel.enableNotifications(dev, NOTIFY_ENABLE_TIMEOUT);
        logger.debug("Notifications enabled on {} (handle {})", channel.getNotifyCharacteristic().getUuid(),
                channel.getNotifyCharacteristic().getHandle());

        SessionInfo info = newSession.open();
        if (info.series() != SERIES_DUOFRESH) {
            throw new UnsupportedDeviceException(info.series());
        }
        updateDeviceProperties(newSession.getClient(), info);
        new JoinProcedure(joinProgressTimeout).join(newSession.getClient(), info.inventory(), info.series(),
                info.variant(), config.pin);
        ClockSynchronizer.Result clockResult = new ClockSynchronizer(clock).synchronize(newSession.getClient(),
                info.inventory());
        logger.debug("Clock synchronisation of {}: {}", address, clockResult);

        if (session != newSession || disposed) {
            throw new GeberitProtocolException("Connection lost during session setup");
        }
        inventory = info.inventory();
        lastValues.clear();
        unreadable.clear();
        dataPointNotificationsEnabled = false;
        synchronizeChannels(info.inventory());
        newSession.getClient().setNotificationListener(this::onDataPointNotification);

        failureLogged = false;
        sessionProven = false;
        sessionEstablished = true;
        endGrace();
        logger.debug("Session with {} established, {} data points in inventory", address, info.inventory().size());
        updateStatus(ThingStatus.ONLINE);
        startPolling();
    }

    /**
     * Removes channels the device does not support and re-creates supported channels that were removed earlier.
     */
    private void synchronizeChannels(Map<Integer, InventoryEntry> supported) {
        ThingHandlerCallback callback = getCallback();
        ThingBuilder builder = editThing();
        boolean changed = false;
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            ChannelUID uid = channel.getUID(getThing().getUID());
            boolean present = getThing().getChannel(uid) != null;
            if (!channel.isSupportedBy(supported) && present) {
                logger.debug("Removing channel {}: data point not in inventory", uid);
                builder.withoutChannel(uid);
                changed = true;
            } else if (channel.isSupportedBy(supported) && !present && callback != null) {
                builder.withChannel(callback.createChannelBuilder(uid, channel.getChannelTypeUID())
                        .withLabel(channel.getLabel()).build());
                changed = true;
            }
        }
        if (changed) {
            updateThing(builder.build());
        }
    }

    private boolean hasChannel(DuoFreshChannel channel) {
        return getThing().getChannel(channel.getUID(getThing().getUID())) != null;
    }

    private void startPolling() {
        Duration override = pollIntervalOverride;
        long intervalMillis = override != null ? override.toMillis() : config.pollInterval * 1000L;
        synchronized (lifecycleLock) {
            cancelPollJob();
            if (!disposed) {
                pollJob = scheduler.scheduleWithFixedDelay(this::poll, 0, intervalMillis, TimeUnit.MILLISECONDS);
            }
        }
    }

    private void cancelPollJob() {
        ScheduledFuture<?> job = pollJob;
        if (job != null) {
            job.cancel(false);
            pollJob = null;
        }
    }

    /**
     * Reads the data points of all linked channels once; enables notifications after the first cycle.
     */
    private void poll() {
        GeberitSession current = session;
        if (current == null || disposed) {
            return;
        }
        Set<Integer> dataPoints = new TreeSet<>();
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            if (hasChannel(channel) && isLinked(channel.getUID(getThing().getUID()))) {
                dataPoints.addAll(channel.getReadDataPoints());
            }
        }
        dataPoints.removeAll(unreadable);
        int timeouts = 0;
        try {
            for (int dataPoint : dataPoints) {
                if (disposed) {
                    return;
                }
                if (!readAndPublish(current.getClient(), dataPoint)) {
                    timeouts++;
                }
            }
            if (!dataPoints.isEmpty() && timeouts == dataPoints.size()) {
                handleConnectionLost("No answer from device");
                return;
            }
            sessionProven = true;
            if (!dataPointNotificationsEnabled) {
                enableDataPointNotifications(current.getClient());
                dataPointNotificationsEnabled = true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (GeberitProtocolException e) {
            logger.debug("Poll of {} aborted: {}", address, e.getMessage());
        }
    }

    /**
     * Reads one data point and updates all channels using it.
     *
     * @return false if the read timed out
     * @throws GeberitProtocolException if the session is closed or sending fails
     */
    private boolean readAndPublish(Ble20Client client, int dataPoint)
            throws GeberitProtocolException, InterruptedException {
        try {
            lastValues.put(dataPoint, client.read(DataPointAddress.of(dataPoint)));
            publish(dataPoint);
            return true;
        } catch (Ble20Client.RequestTimeoutException e) {
            logger.debug("Read of data point {} timed out", dataPoint);
            return false;
        } catch (Ble20StatusException e) {
            if (e.getStatus().isPermanent()) {
                logger.debug("Data point {} is not readable ({}), not reading it again this session", dataPoint,
                        e.getStatus());
                unreadable.add(dataPoint);
                lastValues.remove(dataPoint);
                publish(dataPoint);
            } else {
                logger.debug("Read of data point {} failed: {}", dataPoint, e.getStatus());
            }
            return true;
        }
    }

    private void publish(int dataPoint) {
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            if (channel.getReadDataPoints().contains(dataPoint) && hasChannel(channel)) {
                updateState(channel.getUID(getThing().getUID()), stateOf(channel));
            }
        }
    }

    private State stateOf(DuoFreshChannel channel) {
        if (channel.getKind() == ValueKind.REMAINING) {
            return ChannelValueMapper.remaining(lastValues.get(channel.getStateDataPoint()),
                    lastValues.get(DuoFreshChannel.DP_FILTER_UPTIME));
        }
        byte[] raw = lastValues.get(channel.getStateDataPoint());
        return raw == null ? UnDefType.UNDEF : ChannelValueMapper.toState(channel.getKind(), raw);
    }

    private void enableDataPointNotifications(Ble20Client client)
            throws GeberitProtocolException, InterruptedException {
        Set<Integer> dataPoints = new TreeSet<>();
        for (DuoFreshChannel channel : DuoFreshChannel.values()) {
            InventoryEntry entry = inventory.get(channel.getStateDataPoint());
            if (channel.isPushed() && hasChannel(channel) && entry != null && entry.behavior() == Behavior.STATUS) {
                dataPoints.add(channel.getStateDataPoint());
            }
        }
        for (int dataPoint : dataPoints) {
            try {
                client.enableNotification(DataPointAddress.of(dataPoint));
            } catch (Ble20StatusException | Ble20Client.RequestTimeoutException e) {
                logger.debug("Notifications for data point {} not enabled: {}", dataPoint, e.getMessage());
            }
        }
        logger.debug("Notifications requested for data points {}", dataPoints);
    }

    /**
     * Called on the notification thread; must not block. The device addresses notifications of scalar data points
     * with instance 0 (observed on hardware), so instance 0 counts as the scalar value.
     */
    private void onDataPointNotification(DataPointAddress address, byte[] value) {
        if (address.hasInstance() && address.instance() != 0) {
            return;
        }
        sessionProven = true;
        byte[] previous = lastValues.put(address.dataPoint(), value);
        if (previous == null || !Arrays.equals(previous, value)) {
            // the device repeats unchanged values several times per second, e.g. the ambient light
            publish(address.dataPoint());
        }
    }

    private void refresh(DuoFreshChannel channel) {
        GeberitSession current = session;
        if (current == null) {
            return;
        }
        try {
            for (int dataPoint : channel.getReadDataPoints()) {
                if (!unreadable.contains(dataPoint)) {
                    readAndPublish(current.getClient(), dataPoint);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (GeberitProtocolException e) {
            logger.debug("Refresh of {} failed: {}", channel, e.getMessage());
        }
    }

    private void write(DuoFreshChannel channel, Command command) {
        GeberitSession current = session;
        InventoryEntry entry = inventory.get(channel.getCommandDataPoint());
        if (current == null || entry == null) {
            logger.debug("Ignoring command {} for read-only or unavailable channel {}", command, channel);
            return;
        }
        if ((channel.getKind() == ValueKind.RESET || channel.getKind() == ValueKind.PULSE) && command != OnOffType.ON) {
            return;
        }
        long value;
        try {
            value = ChannelValueMapper.toRaw(channel.getKind(), command);
        } catch (IllegalArgumentException e) {
            logger.debug("{}", e.getMessage());
            return;
        }
        if (!ValueCodec.isInRange(entry, value)) {
            logger.debug("Value {} for {} is outside {}..{}, not written", value, channel, entry.minUnsigned(),
                    entry.maxUnsigned());
            return;
        }
        byte[] last = lastValues.get(channel.getCommandDataPoint());
        byte[] payload = ValueCodec.encode(entry, value, last == null ? ValueCodec.UNKNOWN_LENGTH : last.length);
        Ble20Client client = current.getClient();
        try {
            try {
                client.write(DataPointAddress.of(channel.getCommandDataPoint()), payload);
            } catch (Ble20StatusException e) {
                logger.debug("Device rejected {} for {}: {}", command, channel, e.getStatus());
            }
            afterWrite(client, channel);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (GeberitProtocolException e) {
            logger.debug("Writing {} to {} failed: {}", command, channel, e.getMessage());
        }
    }

    private void afterWrite(Ble20Client client, DuoFreshChannel channel)
            throws GeberitProtocolException, InterruptedException {
        if (channel.getKind() == ValueKind.PULSE) {
            updateState(channel.getUID(getThing().getUID()), OnOffType.OFF);
        } else if (channel.getKind() == ValueKind.RESET) {
            updateState(channel.getUID(getThing().getUID()), OnOffType.OFF);
            readAndPublish(client, DuoFreshChannel.DP_FILTER_STATUS);
            readAndPublish(client, DuoFreshChannel.DP_FILTER_UPTIME);
        } else if (channel.getStateDataPoint() != DuoFreshChannel.NONE) {
            readAndPublish(client, channel.getStateDataPoint());
        }
    }

    private void handleConnectionLost(String reason) {
        boolean proven = sessionProven;
        closeSessionAndDisconnect();
        reconnectWithinGracePeriod(reason, proven);
    }

    private void logDeviceInfo(BluetoothDevice dev) {
        if (!logger.isDebugEnabled()) {
            return;
        }
        logger.debug("Connected to {}: name '{}', manufacturer id {}", address, dev.getName(), dev.getManufacturerId());
        for (BluetoothService service : dev.getServices()) {
            logger.debug("  service {}", service.getUuid());
            for (BluetoothCharacteristic characteristic : service.getCharacteristics()) {
                logger.debug("    characteristic {} handle {} properties 0x{}", characteristic.getUuid(),
                        characteristic.getHandle(), Integer.toHexString(characteristic.getProperties()));
            }
        }
    }

    private void updateDeviceProperties(Ble20Client client, SessionInfo info) throws InterruptedException {
        Map<String, String> properties = editProperties();
        properties.put(Thing.PROPERTY_VENDOR, VENDOR);
        properties.put(Thing.PROPERTY_MODEL_ID, modelName(info.variant()));
        Map<Integer, InventoryEntry> inventory = info.inventory();
        putProperty(properties, client, inventory, DP_DEVICE_NUMBER, PROPERTY_DEVICE_NUMBER);
        putProperty(properties, client, inventory, DP_DEVICE_PRODUCTION_DATE, PROPERTY_PRODUCTION_DATE);
        putProperty(properties, client, inventory, DP_DEVICE_SAP_NUMBER, PROPERTY_SAP_NUMBER);
        putProperty(properties, client, inventory, DP_PCB_SERIAL_NUMBER, Thing.PROPERTY_SERIAL_NUMBER);
        putProperty(properties, client, inventory, DP_FW_TS_VERSION, Thing.PROPERTY_FIRMWARE_VERSION);
        putProperty(properties, client, inventory, DP_FW_RS_VERSION, PROPERTY_FIRMWARE_RS_VERSION);
        putProperty(properties, client, inventory, DP_HW_RS_VERSION, Thing.PROPERTY_HARDWARE_VERSION);
        putProperty(properties, client, inventory, DP_UNIQUE_DEVICE_NUMBER, PROPERTY_UNIQUE_DEVICE_NUMBER);
        putProperty(properties, client, inventory, DP_NAME, PROPERTY_NAME);
        updateProperties(properties);
    }

    private void putProperty(Map<String, String> properties, Ble20Client client, Map<Integer, InventoryEntry> inventory,
            int dataPoint, String property) throws InterruptedException {
        InventoryEntry entry = inventory.get(dataPoint);
        if (entry == null) {
            return;
        }
        try {
            String value = formatPropertyValue(entry, client.read(DataPointAddress.of(dataPoint)));
            if (value != null) {
                properties.put(property, value);
            }
        } catch (GeberitProtocolException e) {
            logger.debug("Skipping property {}: {}", property, e.getMessage());
        }
    }

    /**
     * Formats a raw identity value for display as Thing property.
     *
     * @param entry inventory entry of the data point
     * @param raw raw value
     * @return the formatted value, or {@code null} if empty
     */
    public static @Nullable String formatPropertyValue(InventoryEntry entry, byte[] raw) {
        Object value = ValueCodec.decode(entry.dataType(), raw);
        if (value == null) {
            return null;
        }
        if (value instanceof Long number && entry.dataType().isTimestamp()) {
            return number == 0 ? null : Instant.ofEpochSecond(number).atOffset(ZoneOffset.UTC).toLocalDate().toString();
        }
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * @param variant device variant
     * @return the model name
     */
    public static String modelName(int variant) {
        return switch (variant) {
            case VARIANT_MANUAL -> "DuoFresh Manual";
            case VARIANT_AUTOMATIC -> "DuoFresh Automatic";
            default -> "DuoFresh";
        };
    }

    private void closeSession() {
        synchronized (lifecycleLock) {
            cancelPollJob();
        }
        sessionEstablished = false;
        sessionProven = false;
        GeberitSession current = session;
        session = null;
        if (current != null) {
            current.getClient().setNotificationListener(null);
            current.close();
        }
    }

    private void closeSessionAndDisconnect() {
        closeSession();
        if (!disposed) {
            device.disconnect();
        }
    }

    private void logFailure(String message, Object... arguments) {
        if (failureLogged) {
            logger.debug(message, arguments);
        } else {
            failureLogged = true;
            logger.info(message, arguments);
        }
    }
}
