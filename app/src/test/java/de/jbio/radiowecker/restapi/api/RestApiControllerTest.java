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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.restapi.http.HttpException;
import de.jbio.radiowecker.restapi.http.HttpRequest;
import de.jbio.radiowecker.restapi.http.HttpResponse;

public class RestApiControllerTest {

    private static final String JSON = "application/json";

    private FakeBackend backend;
    private RestApiController controller;
    private TimeZone defaultTimeZone;

    @Before
    public void setUp() {
        defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        backend = new FakeBackend();
        controller = new RestApiController(backend, () -> ZoneId.of("UTC"));
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(defaultTimeZone);
    }

    private HttpResponse call(String method, String path, @Nullable String body,
                              @Nullable String contentType) throws HttpException {
        Map<String, String> headers = new HashMap<>();
        headers.put("host", "localhost");
        if (contentType != null) {
            headers.put("content-type", contentType);
        }
        byte[] bytes = (body != null) ? body.getBytes(StandardCharsets.UTF_8) : new byte[0];
        return controller.handle(new HttpRequest(method, path, null, headers, bytes));
    }

    private HttpResponse call(String method, String path, @Nullable String body)
            throws HttpException {
        return call(method, path, body, JSON);
    }

    private HttpResponse get(String path) throws HttpException {
        return call("GET", path, null, null);
    }

    private void assertStatus(int expected, String method, String path, @Nullable String body,
                              @Nullable String contentType) {
        try {
            HttpResponse response = call(method, path, body, contentType);
            assertEquals(expected, response.status);
        } catch (HttpException e) {
            assertEquals(e.getMessage(), expected, e.getStatus());
        }
    }

    private static JsonElement json(HttpResponse response) {
        return JsonParser.parseString(response.getBodyAsString());
    }

    private SimpleTime addAlarm(int hour, int minute, boolean enabled) {
        SimpleTime alarm = new SimpleTime(hour, minute);
        alarm.isActive = enabled;
        alarm.name = "Alarm " + hour;
        backend.createAlarm(alarm);
        return alarm;
    }

    @Test
    public void listsAlarms() throws Exception {
        addAlarm(7, 0, true);
        addAlarm(8, 30, false);
        HttpResponse response = get("/api/v1/alarms");
        assertEquals(200, response.status);
        JsonArray array = json(response).getAsJsonArray();
        assertEquals(2, array.size());
        assertEquals("07:00", array.get(0).getAsJsonObject().get("time").getAsString());
        assertEquals(1, array.get(0).getAsJsonObject().get("id").getAsLong());
    }

    @Test
    public void getsSingleAlarm() throws Exception {
        SimpleTime alarm = addAlarm(7, 0, true);
        alarm.radioStationIndex = 1;
        JsonObject json = json(get("/api/v1/alarms/" + alarm.id)).getAsJsonObject();
        assertEquals("Radio Two", json.get("radioStationName").getAsString());
        assertStatus(404, "GET", "/api/v1/alarms/999", null, null);
        assertStatus(400, "GET", "/api/v1/alarms/abc", null, null);
        assertStatus(400, "GET", "/api/v1/alarms/-1", null, null);
        assertStatus(400, "GET", "/api/v1/alarms/12345678901234567890", null, null);
    }

    @Test
    public void createsAlarmWithDefaults() throws Exception {
        HttpResponse response = call("POST", "/api/v1/alarms", "{\"time\":\"06:45\"}");
        assertEquals(201, response.status);
        assertEquals("/api/v1/alarms/1", response.getHeaders().get("Location"));
        JsonObject json = json(response).getAsJsonObject();
        assertEquals(1, json.get("id").getAsLong());
        assertEquals("Alarm", json.get("name").getAsString());
        assertTrue(json.get("enabled").getAsBoolean());
        assertEquals(0, json.get("radioStationIndex").getAsInt());
        assertEquals("content://default", json.get("alarmSound").getAsString());
        assertEquals("2026-12-07T06:45:00Z", json.get("nextAlarm").getAsString());
        assertEquals(1, backend.alarms.size());
    }

