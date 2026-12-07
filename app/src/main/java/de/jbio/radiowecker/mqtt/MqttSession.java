/*
 * Radiowecker
 * Copyright (C) 2026 The Radiowecker contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.jbio.radiowecker.mqtt;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import de.jbio.radiowecker.BuildConfig;
import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEventDispatcher;
import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;
import de.jbio.radiowecker.alarmevents.AlarmEventSink;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnRadioStreamMetadataUpdated;
import de.jbio.radiowecker.events.OnRadioStreamStarted;
import de.jbio.radiowecker.events.OnRadioStreamStopped;
import de.jbio.radiowecker.restapi.AndroidRestApiBackend;
import de.jbio.radiowecker.restapi.api.RestApiController;

/**
 * A running MQTT integration: connection, publication of state, alarms, events and Home
 * Assistant discovery, and execution of commands.
 * <p>
 * Everything runs on one background thread; listeners registered on other threads (alarm
 * events, app events, broadcasts) only enqueue work. Publications are debounced and only
 * made while connected; the complete state is published again after every (re)connect.
 */
final class MqttSession implements MqttConnection.Listener {

    private static final String TAG = MqttSession.class.getSimpleName();
    private static final long PUBLISH_DELAY_MILLIS = 500;
    private static final long HA_BIRTH_DELAY_MILLIS = 2_000;
    private static final long CLOSE_TIMEOUT_MILLIS = 3_000;
    private static final String TRIGGER_CONNECT = "connect";

