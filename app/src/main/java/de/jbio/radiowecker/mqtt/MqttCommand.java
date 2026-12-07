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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import de.jbio.radiowecker.restapi.api.RestApiController;

/**
 * An MQTT command (topic {@code <base>/cmd/<name>}) translated to a call of the REST API
 * controller, so that MQTT uses exactly the same validation and alarm backend.
 * <pre>
 * alarms/create       POST   /api/v1/alarms               payload: alarm JSON
 * alarms/{id}/set     PATCH  /api/v1/alarms/{id}          payload: JSON or ON/OFF
 * alarms/{id}/delete  DELETE /api/v1/alarms/{id}
 * alarm/stop          POST   /api/v1/alarms/active/stop
 * alarm/snooze        POST   /api/v1/alarms/active/snooze
 * refresh             republish everything
 * </pre>
 */
public final class MqttCommand {

    public enum Type {
        /** A call of the REST API controller. */
        API,
        /** Republish state, alarms and discovery. */
        REFRESH,
        /** Unknown command or invalid payload, see {@link #error}. */
        INVALID
    }

    static final int MAX_PAYLOAD_BYTES = 16 * 1024;
    private static final int MAX_ID_LENGTH = 18;
    private static final String ALARMS_PATH = RestApiController.BASE_PATH + "/alarms";
    private static final byte[] EMPTY_OBJECT = "{}".getBytes(StandardCharsets.UTF_8);

    @NonNull
    public final String name;
    @NonNull
    public final Type type;
    @Nullable
    public final String method;
    @Nullable
    public final String path;
    @NonNull
    private final byte[] body;
    @Nullable
    public final String error;

    private MqttCommand(@NonNull String name, @NonNull Type type, @Nullable String method,
                        @Nullable String path, @NonNull byte[] body, @Nullable String error) {
        this.name = name;
        this.type = type;
        this.method = method;
        this.path = path;
        this.body = body;
        this.error = error;
    }

    @NonNull
    public byte[] getBody() {
        return body.clone();
    }

    /**
     * @param name    the topic part after {@code <base>/cmd/}.
     * @param payload the raw message payload.
     */
    @NonNull
    public static MqttCommand parse(@NonNull String name, @NonNull byte[] payload) {
        if (payload.length > MAX_PAYLOAD_BYTES) return invalid(name, "payload too large");
        String[] parts = name.split("/", -1);
        if (parts.length == 1 && "refresh".equals(parts[0])) {
            return new MqttCommand(name, Type.REFRESH, null, null, new byte[0], null);
        }
        if (parts.length == 2 && "alarm".equals(parts[0])) {
            return parseActiveAlarmCommand(name, parts[1]);
        }
        if (parts.length == 2 && "alarms".equals(parts[0]) && "create".equals(parts[1])) {
            return api(name, "POST", ALARMS_PATH, payload);
        }
        if (parts.length == 3 && "alarms".equals(parts[0])) {
            return parseAlarmCommand(name, parts[1], parts[2], payload);
        }
        return invalid(name, "unknown command");
    }

    private static MqttCommand parseActiveAlarmCommand(String name, String action) {
        if ("stop".equals(action) || "snooze".equals(action)) {
            return api(name, "POST", ALARMS_PATH + "/active/" + action, EMPTY_OBJECT);
        }
        return invalid(name, "unknown command");
    }

    private static MqttCommand parseAlarmCommand(String name, String id, String action,
                                                 byte[] payload) {
        if (!isValidId(id)) return invalid(name, "invalid alarm id");
        String path = ALARMS_PATH + "/" + id;
        switch (action) {
            case "set":
                return api(name, "PATCH", path, toPatchBody(payload));
            case "delete":
                return api(name, "DELETE", path, new byte[0]);
            default:
                return invalid(name, "unknown command");
        }
    }

    /**
     * Maps the plain payloads of switches (e.g. Home Assistant: ON/OFF) to the enabled flag,
     * everything else is passed on as JSON.
     */
    @NonNull
    static byte[] toPatchBody(@NonNull byte[] payload) {
        String text = new String(payload, StandardCharsets.UTF_8).trim()
                .toLowerCase(Locale.ROOT);
        switch (text) {
            case "on":
            case "true":
            case "1":
                return "{\"enabled\":true}".getBytes(StandardCharsets.UTF_8);
            case "off":
            case "false":
            case "0":
                return "{\"enabled\":false}".getBytes(StandardCharsets.UTF_8);
            default:
                return payload;
        }
    }

    private static boolean isValidId(String id) {
        if (id.isEmpty() || id.length() > MAX_ID_LENGTH) return false;
        for (int i = 0; i < id.length(); i++) {
            if (id.charAt(i) < '0' || id.charAt(i) > '9') return false;
        }
        return true;
    }

    private static MqttCommand api(String name, String method, String path, byte[] body) {
        return new MqttCommand(name, Type.API, method, path, body, null);
    }

    private static MqttCommand invalid(String name, String error) {
        return new MqttCommand(name, Type.INVALID, null, null, new byte[0], error);
    }
}