    @Test
    public void createValidatesInput() {
        assertStatus(400, "POST", "/api/v1/alarms", "{\"name\":\"x\"}", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "{\"time\":\"07:00\",\"radioStationIndex\":3}",
                JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "{\"time\":", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "{\"time\":\"07:00\"} x", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "{'time':'07:00'}", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "[1,2]", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "", JSON);
        assertStatus(400, "POST", "/api/v1/alarms", "null", JSON);
        assertTrue(backend.alarms.isEmpty());
    }

    @Test
    public void rejectsInvalidUtf8() {
        Map<String, String> headers = new HashMap<>();
        headers.put("content-type", JSON);
        byte[] body = {'{', '"', 'n', 'a', 'm', 'e', '"', ':', '"', (byte) 0xff, '"', '}'};
        try {
            controller.handle(new HttpRequest("PATCH", "/api/v1/alarms/1", null, headers, body));
            fail();
        } catch (HttpException e) {
            assertEquals(400, e.getStatus());
        }
    }

    @Test
    public void requiresJsonContentTypeForChanges() {
        addAlarm(7, 0, true);
        assertStatus(415, "POST", "/api/v1/alarms", "{\"time\":\"07:00\"}", null);
        assertStatus(415, "POST", "/api/v1/alarms", "{\"time\":\"07:00\"}", "text/plain");
        assertStatus(415, "PATCH", "/api/v1/alarms/1", "{}", "application/json; charset=latin1");
        assertStatus(415, "POST", "/api/v1/alarms/active/stop", null, null);
        assertStatus(200, "PATCH", "/api/v1/alarms/1", "{}", "Application/JSON; charset=UTF-8");
    }

    @Test
    public void replacesAlarm() throws Exception {
        SimpleTime alarm = addAlarm(7, 0, true);
        alarm.vibrate = true;
        alarm.nextEventAfter = 1L;
        alarm.numAutoSnoozeCycles = 2;
        HttpResponse response = call("PUT", "/api/v1/alarms/" + alarm.id,
                "{\"hour\":9,\"minute\":10,\"days\":[\"SA\",\"SU\"],\"name\":\"Weekend\"}");
        assertEquals(200, response.status);
        SimpleTime saved = backend.alarms.get(alarm.id);
        assertEquals(9, saved.hour);
        assertEquals(10, saved.min);
        assertEquals((1 << 6) | 1, saved.recurringDays);
        assertEquals("Weekend", saved.name);
        assertFalse(saved.vibrate);
        assertTrue(saved.isActive);
        assertNull(saved.nextEventAfter);
        assertEquals(2, saved.numAutoSnoozeCycles);
        assertEquals(1, backend.updates);
        assertStatus(404, "PUT", "/api/v1/alarms/99", "{\"time\":\"07:00\"}", JSON);
        assertStatus(400, "PUT", "/api/v1/alarms/" + alarm.id, "{\"name\":\"x\"}", JSON);
    }

    @Test
    public void patchesAlarm() throws Exception {
        SimpleTime alarm = addAlarm(7, 0, true);
        HttpResponse response = call("PATCH", "/api/v1/alarms/" + alarm.id,
                "{\"enabled\":false,\"radioStationIndex\":null}");
        assertEquals(200, response.status);
        JsonObject json = json(response).getAsJsonObject();
        assertFalse(json.get("enabled").getAsBoolean());
        assertEquals(-1, json.get("radioStationIndex").getAsInt());
        assertTrue(json.get("nextAlarm").isJsonNull());
        assertEquals("Alarm 7", json.get("name").getAsString());
        assertEquals(1, backend.updates);
        assertStatus(404, "PATCH", "/api/v1/alarms/42", "{}", JSON);
        assertStatus(400, "PATCH", "/api/v1/alarms/" + alarm.id, "{\"hour\":25}", JSON);
        assertEquals(1, backend.updates);
    }

    @Test
    public void deletesAlarm() throws Exception {
        SimpleTime alarm = addAlarm(7, 0, true);
        HttpResponse response = call("DELETE", "/api/v1/alarms/" + alarm.id, null, null);
        assertEquals(204, response.status);
        assertFalse(response.hasBody());
        assertTrue(backend.alarms.isEmpty());
        assertStatus(404, "DELETE", "/api/v1/alarms/" + alarm.id, null, null);
    }

