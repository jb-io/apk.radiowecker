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

package de.jbio.radiowecker.alarmevents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;

public class AlarmEventFormatterTest {

    // 2026-12-07T06:30:00Z
    private static final long TIMESTAMP = 1796625000000L;
    private final AlarmEventFormatter formatter = new AlarmEventFormatter(ZoneId.of("UTC"));

    private static AlarmInfo alarm() {
        return new AlarmInfo.Builder()
                .setId(3)
                .setName("Wake up")
                .setTime(6, 5, 0)
                // Monday, Wednesday and Sunday
                .setRecurringDays((1 << 1) | (1 << 3) | 1)
                .setEnabled(true)
                .setRadioStation(1, "Radio One")
                .build();
    }

    @Test
    public void serializesStartedEvent() {
        AlarmEvent event = AlarmEvent.builder(AlarmEvent.Type.ALARM_STARTED, TIMESTAMP)
                .setAlarm(alarm())
                .build();

        JsonObject json = JsonParser.parseString(formatter.toJsonString(event)).getAsJsonObject();

        assertEquals("alarm_started", json.get("event").getAsString());
        assertEquals("2026-12-07T06:30:00Z", json.get("timestamp").getAsString());
        assertEquals(TIMESTAMP, json.get("timestampMillis").getAsLong());
        assertFalse(json.get("test").getAsBoolean());
        assertFalse(json.has("change"));
        assertFalse(json.has("autoSnooze"));

        JsonObject alarm = json.getAsJsonObject("alarm");
        assertEquals(3, alarm.get("id").getAsLong());
        assertEquals("Wake up", alarm.get("name").getAsString());
        assertEquals("06:05", alarm.get("time").getAsString());
        assertTrue(alarm.get("enabled").getAsBoolean());
        assertTrue(alarm.get("recurring").getAsBoolean());
        assertEquals(3, alarm.getAsJsonArray("days").size());
        assertEquals("MONDAY", alarm.getAsJsonArray("days").get(0).getAsString());
        assertEquals("SUNDAY", alarm.getAsJsonArray("days").get(2).getAsString());
        assertEquals("Radio One", alarm.get("radioStationName").getAsString());
        assertFalse(alarm.has("nextAlarm"));
    }

    @Test
    public void serializesChangeAndSnoozeFields() {
        AlarmEvent changed = AlarmEvent.builder(AlarmEvent.Type.ALARM_CHANGED, TIMESTAMP)
                .setChange(AlarmEvent.Change.DELETED)
                .build();
        JsonObject json = formatter.toJson(changed);
        assertEquals("deleted", json.get("change").getAsString());
        assertFalse(json.has("alarm"));

        AlarmEvent snoozed = AlarmEvent.builder(AlarmEvent.Type.ALARM_SNOOZED, TIMESTAMP)
                .setAutoSnooze(true)
                .setTest(true)
                .build();
        json = formatter.toJson(snoozed);
        assertTrue(json.get("autoSnooze").getAsBoolean());
        assertTrue(json.get("test").getAsBoolean());
    }

    @Test
    public void nullNameAndNextAlarmAreSerialized() {
        AlarmInfo info = new AlarmInfo.Builder()
                .setTime(7, 0, 0)
                .setNextAlarmMillis(TIMESTAMP)
                .build();
        JsonObject json = formatter.toJson(info);

        assertTrue(json.get("name").isJsonNull());
        assertFalse(json.get("recurring").getAsBoolean());
        assertEquals(0, json.getAsJsonArray("days").size());
        assertEquals("2026-12-07T06:30:00Z", json.get("nextAlarm").getAsString());
        assertEquals(-1, json.get("radioStationIndex").getAsInt());
    }

    @Test
    public void usesConfiguredTimeZone() {
        AlarmEventFormatter berlin = new AlarmEventFormatter(ZoneId.of("Europe/Berlin"));
        assertEquals("2026-12-07T07:30:00+01:00", berlin.formatTimestamp(TIMESTAMP));
        assertEquals("2026-12-07T07:30:00.123+01:00", berlin.formatTimestamp(TIMESTAMP + 123));
    }

    @Test
    public void buildsQueryParameters() {
        AlarmEvent event = AlarmEvent.builder(AlarmEvent.Type.ALARM_CHANGED, TIMESTAMP)
                .setAlarm(alarm())
                .setChange(AlarmEvent.Change.UPDATED)
                .build();

        Map<String, String> params = formatter.toQueryParameters(event);

        assertEquals(Arrays.asList("event", "timestamp", "change", "alarmId", "alarmName",
                "alarmTime", "alarmEnabled", "alarmDays", "radioStation"),
                Arrays.asList(params.keySet().toArray()));
        assertEquals("alarm_changed", params.get("event"));
        assertEquals("updated", params.get("change"));
        assertEquals("06:05", params.get("alarmTime"));
        assertEquals("MONDAY,WEDNESDAY,SUNDAY", params.get("alarmDays"));
        assertEquals("true", params.get("alarmEnabled"));
    }

    @Test
    public void eventTypeKeys() {
        assertEquals("alarm_changed", AlarmEvent.Type.ALARM_CHANGED.key());
        assertEquals("alarm_expired", AlarmEvent.Type.ALARM_EXPIRED.key());
        assertEquals("created", AlarmEvent.Change.CREATED.key());
    }
}
