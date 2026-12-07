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

import androidx.annotation.Nullable;

import java.util.Set;
import java.util.TreeSet;

/**
 * Snapshot of the device and night clock state published on {@code <base>/state}.
 * Mutable value object, filled by {@link DeviceStateReader} and the alarm status.
 * Null means "unknown".
 */
public final class DeviceState {

    /** Reasons for the publication, e.g. "start", "interval", "power". */
    public final Set<String> triggers = new TreeSet<>();
    public long timestampMillis;

    // battery and power (ported from the Device Info MQTT app)
    @Nullable
    public Integer soc;
    public boolean charging;
    @Nullable
    public String chargeStatus;
    @Nullable
    public String powerSource;
    @Nullable
    public Double temperatureC;
    @Nullable
    public Integer voltageMv;
    @Nullable
    public Boolean chargeRecommended;
    public int chargeLower;
    public int chargeUpper;
    public boolean displayOn;
    public long uptimeSeconds;

    // night clock
    public boolean radioPlaying;
    @Nullable
    public String radioStation;
    @Nullable
    public String radioTitle;
    public boolean alarmRinging;
    @Nullable
    public Long ringingAlarmId;
    @Nullable
    public String nextAlarm;
    @Nullable
    public Long nextAlarmId;
    @Nullable
    public String appVersion;
}
