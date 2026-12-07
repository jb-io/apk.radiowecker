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

package de.jbio.radiowecker.restapi.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.restapi.http.HttpException;
import de.jbio.radiowecker.restapi.http.HttpHandler;
import de.jbio.radiowecker.restapi.http.HttpRequest;
import de.jbio.radiowecker.restapi.http.HttpResponse;
import de.jbio.radiowecker.restapi.http.HttpStatus;
import de.jbio.radiowecker.restapi.http.Router;

/**
 * The endpoints of the REST API (see docs/rest-api.md). Plain Java, all app access goes
 * through {@link RestApiBackend}.
 */
public final class RestApiController implements HttpHandler {

    public static final int API_VERSION = 1;
    public static final String BASE_PATH = "/api/v1";
    static final String ALARMS_PATH = BASE_PATH + "/alarms";
    private static final int MAX_ID_LENGTH = 18;

    private static final Gson GSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();

    private final RestApiBackend backend;
    private final Supplier<ZoneId> zoneIdSupplier;
    private final Router router = new Router();
    /**
     * Serializes read-modify-write cycles of alarms. Static because the REST API server and
     * the MQTT client use separate controller instances.
     */
    private static final Object WRITE_LOCK = new Object();

    /**
     * @param zoneIdSupplier provides the current time zone, which may change at runtime.
     */
    public RestApiController(@NonNull RestApiBackend backend,
                             @NonNull Supplier<ZoneId> zoneIdSupplier) {
        this.backend = backend;
        this.zoneIdSupplier = zoneIdSupplier;
        router.add("GET", BASE_PATH + "/status", (request, params) -> getStatus())
                .add("GET", BASE_PATH + "/radio-stations", (request, params) -> getStations())
                .add("GET", ALARMS_PATH, (request, params) -> listAlarms())
                .add("POST", ALARMS_PATH, (request, params) -> createAlarm(request))
                .add("POST", ALARMS_PATH + "/active/stop", (request, params) -> stopAlarm())
                .add("POST", ALARMS_PATH + "/active/snooze", (request, params) -> snoozeAlarm())
                .add("GET", ALARMS_PATH + "/{id}",
                        (request, params) -> getAlarm(parseId(params)))
                .add("PUT", ALARMS_PATH + "/{id}",
                        (request, params) -> replaceAlarm(parseId(params), request))
                .add("PATCH", ALARMS_PATH + "/{id}",
                        (request, params) -> patchAlarm(parseId(params), request))
                .add("DELETE", ALARMS_PATH + "/{id}",
                        (request, params) -> deleteAlarm(parseId(params)));
    }

    @NonNull
    @Override
    public HttpResponse handle(@NonNull HttpRequest request) throws HttpException {
        requireJsonContentType(request);
        return router.handle(request);
    }

    /**
     * Requests that change state must declare a JSON body. Browsers cannot send such
     * requests cross-origin without a CORS preflight (which is not supported), thus web pages
     * cannot change alarms on behalf of the user.
     */
    private static void requireJsonContentType(HttpRequest request) throws HttpException {
        String method = request.method;
        if (!"POST".equals(method) && !"PUT".equals(method) && !"PATCH".equals(method)) return;
        String contentType = request.getHeader("content-type");
        if (contentType != null) {
            String[] parts = contentType.split(";");
            boolean isJson = "application/json".equalsIgnoreCase(parts[0].trim());
            boolean isUtf8 = true;
            for (int i = 1; i < parts.length; i++) {
                String param = parts[i].trim().toLowerCase(Locale.ROOT);
                if (param.startsWith("charset=")) {
                    String charset = param.substring(8).replace("\"", "");
                    isUtf8 = "utf-8".equals(charset) || "utf8".equals(charset);
                }
            }
            if (isJson && isUtf8) return;
        }
        throw new HttpException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Content-Type must be application/json (UTF-8)");
    }