    private final Context context;
    private final Runnable onStatusChanged;
    private final ScheduledExecutorService executor;
    private final MqttApi api;
    private final DeviceStateReader reader;
    private final MqttTopics topics;
    private final MqttConnection connection;
    private final AlarmEventSink alarmEventSink = this::onAlarmEvent;
    private final Consumer<Object> appEventListener = this::onAppEvent;
    private final BroadcastReceiver deviceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            boolean display = Intent.ACTION_SCREEN_ON.equals(action)
                    || Intent.ACTION_SCREEN_OFF.equals(action);
            post(() -> requestPublish(display ? "display" : "power"));
        }
    };

    // confined to the executor thread
    private MqttConfig config;
    @Nullable
    private ScheduledFuture<?> intervalFuture;
    @Nullable
    private ScheduledFuture<?> publishFuture;
    private final Set<String> pendingTriggers = new TreeSet<>();
    @Nullable
    private String lastAlarmsPayload;
    @Nullable
    private Set<Long> publishedAlarmIds;
    @Nullable
    private Boolean chargeRecommendation;
    private boolean chargeRecommendationLoaded;
    /** Configuration with discovery settings whose messages have to be removed. */
    @Nullable
    private MqttConfig staleDiscoveryConfig;

    @Nullable
    private volatile String radioTitle;

    MqttSession(@NonNull Context context, @NonNull MqttConfig config,
                @NonNull Runnable onStatusChanged) {
        this.context = context.getApplicationContext();
        this.config = config;
        this.topics = new MqttTopics(config.baseTopic);
        this.onStatusChanged = onStatusChanged;
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, TAG);
            thread.setDaemon(true);
            return thread;
        });
        this.api = new MqttApi(new RestApiController(
                new AndroidRestApiBackend(this.context), ZoneId::systemDefault
        ));
        this.reader = new DeviceStateReader(this.context);
        this.connection = new MqttConnection(config, executor, this);
    }

    void start() {
        registerListeners();
        post(() -> {
            scheduleInterval();
            connection.connect();
        });
    }

    /**
     * Applies settings that do not need a new connection (see
     * {@link MqttConfig#hasSameConnection}).
     */
    void update(@NonNull MqttConfig newConfig) {
        post(() -> applyConfig(newConfig));
    }

    void onNetworkAvailable() {
        post(() -> connection.onNetworkAvailable());
    }

    /**
     * Unregisters all listeners, publishes "offline" and disconnects. Blocks for a few
     * seconds at most.
     */
    void stop() {
        unregisterListeners();
        try {
            Future<?> closed = executor.submit(() -> {
                cancel(intervalFuture);
                cancel(publishFuture);
                connection.close(CLOSE_TIMEOUT_MILLIS);
                MqttStatus.set(MqttStatus.State.STOPPED, null);
            });
            closed.get(CLOSE_TIMEOUT_MILLIS + 1_000, TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            Log.w(TAG, "MQTT session did not stop cleanly", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdownNow();
        }
    }

    // --- connection callbacks (executor thread) ---------------------------------------------

    @Override
    public void onConnected() {
        clearStaleDiscovery();
        connection.subscribe(topics.commandFilter());
        HaDiscovery discovery = discovery();
        if (discovery != null) {
            connection.subscribe(discovery.statusTopic());
        }
        publishAll(TRIGGER_CONNECT);
    }

    @Override
    public void onMessage(@NonNull String topic, @NonNull byte[] payload, boolean retained) {
        HaDiscovery discovery = discovery();
        if (discovery != null && topic.equals(discovery.statusTopic())) {
            onHomeAssistantStatus(new String(payload, StandardCharsets.UTF_8).trim());
            return;
        }
        String name = topics.commandName(topic);
        if (name == null) return;
        if (retained || payload.length == 0) {
            // A retained command would be executed again after every reconnect; an empty
            // payload is used to delete a retained message.
            Log.w(TAG, "Ignoring retained or empty command " + name);
            return;
        }
        executeCommand(MqttCommand.parse(name, payload));
    }

    @Override
    public void onStatusChanged() {
        onStatusChanged.run();
    }

    // --- listeners --------------------------------------------------------------------------

    private void registerListeners() {
        AlarmEventDispatcher.getInstance().addSink(alarmEventSink);
        AppEventBus.addListener(appEventListener);
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        ContextCompat.registerReceiver(context, deviceReceiver, filter,
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void unregisterListeners() {
        AlarmEventDispatcher.getInstance().removeSink(alarmEventSink);
        AppEventBus.removeListener(appEventListener);
        try {
            context.unregisterReceiver(deviceReceiver);
        } catch (IllegalArgumentException e) {
            Log.w(TAG, "Receiver was not registered", e);
        }
    }

    /** Runs on the alarm event dispatcher thread, must not block. */
    private void onAlarmEvent(@NonNull AlarmEvent event) {
        post(() -> {
            if (!connection.isConnected()) return;
            String payload = new AlarmEventFormatter().toJsonString(event);
            connection.publish(new OutgoingMessage(topics.event(), payload, false));
            requestPublish("alarm");
        });
    }

    /** Runs on the main thread. */
    private void onAppEvent(Object event) {
        if (event instanceof OnRadioStreamMetadataUpdated) {
            radioTitle = ((OnRadioStreamMetadataUpdated) event).title;
        } else if (event instanceof OnRadioStreamStarted
                || event instanceof OnRadioStreamStopped) {
            radioTitle = null;
        } else {
            return;
        }
        post(() -> requestPublish("radio"));
    }

    // --- publishing (executor thread) -------------------------------------------------------

    private void applyConfig(MqttConfig newConfig) {
        MqttConfig old = config;
        config = newConfig;
        if (old.intervalSeconds != newConfig.intervalSeconds) {
            scheduleInterval();
        }
        boolean discoveryChanged = old.discoveryEnabled != newConfig.discoveryEnabled
                || !old.discoveryPrefix.equals(newConfig.discoveryPrefix);
        if (discoveryChanged && staleDiscoveryConfig == null) {
            // the configuration whose discovery messages are still on the broker
            staleDiscoveryConfig = old;
        }
        if (!connection.isConnected()) return;
        replaceStaleDiscovery();
        if (old.singleTopics && !newConfig.singleTopics) {
            clearSingleTopics();
        }
        requestPublish("config");
    }

    /**
     * Removes the discovery configurations published with an earlier discovery prefix (also
     * if the prefix was changed while disconnected) and publishes the current ones.
     */
    private void replaceStaleDiscovery() {
        if (!clearStaleDiscovery()) return;
        HaDiscovery discovery = discovery();
        if (discovery != null) {
            connection.subscribe(discovery.statusTopic());
            publishAll(discovery.staticConfigs());
        }
        lastAlarmsPayload = null;
    }

    /**
     * @return true if the discovery settings differ from the ones of the configurations on
     * the broker.
     */
    private boolean clearStaleDiscovery() {
        MqttConfig stale = staleDiscoveryConfig;
        staleDiscoveryConfig = null;
        if (stale == null) return false;
        HaDiscovery oldDiscovery = discovery(stale);
        HaDiscovery discovery = discovery();
        if (oldDiscovery == null) return discovery != null;
        if (discovery != null && discovery.statusTopic().equals(oldDiscovery.statusTopic())) {
            return false;
        }
        connection.unsubscribe(oldDiscovery.statusTopic());
        publishAll(oldDiscovery.clearStaticConfigs());
        for (Long id : getPublishedAlarmIds()) {
            connection.publish(oldDiscovery.clearAlarmSwitch(id));
        }
        return true;
    }

    private void onHomeAssistantStatus(String status) {
        if (!MqttTopics.ONLINE.equals(status)) return;
        // Home Assistant restarted and lost the non-retained state of its entities
        executor.schedule(() -> post(() -> publishAll("homeassistant")),
                HA_BIRTH_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void executeCommand(MqttCommand command) {
        Log.i(TAG, "MQTT command " + command.name);
        JsonObject result = api.execute(command);
        connection.publish(new OutgoingMessage(topics.commandResult(), result.toString(), false));
        if (command.type == MqttCommand.Type.REFRESH) {
            publishAll("refresh");
        } else if (command.type == MqttCommand.Type.API) {
            requestPublish("command");
        }
    }

    /**
     * Debounces publications: triggers arriving within a short time are combined into one
     * message (e.g. "trigger": "alarm,display").
     */
    private void requestPublish(String trigger) {
        pendingTriggers.add(trigger);
        if (publishFuture != null && !publishFuture.isDone()) return;
        publishFuture = executor.schedule(() -> post(this::publishPending),
                PUBLISH_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void publishPending() {
        Set<String> triggers = new TreeSet<>(pendingTriggers);
        pendingTriggers.clear();
        // all triggers may have been published by publishAll() meanwhile
        if (triggers.isEmpty() || !connection.isConnected()) return;
        publishAlarms(false);
        publishState(triggers);
    }

    private void publishAll(String trigger) {
        if (!connection.isConnected()) return;
        HaDiscovery discovery = discovery();
        if (discovery != null) {
            publishAll(discovery.staticConfigs());
        }
        publishAlarms(true);
        Set<String> triggers = new TreeSet<>(pendingTriggers);
        pendingTriggers.clear();
        triggers.add(trigger);
        publishState(triggers);
    }

    private void publishAll(Iterable<OutgoingMessage> messages) {
        for (OutgoingMessage message : messages) {
            connection.publish(message);
        }
    }

    private void publishAlarms(boolean force) {
        JsonArray alarms = api.getAlarms();
        if (alarms == null) return;
        String payload = alarms.toString();
        if (!force && payload.equals(lastAlarmsPayload)) return;
        AlarmMessages messages =
                AlarmMessages.build(topics, discovery(), alarms, getPublishedAlarmIds());
        publishAll(messages.messages);
        lastAlarmsPayload = payload;
        if (!messages.ids.equals(publishedAlarmIds)) {
            publishedAlarmIds = new TreeSet<>(messages.ids);
            MqttSettings.savePublishedAlarmIds(context, messages.ids);
        }
    }

    private void publishState(Set<String> triggers) {
        DeviceState state = buildState(triggers);
        JsonObject json = new DeviceStateFormatter(ZoneId.systemDefault()).toJson(state);
        connection.publish(OutgoingMessage.retained(topics.state(), json.toString()));
        if (!config.singleTopics) return;
        for (String[] field : DeviceStateFormatter.flatten(json)) {
            connection.publish(OutgoingMessage.retained(topics.field(field[0]), field[1]));
        }
    }

    private void clearSingleTopics() {
        JsonObject json = new DeviceStateFormatter(ZoneId.systemDefault())
                .toJson(new DeviceState());
        for (String[] field : DeviceStateFormatter.flatten(json)) {
            connection.publish(OutgoingMessage.clear(topics.field(field[0])));
        }
    }

    private DeviceState buildState(Set<String> triggers) {
        DeviceState state = new DeviceState();
        state.triggers.addAll(triggers);
        reader.read(state, radioTitle);
        state.chargeLower = config.chargeLower;
        state.chargeUpper = config.chargeUpper;
        state.chargeRecommended = updateChargeRecommendation(state);
        DeviceStateFormatter.applyAlarmStatus(state, api.getStatus());
        return state;
    }

    @Nullable
    private Boolean updateChargeRecommendation(DeviceState state) {
        if (!chargeRecommendationLoaded) {
            chargeRecommendation = MqttSettings.loadChargeRecommendation(context);
            chargeRecommendationLoaded = true;
        }
        boolean powered = state.powerSource != null && !"none".equals(state.powerSource);
        Boolean next = ChargeAdvisor.recommend(chargeRecommendation, state.soc,
                config.chargeLower, config.chargeUpper, powered);
        if (!Objects.equals(next, chargeRecommendation)) {
            chargeRecommendation = next;
            MqttSettings.saveChargeRecommendation(context, next);
        }
        return next;
    }

    private Set<Long> getPublishedAlarmIds() {
        if (publishedAlarmIds == null) {
            publishedAlarmIds = MqttSettings.loadPublishedAlarmIds(context);
        }
        return publishedAlarmIds;
    }

    @Nullable
    private HaDiscovery discovery() {
        return discovery(config);
    }

    @Nullable
    private static HaDiscovery discovery(MqttConfig config) {
        if (!config.discoveryEnabled) return null;
        HaDiscovery.Device device = new HaDiscovery.Device(
                "Radiowecker " + Build.MODEL, Build.MODEL, Build.MANUFACTURER,
                BuildConfig.VERSION_NAME
        );
        return new HaDiscovery(config.discoveryPrefix, config.clientId,
                new MqttTopics(config.baseTopic), device);
    }

    private void scheduleInterval() {
        cancel(intervalFuture);
        intervalFuture = null;
        int seconds = config.intervalSeconds;
        if (seconds <= 0) return;
        intervalFuture = executor.scheduleWithFixedDelay(
                () -> post(() -> requestPublish("interval")), seconds, seconds, TimeUnit.SECONDS
        );
    }

    private static void cancel(@Nullable Future<?> future) {
        if (future != null) {
            future.cancel(false);
        }
    }

    /**
     * Runs the task on the executor thread and catches all exceptions, so that a failing
     * publication never stops the executor or reaches the caller (e.g. the alarm flow).
     */
    private void post(Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    Log.e(TAG, "MQTT task failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            Log.d(TAG, "MQTT session already stopped");
        }
    }
}
