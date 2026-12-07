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

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import de.jbio.radiowecker.BuildConfig;
import de.jbio.radiowecker.radiostreamapi.models.RadioStation;
import de.jbio.radiowecker.services.RadioStreamService;

/**
 * Fills a {@link DeviceState} with cheap, permission-free device values: the sticky battery
 * broadcast (no receiver, no polling), the interactive state of the display, the uptime and
 * the state of the radio player.
 */
final class DeviceStateReader {

    private final Context context;

    DeviceStateReader(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    void read(@NonNull DeviceState state, @Nullable String radioTitle) {
        state.timestampMillis = System.currentTimeMillis();
        state.uptimeSeconds = SystemClock.elapsedRealtime() / 1000;
        state.appVersion = BuildConfig.VERSION_NAME;
        PowerManager powerManager = context.getSystemService(PowerManager.class);
        state.displayOn = powerManager != null && powerManager.isInteractive();
        readBattery(state);
        readRadio(state, radioTitle);
    }

    private void readBattery(DeviceState state) {
        Intent battery = context.registerReceiver(
                null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        );
        if (battery == null) return;
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) {
            state.soc = Math.max(0, Math.min(100, level * 100 / scale));
        }
        int status = battery.getIntExtra(
                BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN
        );
        int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        state.charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        state.chargeStatus = DeviceStateFormatter.chargeStatus(status);
        state.powerSource = DeviceStateFormatter.powerSource(plugged);
        int temperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        state.temperatureC = (temperature != Integer.MIN_VALUE) ? temperature / 10.0 : null;
        int voltage = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
        state.voltageMv = (voltage > 0) ? voltage : null;
    }

    /**
     * Reads the static player state. Alarms that play a radio station are reported as
     * ringing alarm, not as playing radio.
     */
    private static void readRadio(DeviceState state, @Nullable String radioTitle) {
        RadioStation station = RadioStreamService.getCurrentRadioStation();
        state.radioPlaying = RadioStreamService.isRunning
                && RadioStreamService.streamingMode == RadioStreamService.StreamingMode.RADIO;
        state.radioStation = (state.radioPlaying && station != null) ? station.name : null;
        state.radioTitle = state.radioPlaying ? radioTitle : null;
    }
}
