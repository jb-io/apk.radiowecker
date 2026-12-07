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

import de.jbio.radiowecker.models.SimpleTime;

/**
 * The validated, writable alarm fields of a request. Fields that were not part of the
 * request are "unset" and leave the alarm untouched when applied.
 */
public final class AlarmPatch {

    @Nullable
    Integer hour;
    @Nullable
    Integer minute;
    @Nullable
    Integer recurringDays;
    @Nullable
    Boolean enabled;
    @Nullable
    Boolean vibrate;
    @Nullable
    Integer radioStationIndex;

    boolean hasName;
    @Nullable
    String name;
    boolean hasSoundUri;
    @Nullable
    String soundUri;
    boolean hasNotBefore;
    @Nullable
    Long notBefore;

    /**
     * @return the station index to validate, null if not part of the request or "none".
     */
    @Nullable
    public Integer getRadioStationIndex() {
        if (radioStationIndex == null || radioStationIndex < 0) return null;
        return radioStationIndex;
    }

    /**
     * Fills all fields missing in the request with the defaults for new alarms. Used for
     * POST and PUT, which define the complete alarm.
     */
    public void completeWithDefaults(@NonNull RestApiBackend.AlarmDefaults defaults) {
        if (!hasName) {
            hasName = true;
            name = defaults.name;
        }
        if (recurringDays == null) {
            recurringDays = 0;
        }
        if (enabled == null) {
            enabled = true;
        }
        if (vibrate == null) {
            vibrate = false;
        }
        if (radioStationIndex == null) {
            radioStationIndex = defaults.radioStationIndex;
        }
        if (!hasSoundUri) {
            hasSoundUri = true;
            soundUri = defaults.soundUri;
        }
        if (!hasNotBefore) {
            hasNotBefore = true;
            notBefore = null;
        }
    }

    public void applyTo(@NonNull SimpleTime alarm) {
        if (hour != null) {
            alarm.hour = hour;
            alarm.second = 0;
        }
        if (minute != null) {
            alarm.min = minute;
            alarm.second = 0;
        }
        if (recurringDays != null) {
            alarm.recurringDays = recurringDays;
        }
        if (enabled != null) {
            alarm.isActive = enabled;
        }
        if (vibrate != null) {
            alarm.vibrate = vibrate;
        }
        if (radioStationIndex != null) {
            alarm.radioStationIndex = Math.max(-1, radioStationIndex);
        }
        if (hasName) {
            alarm.name = name;
        }
        if (hasSoundUri) {
            alarm.soundUri = soundUri;
        }
        if (hasNotBefore) {
            alarm.nextEventAfter = notBefore;
        }
    }
}
