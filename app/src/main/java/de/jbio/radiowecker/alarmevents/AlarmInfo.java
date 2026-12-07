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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Immutable snapshot of an alarm entry, decoupled from the mutable
 * {@link de.jbio.radiowecker.models.SimpleTime} so that it can safely be handed to
 * background threads and event sinks.
 */
public final class AlarmInfo {

    /**
     * ISO day names in the order Monday..Sunday, each with the bit flag used by
     * {@code SimpleTime.recurringDays} (bit 0 = Sunday, ..., bit 6 = Saturday).
     */
    private static final String[] DAY_NAMES = {
            "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"
    };
    private static final int[] DAY_FLAGS = {
            1 << 1, 1 << 2, 1 << 3, 1 << 4, 1 << 5, 1 << 6, 1
    };

    public final long id;
    @Nullable
    public final String name;
    public final int hour;
    public final int minute;
    public final int second;
    public final int recurringDays;
    public final boolean enabled;
    public final boolean vibrate;
    public final int radioStationIndex;
    @Nullable
    public final String radioStationName;
    public final int autoSnoozeCount;
    @Nullable
    public final Long nextAlarmMillis;

    private AlarmInfo(Builder builder) {
        id = builder.id;
        name = builder.name;
        hour = builder.hour;
        minute = builder.minute;
        second = builder.second;
        recurringDays = builder.recurringDays;
        enabled = builder.enabled;
        vibrate = builder.vibrate;
        radioStationIndex = builder.radioStationIndex;
        radioStationName = builder.radioStationName;
        autoSnoozeCount = builder.autoSnoozeCount;
        nextAlarmMillis = builder.nextAlarmMillis;
    }

    @NonNull
    public String getTimeString() {
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
    }

    public boolean isRecurring() {
        return recurringDays != 0;
    }

    /**
     * @return the recurring days as ISO day names (MONDAY..SUNDAY), empty for one-time alarms.
     */
    @NonNull
    public List<String> getDays() {
        if (!isRecurring()) return Collections.emptyList();
        List<String> days = new ArrayList<>();
        for (int i = 0; i < DAY_NAMES.length; i++) {
            if ((recurringDays & DAY_FLAGS[i]) != 0) {
                days.add(DAY_NAMES[i]);
            }
        }
        return days;
    }

    @NonNull
    public Builder toBuilder() {
        return new Builder()
                .setId(id)
                .setName(name)
                .setTime(hour, minute, second)
                .setRecurringDays(recurringDays)
                .setEnabled(enabled)
                .setVibrate(vibrate)
                .setRadioStation(radioStationIndex, radioStationName)
                .setAutoSnoozeCount(autoSnoozeCount)
                .setNextAlarmMillis(nextAlarmMillis);
    }

    public static final class Builder {
        private long id = -1L;
        private String name;
        private int hour;
        private int minute;
        private int second;
        private int recurringDays;
        private boolean enabled;
        private boolean vibrate;
        private int radioStationIndex = -1;
        private String radioStationName;
        private int autoSnoozeCount;
        private Long nextAlarmMillis;

        @NonNull
        public Builder setId(long id) {
            this.id = id;
            return this;
        }

        @NonNull
        public Builder setName(@Nullable String name) {
            this.name = name;
            return this;
        }

        @NonNull
        public Builder setTime(int hour, int minute, int second) {
            this.hour = hour;
            this.minute = minute;
            this.second = second;
            return this;
        }

        @NonNull
        public Builder setRecurringDays(int recurringDays) {
            this.recurringDays = recurringDays;
            return this;
        }

        @NonNull
        public Builder setEnabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        @NonNull
        public Builder setVibrate(boolean vibrate) {
            this.vibrate = vibrate;
            return this;
        }

        @NonNull
        public Builder setRadioStation(int index, @Nullable String name) {
            this.radioStationIndex = index;
            this.radioStationName = name;
            return this;
        }

        @NonNull
        public Builder setAutoSnoozeCount(int autoSnoozeCount) {
            this.autoSnoozeCount = autoSnoozeCount;
            return this;
        }

        @NonNull
        public Builder setNextAlarmMillis(@Nullable Long nextAlarmMillis) {
            this.nextAlarmMillis = nextAlarmMillis;
            return this;
        }

        @NonNull
        public AlarmInfo build() {
            return new AlarmInfo(this);
        }
    }
}