    @NonNull
    static JsonObject parseJsonObject(@NonNull HttpRequest request) throws HttpException {
        if (!request.hasBody()) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Request body must be a JSON object");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(request.getBody()))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Request body is not valid UTF-8");
        }
        JsonElement json;
        try {
            json = GSON.fromJson(text, JsonElement.class);
        } catch (JsonParseException | IllegalStateException e) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Malformed JSON");
        }
        if (json == null || !json.isJsonObject()) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Request body must be a JSON object");
        }
        return json.getAsJsonObject();
    }

    private AlarmJson alarmJson() {
        return new AlarmJson(zoneIdSupplier.get());
    }

    static long parseId(@NonNull Map<String, String> params) throws HttpException {
        String id = params.get("id");
        if (id == null || id.isEmpty() || id.length() > MAX_ID_LENGTH) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid alarm id");
        }
        for (int i = 0; i < id.length(); i++) {
            if (id.charAt(i) < '0' || id.charAt(i) > '9') {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid alarm id");
            }
        }
        return Long.parseLong(id);
    }

    private HttpResponse getStatus() {
        long now = backend.currentTimeMillis();
        Map<Integer, String> stationNames = getStationNames();
        JsonObject json = new JsonObject();
        json.addProperty("app", "Radiowecker");
        json.addProperty("version", backend.getAppVersionName());
        json.addProperty("versionCode", backend.getAppVersionCode());
        json.addProperty("apiVersion", API_VERSION);
        json.addProperty("time", alarmJson().formatTimestamp(now));
        json.addProperty("timeMillis", now);
        boolean ringing = backend.isAlarmRinging();
        json.addProperty("alarmRinging", ringing);
        SimpleTime ringingAlarm = ringing ? backend.getRingingAlarm() : null;
        json.add("ringingAlarm", toJsonOrNull(ringingAlarm, stationNames, now));
        json.add("nextAlarm", toJsonOrNull(findNextAlarm(now), stationNames, now));
        return HttpResponse.json(HttpStatus.OK, json);
    }

    @Nullable
    private SimpleTime findNextAlarm(long now) {
        SimpleTime next = null;
        long nextMillis = Long.MAX_VALUE;
        AlarmJson alarmJson = alarmJson();
        for (SimpleTime alarm : backend.getAlarms()) {
            Long millis = alarmJson.nextAlarmMillis(alarm, now);
            if (millis != null && millis < nextMillis) {
                next = alarm;
                nextMillis = millis;
            }
        }
        return next;
    }

    private JsonElement toJsonOrNull(@Nullable SimpleTime alarm, Map<Integer, String> names,
                                     long now) {
        if (alarm == null) return JsonNull.INSTANCE;
        return alarmJson().toJson(alarm, names.get(alarm.radioStationIndex), now);
    }

    private HttpResponse getStations() {
        JsonArray array = new JsonArray();
        for (RestApiBackend.RadioStationInfo station : backend.getRadioStations()) {
            JsonObject json = new JsonObject();
            json.addProperty("index", station.index);
            json.addProperty("name", station.name);
            json.addProperty("countryCode", station.countryCode);
            array.add(json);
        }
        return HttpResponse.json(HttpStatus.OK, array);
    }

    private Map<Integer, String> getStationNames() {
        Map<Integer, String> names = new HashMap<>();
        for (RestApiBackend.RadioStationInfo station : backend.getRadioStations()) {
            names.put(station.index, station.name);
        }
        return names;
    }

    private HttpResponse listAlarms() {
        long now = backend.currentTimeMillis();
        Map<Integer, String> names = getStationNames();
        JsonArray array = new JsonArray();
        AlarmJson alarmJson = alarmJson();
        for (SimpleTime alarm : backend.getAlarms()) {
            array.add(alarmJson.toJson(alarm, names.get(alarm.radioStationIndex), now));
        }
        return HttpResponse.json(HttpStatus.OK, array);
    }

    private HttpResponse getAlarm(long id) throws HttpException {
        return alarmResponse(HttpStatus.OK, requireAlarm(id));
    }

    private HttpResponse createAlarm(HttpRequest request) throws HttpException {
        AlarmPatch patch = alarmJson().parse(parseJsonObject(request), AlarmJson.Mode.CREATE);
        synchronized (WRITE_LOCK) {
            validateStation(patch);
            patch.completeWithDefaults(backend.getAlarmDefaults());
            SimpleTime alarm = new SimpleTime();
            patch.applyTo(alarm);
            long id = backend.createAlarm(alarm);
            if (id < 0) {
                throw new HttpException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save alarm");
            }
            SimpleTime saved = backend.getAlarm(id);
            return alarmResponse(HttpStatus.CREATED, (saved != null) ? saved : alarm)
                    .withHeader("Location", ALARMS_PATH + "/" + id);
        }
    }

    private HttpResponse replaceAlarm(long id, HttpRequest request) throws HttpException {
        AlarmPatch patch = alarmJson().parse(parseJsonObject(request), AlarmJson.Mode.REPLACE);
        synchronized (WRITE_LOCK) {
            SimpleTime existing = requireAlarm(id);
            validateStation(patch);
            patch.completeWithDefaults(backend.getAlarmDefaults());
            SimpleTime alarm = new SimpleTime();
            alarm.id = existing.id;
            alarm.isNextAlarm = existing.isNextAlarm;
            alarm.numAutoSnoozeCycles = existing.numAutoSnoozeCycles;
            patch.applyTo(alarm);
            return saveAndRespond(alarm);
        }
    }

    private HttpResponse patchAlarm(long id, HttpRequest request) throws HttpException {
        AlarmPatch patch = alarmJson().parse(parseJsonObject(request), AlarmJson.Mode.PATCH);
        synchronized (WRITE_LOCK) {
            SimpleTime alarm = requireAlarm(id);
            validateStation(patch);
            patch.applyTo(alarm);
            return saveAndRespond(alarm);
        }
    }

    private HttpResponse saveAndRespond(SimpleTime alarm) throws HttpException {
        backend.updateAlarm(alarm);
        SimpleTime saved = backend.getAlarm(alarm.id);
        return alarmResponse(HttpStatus.OK, (saved != null) ? saved : alarm);
    }

    private HttpResponse deleteAlarm(long id) throws HttpException {
        synchronized (WRITE_LOCK) {
            if (!backend.deleteAlarm(id)) {
                throw new HttpException(HttpStatus.NOT_FOUND, "Alarm not found");
            }
        }
        return HttpResponse.noContent();
    }

    private HttpResponse stopAlarm() throws HttpException {
        requireRingingAlarm();
        backend.stopAlarm();
        return resultResponse("stop requested");
    }

    private HttpResponse snoozeAlarm() throws HttpException {
        requireRingingAlarm();
        backend.snoozeAlarm();
        return resultResponse("snooze requested");
    }

    private void requireRingingAlarm() throws HttpException {
        if (!backend.isAlarmRinging()) {
            throw new HttpException(HttpStatus.CONFLICT, "No alarm is ringing");
        }
    }

    private static HttpResponse resultResponse(String result) {
        JsonObject json = new JsonObject();
        json.addProperty("result", result);
        return HttpResponse.json(HttpStatus.ACCEPTED, json);
    }

    private SimpleTime requireAlarm(long id) throws HttpException {
        SimpleTime alarm = backend.getAlarm(id);
        if (alarm == null) {
            throw new HttpException(HttpStatus.NOT_FOUND, "Alarm not found");
        }
        return alarm;
    }

    private void validateStation(AlarmPatch patch) throws HttpException {
        Integer index = patch.getRadioStationIndex();
        if (index == null) return;
        List<RestApiBackend.RadioStationInfo> stations = backend.getRadioStations();
        for (RestApiBackend.RadioStationInfo station : stations) {
            if (station.index == index) return;
        }
        throw new HttpException(HttpStatus.BAD_REQUEST,
                "radioStationIndex " + index + " is not a configured favorite station");
    }

    private HttpResponse alarmResponse(int status, SimpleTime alarm) {
        long now = backend.currentTimeMillis();
        String stationName = getStationNames().get(alarm.radioStationIndex);
        return HttpResponse.json(status, alarmJson().toJson(alarm, stationName, now));
    }
}
