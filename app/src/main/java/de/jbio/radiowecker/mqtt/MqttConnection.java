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

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.MqttClientExecutorConfig;
import com.hivemq.client.mqtt.MqttClientTransportConfig;
import com.hivemq.client.mqtt.MqttClientTransportConfigBuilder;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.lifecycle.MqttClientDisconnectedContext;
import com.hivemq.client.mqtt.lifecycle.MqttDisconnectSource;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException;
import com.hivemq.client.mqtt.mqtt3.message.auth.Mqtt3SimpleAuth;
import com.hivemq.client.mqtt.mqtt3.message.auth.Mqtt3SimpleAuthBuilder;
import com.hivemq.client.mqtt.mqtt3.message.connect.Mqtt3Connect;
import com.hivemq.client.mqtt.mqtt3.message.connect.Mqtt3ConnectBuilder;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * One MQTT 3.1.1 connection based on the asynchronous HiveMQ client, with last will on the
 * availability topic and an own reconnect loop with exponential backoff (a fresh client per
 * attempt, triggered immediately when the network becomes available).
 * <p>
 * All methods and callbacks run on the session's single executor thread; HiveMQ callbacks
 * are handed over to it. Nothing here blocks except {@link #close(long)}.
 */
final class MqttConnection {

    /** Callbacks, invoked on the executor thread. */
    interface Listener {
        void onConnected();

        void onMessage(@NonNull String topic, @NonNull byte[] payload, boolean retained);

        void onStatusChanged();
    }

    private static final String TAG = MqttConnection.class.getSimpleName();
    /** Long keep alive: fewer wakeups during the night, lost connections take longer. */
    private static final int KEEP_ALIVE_SECONDS = 120;
    private static final long CONNECT_TIMEOUT_SECONDS = 15;

    private final MqttConfig config;
    private final MqttTopics topics;
    private final ScheduledExecutorService executor;
    private final Listener listener;
    private final ReconnectBackoff backoff = new ReconnectBackoff(new Random());

    @Nullable
    private Mqtt3AsyncClient client;
    private boolean connected;
    private boolean connecting;
    @Nullable
    private ScheduledFuture<?> reconnectFuture;
    /** Read by HiveMQ threads to drop connections that completed too late. */
    private volatile boolean closed;
    private volatile int generation;

    MqttConnection(@NonNull MqttConfig config, @NonNull ScheduledExecutorService executor,
                   @NonNull Listener listener) {
        this.config = config;
        this.topics = new MqttTopics(config.baseTopic);
        this.executor = executor;
        this.listener = listener;
    }

    boolean isConnected() {
        return connected;
    }

    @NonNull
    String getServerAddress() {
        return config.host + ":" + config.port + (config.tls ? " (TLS)" : "");
    }

    void connect() {
        if (closed || connected || connecting) return;
        cancelReconnect();
        connecting = true;
        setStatus(MqttStatus.State.CONNECTING, getServerAddress());
        final int attempt = ++generation;
        final Mqtt3AsyncClient newClient;
        try {
            newClient = buildClient(attempt);
        } catch (RuntimeException e) {
            // e.g. IllegalArgumentException for an invalid client id or host
            Log.e(TAG, "Invalid MQTT configuration", e);
            connecting = false;
            setStatus(MqttStatus.State.CONFIG_ERROR, e.getMessage());
            return;
        }
        client = newClient;
        newClient.connect(buildConnect()).whenComplete((connAck, error) -> {
            if (error == null && (closed || attempt != generation)) {
                newClient.disconnect();
                return;
            }
            post(() -> onConnectResult(attempt, error));
        });
    }

    /**
     * Reconnects right away if the connection is down, instead of waiting for the backoff.
     */
    void onNetworkAvailable() {
        if (closed || connected || connecting) return;
        backoff.reset();
        connect();
    }

    void publish(@NonNull OutgoingMessage message) {
        Mqtt3AsyncClient current = client;
        if (!connected || current == null) return;
        try {
            current.publish(Mqtt3Publish.builder()
                            .topic(message.topic)
                            .qos(MqttQos.AT_LEAST_ONCE)
                            .payload(message.payload.getBytes(StandardCharsets.UTF_8))
                            .retain(message.retain)
                            .build())
                    .whenComplete((result, error) -> {
                        if (error != null) {
                            Log.w(TAG, "Failed to publish " + message.topic, error);
                        }
                    });
        } catch (RuntimeException e) {
            Log.w(TAG, "Invalid message " + message.topic, e);
        }
    }

    void subscribe(@NonNull String topicFilter) {
        Mqtt3AsyncClient current = client;
        if (!connected || current == null) return;
        try {
            current.subscribeWith()
                    .topicFilter(topicFilter)
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .callback(publish -> {
                        String topic = publish.getTopic().toString();
                        byte[] payload = publish.getPayloadAsBytes();
                        boolean retained = publish.isRetain();
                        post(() -> listener.onMessage(topic, payload, retained));
                    })
                    .send()
                    .whenComplete((subAck, error) -> {
                        if (error != null) {
                            Log.w(TAG, "Failed to subscribe to " + topicFilter, error);
                        }
                    });
        } catch (RuntimeException e) {
            Log.w(TAG, "Invalid topic filter " + topicFilter, e);
        }
    }

    void unsubscribe(@NonNull String topicFilter) {
        Mqtt3AsyncClient current = client;
        if (!connected || current == null) return;
        try {
            current.unsubscribeWith().topicFilter(topicFilter).send();
        } catch (RuntimeException e) {
            Log.w(TAG, "Invalid topic filter " + topicFilter, e);
        }
    }

    /**
     * Publishes "offline" and disconnects. Blocks the executor thread for at most
     * {@code timeoutMillis}.
     */
    void close(long timeoutMillis) {
        closed = true;
        cancelReconnect();
        Mqtt3AsyncClient current = client;
        boolean wasConnected = connected;
        connected = false;
        connecting = false;
        client = null;
        if (current == null) return;
        try {
            CompletableFuture<Void> done = wasConnected
                    ? current.publish(offlineMessage())
                    .handle((result, error) -> null)
                    .thenCompose(ignored -> current.disconnect())
                    : current.disconnect();
            done.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // e.g. the offline message is not acknowledged on a dead connection: do not leave
            // the client (and its Netty thread) running until the keep alive times out
            Log.w(TAG, "Disconnect timed out", e);
            current.disconnect();
        } catch (ExecutionException | RuntimeException e) {
            Log.w(TAG, "Disconnect did not complete cleanly", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Mqtt3AsyncClient buildClient(int attempt) {
        MqttClientTransportConfigBuilder transport = MqttClientTransportConfig.builder()
                .serverHost(stripBrackets(config.host))
                .serverPort(config.port)
                .socketConnectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .mqttConnectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (config.tls) {
            transport = transport.sslWithDefaultConfig();
        }
        return MqttClient.builder()
                .useMqttVersion3()
                .identifier(config.clientId)
                .transportConfig(transport.build())
                .executorConfig(MqttClientExecutorConfig.builder().nettyThreads(1).build())
                .addDisconnectedListener(context -> onDisconnected(attempt, context))
                .buildAsync();
    }

    private Mqtt3Connect buildConnect() {
        Mqtt3ConnectBuilder builder = Mqtt3Connect.builder()
                .cleanSession(true)
                .keepAlive(KEEP_ALIVE_SECONDS)
                .willPublish(offlineMessage());
        if (!config.username.isEmpty()) {
            Mqtt3SimpleAuthBuilder.Complete auth = Mqtt3SimpleAuth.builder()
                    .username(config.username);
            if (!config.password.isEmpty()) {
                auth = auth.password(config.password.getBytes(StandardCharsets.UTF_8));
            }
            builder = builder.simpleAuth(auth.build());
        }
        return builder.build();
    }

    private Mqtt3Publish offlineMessage() {
        return Mqtt3Publish.builder()
                .topic(topics.availability())
                .qos(MqttQos.AT_LEAST_ONCE)
                .payload(MqttTopics.OFFLINE.getBytes(StandardCharsets.UTF_8))
                .retain(true)
                .build();
    }

    private void onConnectResult(int attempt, @Nullable Throwable error) {
        if (closed || attempt != generation) return;
        connecting = false;
        if (error != null) {
            Throwable cause = unwrap(error);
            Log.w(TAG, "MQTT connection failed: " + describe(cause));
            if (isRejectedCredentials(cause)) {
                backoff.escalate();
            }
            setStatus(MqttStatus.State.DISCONNECTED, describe(cause));
            scheduleReconnect();
            return;
        }
        Log.i(TAG, "MQTT connected to " + getServerAddress());
        connected = true;
        backoff.reset();
        setStatus(MqttStatus.State.CONNECTED, getServerAddress());
        publish(OutgoingMessage.retained(topics.availability(), MqttTopics.ONLINE));
        listener.onConnected();
    }

    /** Called on a HiveMQ thread. */
    private void onDisconnected(int attempt, MqttClientDisconnectedContext context) {
        if (closed || context.getSource() == MqttDisconnectSource.USER) return;
        Throwable cause = context.getCause();
        post(() -> {
            // failed connection attempts are handled in onConnectResult()
            if (closed || attempt != generation || !connected) return;
            Log.w(TAG, "MQTT connection lost: " + describe(cause));
            connected = false;
            setStatus(MqttStatus.State.DISCONNECTED, describe(cause));
            scheduleReconnect();
        });
    }

    private void scheduleReconnect() {
        if (closed || (reconnectFuture != null && !reconnectFuture.isDone())) return;
        long delay = backoff.nextDelayMillis();
        Log.d(TAG, "Reconnecting in " + delay + " ms");
        try {
            reconnectFuture = executor.schedule(this::connect, delay, TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            Log.w(TAG, "Executor already shut down", e);
        }
    }

    private void cancelReconnect() {
        if (reconnectFuture != null) {
            reconnectFuture.cancel(false);
            reconnectFuture = null;
        }
    }

    private void setStatus(MqttStatus.State state, @Nullable String detail) {
        MqttStatus.set(state, detail);
        listener.onStatusChanged();
    }

    private void post(Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    Log.e(TAG, "MQTT task failed", e);
                }
            });
        } catch (RuntimeException e) {
            // RejectedExecutionException after shutdown
            Log.d(TAG, "Executor already shut down");
        }
    }

    private static Throwable unwrap(Throwable error) {
        Throwable result = error;
        while (result instanceof CompletionException && result.getCause() != null) {
            result = result.getCause();
        }
        return result;
    }

    private static boolean isRejectedCredentials(Throwable error) {
        if (!(error instanceof Mqtt3ConnAckException)) return false;
        Mqtt3ConnAckReturnCode code =
                ((Mqtt3ConnAckException) error).getMqttMessage().getReturnCode();
        return code == Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD
                || code == Mqtt3ConnAckReturnCode.NOT_AUTHORIZED
                || code == Mqtt3ConnAckReturnCode.IDENTIFIER_REJECTED;
    }

    @NonNull
    private static String describe(@Nullable Throwable error) {
        if (error == null) return "unknown error";
        if (error instanceof Mqtt3ConnAckException) {
            return "connection refused: " + ((Mqtt3ConnAckException) error).getMqttMessage()
                    .getReturnCode().name().toLowerCase(Locale.ROOT);
        }
        Throwable cause = (error.getCause() != null) ? error.getCause() : error;
        String message = cause.getMessage();
        return (message != null && !message.isEmpty())
                ? message : cause.getClass().getSimpleName();
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }
}
