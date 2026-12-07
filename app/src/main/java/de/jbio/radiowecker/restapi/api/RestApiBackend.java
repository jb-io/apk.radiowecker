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

import java.util.List;

import de.jbio.radiowecker.models.SimpleTime;

/**
 * Access to the app state needed by the REST API. Decouples {@link RestApiController} from
 * Android so that it can be unit tested with a fake. All methods are called on server
 * worker threads.
 */
public interface RestApiBackend {

    /**
     * A configured favorite radio station.
     */
    final class RadioStationInfo {
        public final int index;
        @Nullable
        public final String name;
        @Nullable
        public final String countryCode;

        public RadioStationInfo(int index, @Nullable String name, @Nullable String countryCode) {
            this.index = index;
            this.name = name;
            this.countryCode = countryCode;
        }
    }

    /**
     * Values used for fields that are omitted when creating (or replacing) an alarm. They
     * are the same defaults the alarm screen uses for new alarms.
     */
    final class AlarmDefaults {
        @Nullable
        public final String name;
        @Nullable
        public final String soundUri;
        public final int radioStationIndex;

        public AlarmDefaults(@Nullable String name, @Nullable String soundUri,
                             int radioStationIndex) {
            this.name = name;
            this.soundUri = soundUri;
            this.radioStationIndex = radioStationIndex;
        }
    }

    @NonNull
    List<SimpleTime> getAlarms();

    @Nullable
    SimpleTime getAlarm(long id);

    /**
     * Persists a new alarm and reschedules. Sets and returns the new id, -1 on failure.
     */
    long createAlarm(@NonNull SimpleTime alarm);

    /**
     * Persists an existing alarm and reschedules.
     */
    void updateAlarm(@NonNull SimpleTime alarm);

    /**
     * Deletes the alarm and reschedules.
     *
     * @return false if it does not exist.
     */
    boolean deleteAlarm(long id);

    @NonNull
    AlarmDefaults getAlarmDefaults();

    /**
     * @return the configured favorite stations, ordered by index.
     */
    @NonNull
    List<RadioStationInfo> getRadioStations();

    boolean isAlarmRinging();

    @Nullable
    SimpleTime getRingingAlarm();

    /**
     * Requests to stop the ringing alarm (asynchronous).
     */
    void stopAlarm();

    /**
     * Requests to snooze the ringing alarm (asynchronous).
     */
    void snoozeAlarm();

    @NonNull
    String getAppVersionName();

    int getAppVersionCode();

    long currentTimeMillis();
}
