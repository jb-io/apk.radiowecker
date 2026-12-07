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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.Map;

import de.jbio.radiowecker.restapi.api.RestApiController;
import de.jbio.radiowecker.restapi.http.HttpException;
import de.jbio.radiowecker.restapi.http.HttpHandler;
import de.jbio.radiowecker.restapi.http.HttpRequest;
import de.jbio.radiowecker.restapi.http.HttpResponse;
import de.jbio.radiowecker.restapi.http.HttpStatus;

/**
 * Runs MQTT commands and state queries through the REST API controller (in-process, no
 * network). Plain Java.
 */
public final class MqttApi {

    private static final String ALARMS_PATH = RestApiController.BASE_PATH + "/alarms";
    private static final String STATUS_PATH = RestApiController.BASE_PATH + "/status";

    private final HttpHandler handler;

    public MqttApi(@NonNull HttpHandler handler) {
        this.handler = handler;
    }

    /**
     * @return the JSON published to {@code <base>/cmd_result}: command, ok, status and
     * either the response of the API or an error message.
     */
    @NonNull
    public JsonObject execute(@NonNull MqttCommand command) {
        JsonObject result = new JsonObject();
        result.addProperty("command", command.name);
        if (command.type == MqttCommand.Type.INVALID) {
            return fail(result, HttpStatus.BAD_REQUEST, command.error);
        }
        if (command.type == MqttCommand.Type.REFRESH) {
            result.addProperty("ok", true);
            result.addProperty("status", HttpStatus.ACCEPTED);
            return result;
        }
        try {
            HttpResponse response = call(command.method, command.path, command.getBody());
            boolean ok = response.status >= 200 && response.status < 300;
            result.addProperty("ok", ok);
            result.addProperty("status", response.status);
            result.add("response", parseBody(response));
            return result;
        } catch (HttpException e) {
            return fail(result, e.getStatus(), e.getMessage());
        } catch (RuntimeException e) {
            return fail(result, HttpStatus.INTERNAL_SERVER_ERROR, "internal error");
        }
    }

    /**
     * @return all alarms in the REST API format, null on failure.
     */
    @Nullable
    public JsonArray getAlarms() {
        JsonElement json = get(ALARMS_PATH);
        return (json != null && json.isJsonArray()) ? json.getAsJsonArray() : null;
    }

    /**
     * @return the REST API status (alarmRinging, ringingAlarm, nextAlarm, ...), null on
     * failure.
     */
    @Nullable
    public JsonObject getStatus() {
        JsonElement json = get(STATUS_PATH);
        return (json != null && json.isJsonObject()) ? json.getAsJsonObject() : null;
    }

    @Nullable
    private JsonElement get(String path) {
        try {
            HttpResponse response = call("GET", path, new byte[0]);
            if (response.status != HttpStatus.OK) return null;
            return parseBody(response);
        } catch (HttpException | RuntimeException e) {
            return null;
        }
    }

    private HttpResponse call(String method, String path, byte[] body) throws HttpException {
        Map<String, String> headers = new HashMap<>();
        if (body.length > 0) {
            headers.put("content-type", "application/json");
        }
        return handler.handle(new HttpRequest(method, path, null, headers, body));
    }

    private static JsonElement parseBody(HttpResponse response) {
        if (!response.hasBody()) return JsonNull.INSTANCE;
        try {
            return JsonParser.parseString(response.getBodyAsString());
        } catch (JsonParseException e) {
            return JsonNull.INSTANCE;
        }
    }

    private static JsonObject fail(JsonObject result, int status, @Nullable String error) {
        result.addProperty("ok", false);
        result.addProperty("status", status);
        result.addProperty("error", (error != null) ? error : "error");
        return result;
    }
}
