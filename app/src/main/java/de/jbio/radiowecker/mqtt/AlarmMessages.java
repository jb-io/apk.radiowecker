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
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Retained alarm messages: the list on {@code <base>/alarms}, every alarm on
 * {@code <base>/alarms/<id>} and the Home Assistant switches. Alarms that were published
 * before but no longer exist are removed. Plain Java.
 */
public final class AlarmMessages {

    @NonNull
    public final List<OutgoingMessage> messages;
    /** The ids of the published alarms, to be passed as previous ids next time. */
    @NonNull
    public final Set<Long> ids;

    private AlarmMessages(List<OutgoingMessage> messages, Set<Long> ids) {
        this.messages = Collections.unmodifiableList(messages);
        this.ids = Collections.unmodifiableSet(ids);
    }

    /**
     * @param alarms      the alarms in the REST API format.
     * @param discovery   null if Home Assistant discovery is disabled.
     * @param previousIds the ids published last time (possibly by an earlier process).
     */
    @NonNull
    public static AlarmMessages build(@NonNull MqttTopics topics, @Nullable HaDiscovery discovery,
                                      @NonNull JsonArray alarms, @NonNull Set<Long> previousIds) {
        List<OutgoingMessage> messages = new ArrayList<>();
        Set<Long> ids = new TreeSet<>();
        messages.add(OutgoingMessage.retained(topics.alarms(), alarms.toString()));
        for (JsonElement element : alarms) {
            if (!element.isJsonObject()) continue;
            JsonObject alarm = element.getAsJsonObject();
            Long id = getId(alarm);
            if (id == null) continue;
            ids.add(id);
            messages.add(OutgoingMessage.retained(topics.alarm(id), alarm.toString()));
            if (discovery != null) {
                messages.add(discovery.alarmSwitch(id, label(alarm)));
            }
        }
        for (Long id : previousIds) {
            if (ids.contains(id)) continue;
            messages.add(OutgoingMessage.clear(topics.alarm(id)));
            if (discovery != null) {
                messages.add(discovery.clearAlarmSwitch(id));
            }
        }
        return new AlarmMessages(messages, ids);
    }

    /**
     * @return e.g. "Alarm 07:00 (Work)".
     */
    @NonNull
    static String label(@NonNull JsonObject alarm) {
        String time = getString(alarm, "time");
        String name = getString(alarm, "name");
        StringBuilder label = new StringBuilder("Alarm");
        if (time != null) {
            label.append(' ').append(time);
        }
        if (name != null && !name.trim().isEmpty()) {
            label.append(" (").append(name.trim()).append(')');
        }
        return label.toString();
    }

    @Nullable
    private static Long getId(JsonObject alarm) {
        JsonElement id = alarm.get("id");
        if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        long value = id.getAsLong();
        return (value >= 0) ? value : null;
    }

    @Nullable
    private static String getString(JsonObject json, String key) {
        JsonElement value = json.get(key);
        if (value == null || !value.isJsonPrimitive()) return null;
        return value.getAsString();
    }
}
