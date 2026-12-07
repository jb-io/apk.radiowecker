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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.restapi.api.RestApiBackend;
import de.jbio.radiowecker.restapi.api.RestApiController;

public class MqttApiTest {

    static final long NOW = 1796625000000L;

    private FakeBackend backend;
    private MqttApi api;
    private TimeZone defaultTimeZone;

    @Before
    public void setUp() {
        defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        backend = new FakeBackend();
        api = new MqttApi(new RestApiController(backend, () -> ZoneId.of("UTC")));
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(defaultTimeZone);
    }

    private JsonObject run(String name, String payload) {
        return api.execute(MqttCommand.parse(name, payload.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void createAndSwitchAlarm() {
        JsonObject created = run("alarms/create", "{\"time\":\"06:45\",\"days\":[\"MO\"]}");
        assertEquals("alarms/create", created.get("command").getAsString());
        assertTrue(created.get("ok").getAsBoolean());
        assertEquals(201, created.get("status").getAsInt());
        JsonObject alarm = created.getAsJsonObject("response");
        assertEquals("06:45", alarm.get("time").getAsString());
        long id = alarm.get("id").getAsLong();

        JsonObject off = run("alarms/" + id + "/set", "OFF");
        assertTrue(off.get("ok").getAsBoolean());
        assertFalse(backend.alarms.get(id).isActive);

        JsonObject patched = run("alarms/" + id + "/set", "{\"time\":\"07:15\"}");
        assertEquals(200, patched.get("status").getAsInt());
        assertEquals(7, backend.alarms.get(id).hour);
        assertEquals(15, backend.alarms.get(id).min);

        JsonObject deleted = run("alarms/" + id + "/delete", "");
        assertEquals(204, deleted.get("status").getAsInt());
        assertTrue(deleted.get("response").isJsonNull());
        assertTrue(backend.alarms.isEmpty());
    }

    @Test
    public void validationErrorsOfTheRestApi() {
        JsonObject invalid = run("alarms/create", "{\"time\":\"25:00\"}");
        assertFalse(invalid.get("ok").getAsBoolean());
        assertEquals(400, invalid.get("status").getAsInt());
        assertEquals("time must be between 00:00 and 23:59",
                invalid.get("error").getAsString());

        JsonObject malformed = run("alarms/create", "{");
        assertEquals(400, malformed.get("status").getAsInt());
        assertEquals("Malformed JSON", malformed.get("error").getAsString());

        JsonObject missing = run("alarms/99/set", "ON");
        assertEquals(404, missing.get("status").getAsInt());

        JsonObject unknown = run("alarms/1/rename", "");
        assertEquals(400, unknown.get("status").getAsInt());
        assertEquals("unknown command", unknown.get("error").getAsString());
    }

    @Test
    public void stopAndSnooze() {
        JsonObject notRinging = run("alarm/stop", "PRESS");
        assertFalse(notRinging.get("ok").getAsBoolean());
        assertEquals(409, notRinging.get("status").getAsInt());
        assertEquals(0, backend.stops);

        backend.ringing = alarm(7, 0);
        assertEquals(202, run("alarm/stop", "PRESS").get("status").getAsInt());
        assertEquals(202, run("alarm/snooze", "").get("status").getAsInt());
        assertEquals(1, backend.stops);
        assertEquals(1, backend.snoozes);
    }

    @Test
    public void refresh() {
        JsonObject result = run("refresh", "");
        assertTrue(result.get("ok").getAsBoolean());
    }

    @Test
    public void alarmsAndStatus() {
        backend.createAlarm(alarm(7, 0));
        SimpleTime disabled = alarm(9, 30);
        disabled.isActive = false;
        backend.createAlarm(disabled);

        JsonArray alarms = api.getAlarms();
        assertNotNull(alarms);
        assertEquals(2, alarms.size());

        JsonObject status = api.getStatus();
        assertNotNull(status);
        assertFalse(status.get("alarmRinging").getAsBoolean());
        assertEquals(1, status.getAsJsonObject("nextAlarm").get("id").getAsLong());
    }

    static SimpleTime alarm(int hour, int minute) {
        SimpleTime alarm = new SimpleTime();
        alarm.hour = hour;
        alarm.min = minute;
        alarm.isActive = true;
        return alarm;
    }

    static final class FakeBackend implements RestApiBackend {
        final Map<Long, SimpleTime> alarms = new LinkedHashMap<>();
        long nextId = 1;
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
            alarms.put(alarm.id, alarm);
        }

        @Override
        public boolean deleteAlarm(long id) {
            return alarms.remove(id) != null;
        }

        @NonNull
        @Override
        public AlarmDefaults getAlarmDefaults() {
            return new AlarmDefaults("Alarm", "content://default", -1);
        }

        @NonNull
        @Override
        public List<RadioStationInfo> getRadioStations() {
            return new ArrayList<>();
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
            return "1.0";
        }

        @Override
        public int getAppVersionCode() {
            return 1;
        }

        @Override
        public long currentTimeMillis() {
            return NOW;
        }
    }
}
