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

/**
 * Builds the topics below the configured base topic (see docs/mqtt.md). The layout of
 * availability, state and single value topics matches the Device Info MQTT app.
 */
public final class MqttTopics {

    public static final String ONLINE = "online";
    public static final String OFFLINE = "offline";

    static final String AVAILABILITY = "availability";
    static final String STATE = "state";
    static final String ALARMS = "alarms";
    static final String EVENT = "event";
    static final String COMMAND = "cmd";
    static final String COMMAND_RESULT = "cmd_result";

    private final String base;

    public MqttTopics(@NonNull String baseTopic) {
        this.base = baseTopic;
    }

    @NonNull
    public String base() {
        return base;
    }

    @NonNull
    public String availability() {
        return sub(AVAILABILITY);
    }

    @NonNull
    public String state() {
        return sub(STATE);
    }

    /**
     * @param path a field of the state, nested fields separated by "/".
     */
    @NonNull
    public String field(@NonNull String path) {
        return sub(path);
    }

    @NonNull
    public String alarms() {
        return sub(ALARMS);
    }

    @NonNull
    public String alarm(long id) {
        return sub(ALARMS + "/" + id);
    }

    @NonNull
    public String event() {
        return sub(EVENT);
    }

    /**
     * @return the subscription filter for all commands.
     */
    @NonNull
    public String commandFilter() {
        return sub(COMMAND + "/#");
    }

    @NonNull
    public String command(@NonNull String name) {
        return sub(COMMAND + "/" + name);
    }

    @NonNull
    public String commandResult() {
        return sub(COMMAND_RESULT);
    }

    /**
     * @return the command name ("alarm/stop", "alarms/3/set", ...) of a topic below
     * {@code <base>/cmd/}, null for other topics.
     */
    @Nullable
    public String commandName(@NonNull String topic) {
        String prefix = sub(COMMAND + "/");
        if (!topic.startsWith(prefix) || topic.length() == prefix.length()) return null;
        return topic.substring(prefix.length());
    }

    private String sub(String path) {
        return base + "/" + path;
    }
}
