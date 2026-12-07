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

import androidx.annotation.NonNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Serializes {@link AlarmEvent}s into the documented payload formats (see docs/webhooks.md).
 * The JSON is built with Gson's tree model, so no reflection and no ProGuard rules are needed.
 * Reusable by all sinks (webhooks, REST API, MQTT).
 */
public final class AlarmEventFormatter {

    private final ZoneId zoneId;

    public AlarmEventFormatter() {
        this(ZoneId.systemDefault());
    }

    public AlarmEventFormatter(@NonNull ZoneId zoneId) {
        this.zoneId = zoneId;
    }

    @NonNull
    public String toJsonString(@NonNull AlarmEvent event) {
        return toJson(event).toString();
    }

    @NonNull
    public JsonObject toJson(@NonNull AlarmEvent event) {
        JsonObject json = new JsonObject();
        json.addProperty("event", event.type.key());
        json.addProperty("timestamp", formatTimestamp(event.timestampMillis));
        json.addProperty("timestampMillis", event.timestampMillis);
        json.addProperty("test", event.test);
        if (event.change != null) {
            json.addProperty("change", event.change.key());
        }
        if (event.type == AlarmEvent.Type.ALARM_SNOOZED) {
            json.addProperty("autoSnooze", event.autoSnooze);
        }
        if (event.alarm != null) {
            json.add("alarm", toJson(event.alarm));
        }
        return json;
    }

    @NonNull
    public JsonObject toJson(@NonNull AlarmInfo alarm) {
        JsonObject json = new JsonObject();
        json.addProperty("id", alarm.id);
        json.addProperty("name", alarm.name);
        json.addProperty("time", alarm.getTimeString());
        json.addProperty("hour", alarm.hour);
        json.addProperty("minute", alarm.minute);
        json.addProperty("second", alarm.second);
        json.addProperty("enabled", alarm.enabled);
        json.addProperty("recurring", alarm.isRecurring());
        JsonArray days = new JsonArray();
        for (String day : alarm.getDays()) {
            days.add(day);
        }
        json.add("days", days);
        json.addProperty("vibrate", alarm.vibrate);
        json.addProperty("radioStationIndex", alarm.radioStationIndex);
        json.addProperty("radioStationName", alarm.radioStationName);
        json.addProperty("autoSnoozeCount", alarm.autoSnoozeCount);
        if (alarm.nextAlarmMillis != null) {
            json.addProperty("nextAlarm", formatTimestamp(alarm.nextAlarmMillis));
            json.addProperty("nextAlarmMillis", alarm.nextAlarmMillis);
        }
        return json;
    }

    /**
     * @return a flat, ordered subset of the event for URL query strings (HTTP GET).
     */
    @NonNull
    public Map<String, String> toQueryParameters(@NonNull AlarmEvent event) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("event", event.type.key());
        params.put("timestamp", formatTimestamp(event.timestampMillis));
        if (event.test) {
            params.put("test", "true");
        }
        if (event.change != null) {
            params.put("change", event.change.key());
        }
        if (event.type == AlarmEvent.Type.ALARM_SNOOZED) {
            params.put("autoSnooze", String.valueOf(event.autoSnooze));
        }
        if (event.alarm != null) {
            putAlarmParameters(params, event.alarm);
        }
        return params;
    }

    private void putAlarmParameters(Map<String, String> params, AlarmInfo alarm) {
        params.put("alarmId", String.valueOf(alarm.id));
        if (alarm.name != null) {
            params.put("alarmName", alarm.name);
        }
        params.put("alarmTime", alarm.getTimeString());
        params.put("alarmEnabled", String.valueOf(alarm.enabled));
        if (alarm.isRecurring()) {
            params.put("alarmDays", String.join(",", alarm.getDays()));
        }
        if (alarm.radioStationName != null) {
            params.put("radioStation", alarm.radioStationName);
        }
    }

    @NonNull
    String formatTimestamp(long millis) {
        return Instant.ofEpochMilli(millis)
                .atZone(zoneId)
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
