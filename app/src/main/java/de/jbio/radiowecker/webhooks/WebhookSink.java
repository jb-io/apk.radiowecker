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

package de.jbio.radiowecker.webhooks;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;
import de.jbio.radiowecker.alarmevents.AlarmEventSink;

/**
 * {@link AlarmEventSink} that calls the configured webhook URL of an event.
 * Runs on the dispatcher thread, reads the current configuration for every event and only
 * enqueues the HTTP request.
 */
public final class WebhookSink implements AlarmEventSink {

    private static final String TAG = WebhookSink.class.getSimpleName();

    private final Context appContext;

    public WebhookSink(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    @Override
    public void onAlarmEvent(@NonNull AlarmEvent event) {
        WebhookConfig config = WebhookSettings.load(appContext);
        WebhookRequest request =
                new WebhookRequestFactory(new AlarmEventFormatter()).create(config, event);
        if (request == null) return;
        Log.d(TAG, "Sending webhook for " + event);
        WebhookClient.getInstance(appContext).send(request, null);
    }
}
