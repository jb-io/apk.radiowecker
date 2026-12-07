/*
 * NightDream
 * Copyright (C) 2025 Stefan Fruhner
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

package de.jbio.radiowecker.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.integrations.IntegrationService;
import de.jbio.radiowecker.services.CheckChargingStateJob;
import de.jbio.radiowecker.services.ScreenWatcherService;
import de.jbio.radiowecker.services.SqliteIntentService;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = BootReceiver.class.getSimpleName();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null) {
            Log.i(TAG, "BootReceiver: " + intent.getAction());
        }
        resetFlashlightState(context, intent);
        try {
            Utility.createNotificationChannels(context);
            PowerConnectionReceiver.schedule(context);
            ScheduledAutoStartReceiver.schedule(context);
            CheckChargingStateJob.schedule(context);

            SqliteIntentService.scheduleAlarm(context);

            Settings settings = new Settings(context);
            ScreenWatcherService.conditionallyStart(context, settings);
            IntegrationService.update(context);
        } catch (Exception e) {
            Log.e(TAG, "Error in onReceive", e);
        }
    }

    private static void resetFlashlightState(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Settings.resetFlashlightState(context);
        }
    }
}
