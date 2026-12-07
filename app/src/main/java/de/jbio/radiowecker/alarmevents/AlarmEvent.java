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
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Immutable alarm event that is distributed to all {@link AlarmEventSink}s
 * (webhooks, and later the REST API and MQTT).
 */
public final class AlarmEvent {

    public enum Type {
        /** An alarm was created, modified, enabled/disabled or deleted. */
        ALARM_CHANGED,
        /** An alarm started ringing. */
        ALARM_STARTED,
        /** A ringing alarm was stopped by the user. */
        ALARM_STOPPED,
        /** A ringing alarm was snoozed (by the user or automatically). */
        ALARM_SNOOZED,
        /** A ringing alarm stopped by itself after the ring timeout. */
        ALARM_EXPIRED;

        /** @return the lower case event name used in payloads, e.g. "alarm_started". */
        @NonNull
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Change {
        CREATED,
        UPDATED,
        DELETED;

        @NonNull
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    @NonNull
    public final Type type;
    public final long timestampMillis;
    @Nullable
    public final AlarmInfo alarm;
    /** Only set for {@link Type#ALARM_CHANGED}. */
    @Nullable
    public final Change change;
    /** Only meaningful for {@link Type#ALARM_SNOOZED}. */
    public final boolean autoSnooze;
    /** True for events triggered manually from the settings to test a sink. */
    public final boolean test;

    private AlarmEvent(Builder builder) {
        type = builder.type;
        timestampMillis = builder.timestampMillis;
        alarm = builder.alarm;
        change = builder.change;
        autoSnooze = builder.autoSnooze;
        test = builder.test;
    }

    @NonNull
    public static Builder builder(@NonNull Type type, long timestampMillis) {
        return new Builder(type, timestampMillis);
    }

    @NonNull
    @Override
    public String toString() {
        return "AlarmEvent{" + type.key()
                + (change != null ? ", change=" + change.key() : "")
                + ", alarmId=" + (alarm != null ? alarm.id : "none")
                + (test ? ", test" : "") + "}";
    }

    public static final class Builder {
        private final Type type;
        private final long timestampMillis;
        private AlarmInfo alarm;
        private Change change;
        private boolean autoSnooze;
        private boolean test;

        private Builder(@NonNull Type type, long timestampMillis) {
            this.type = type;
            this.timestampMillis = timestampMillis;
        }

        @NonNull
        public Builder setAlarm(@Nullable AlarmInfo alarm) {
            this.alarm = alarm;
            return this;
        }

        @NonNull
        public Builder setChange(@Nullable Change change) {
            this.change = change;
            return this;
        }

        @NonNull
        public Builder setAutoSnooze(boolean autoSnooze) {
            this.autoSnooze = autoSnooze;
            return this;
        }

        @NonNull
        public Builder setTest(boolean test) {
            this.test = test;
            return this;
        }

        @NonNull
        public AlarmEvent build() {
            return new AlarmEvent(this);
        }
    }
}
