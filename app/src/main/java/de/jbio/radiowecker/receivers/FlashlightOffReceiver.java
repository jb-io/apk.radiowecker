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

package de.jbio.radiowecker.receivers;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.repositories.FlashlightProvider;

/**
 * Turns the flashlight off when its auto-off timer expires. Triggered by the AlarmManager, so
 * it also fires while the activity is in the background or the device is idle.
 */
public class FlashlightOffReceiver extends BroadcastReceiver {

    private static final int REQUEST_CODE = 1047;

    @NonNull
    public static PendingIntent getPendingIntent(@NonNull Context context) {
        Intent intent = new Intent(context, FlashlightOffReceiver.class);
        return Utility.getImmutableBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null) return;
        new FlashlightProvider(context).onAutoOffTimeReached();
    }
}