    @Test
    public void listsRadioStations() throws Exception {
        JsonArray array = json(get("/api/v1/radio-stations")).getAsJsonArray();
        assertEquals(2, array.size());
        JsonObject second = array.get(1).getAsJsonObject();
        assertEquals(1, second.get("index").getAsInt());
        assertEquals("Radio Two", second.get("name").getAsString());
        assertEquals("DE", second.get("countryCode").getAsString());
    }

    @Test
    public void reportsStatus() throws Exception {
        addAlarm(8, 0, true);
        addAlarm(7, 0, true);
        addAlarm(6, 45, false);
        JsonObject json = json(get("/api/v1/status")).getAsJsonObject();
        assertEquals("1.2.3", json.get("version").getAsString());
        assertEquals(123, json.get("versionCode").getAsInt());
        assertEquals(1, json.get("apiVersion").getAsInt());
        assertEquals("2026-12-07T06:30:00Z", json.get("time").getAsString());
        assertFalse(json.get("alarmRinging").getAsBoolean());
        assertTrue(json.get("ringingAlarm").isJsonNull());
        assertEquals("07:00",
                json.get("nextAlarm").getAsJsonObject().get("time").getAsString());

        backend.ringing = new SimpleTime(6, 30);
        json = json(get("/api/v1/status")).getAsJsonObject();
        assertTrue(json.get("alarmRinging").getAsBoolean());
        assertEquals("06:30",
                json.get("ringingAlarm").getAsJsonObject().get("time").getAsString());
    }

    @Test
    public void controlsRingingAlarm() throws Exception {
        assertStatus(409, "POST", "/api/v1/alarms/active/stop", null, JSON);
        assertStatus(409, "POST", "/api/v1/alarms/active/snooze", null, JSON);
        backend.ringing = new SimpleTime(6, 30);
        assertEquals(202, call("POST", "/api/v1/alarms/active/snooze", null).status);
        assertEquals(202, call("POST", "/api/v1/alarms/active/stop", null).status);
        assertEquals(1, backend.stops);
        assertEquals(1, backend.snoozes);
    }

    @Test
    public void unknownRoutes() {
        assertStatus(404, "GET", "/api/v1/unknown", null, null);
        assertStatus(405, "DELETE", "/api/v1/alarms", null, null);
        assertStatus(405, "GET", "/api/v1/alarms/active/stop", null, null);
    }

    private static final class FakeBackend implements RestApiBackend {
        final Map<Long, SimpleTime> alarms = new LinkedHashMap<>();
        long nextId = 1;
        int updates = 0;
        int stops = 0;
        int snoozes = 0;
        SimpleTime ringing = null;

        @NonNull
        @Override
        public List<SimpleTime> getAlarms() {
            return new ArrayList<>(alarms.values());
        }

        @Nullable
        @Override
        public SimpleTime getAlarm(long id) {
            return alarms.get(id);
        }

        @Override
        public long createAlarm(@NonNull SimpleTime alarm) {
            alarm.id = nextId++;
            alarms.put(alarm.id, alarm);
            return alarm.id;
        }

        @Override
        public void updateAlarm(@NonNull SimpleTime alarm) {
            updates++;
            alarms.put(alarm.id, alarm);
        }

        @Override
        public boolean deleteAlarm(long id) {
            return alarms.remove(id) != null;
        }

        @NonNull
        @Override
        public AlarmDefaults getAlarmDefaults() {
            return new AlarmDefaults("Alarm", "content://default", 0);
        }

        @NonNull
        @Override
        public List<RadioStationInfo> getRadioStations() {
            List<RadioStationInfo> stations = new ArrayList<>();
            stations.add(new RadioStationInfo(0, "Radio One", "GB"));
            stations.add(new RadioStationInfo(1, "Radio Two", "DE"));
            return stations;
        }

        @Override
        public boolean isAlarmRinging() {
            return ringing != null;
        }

        @Nullable
        @Override
        public SimpleTime getRingingAlarm() {
            return ringing;
        }

        @Override
        public void stopAlarm() {
            stops++;
        }

        @Override
        public void snoozeAlarm() {
            snoozes++;
        }

        @NonNull
        @Override
        public String getAppVersionName() {
            return "1.2.3";
        }

        @Override
        public int getAppVersionCode() {
            return 123;
        }

        @Override
        public long currentTimeMillis() {
            return AlarmJsonTest.NOW;
        }
    }
}
