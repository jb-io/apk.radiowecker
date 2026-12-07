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

package de.jbio.radiowecker.restapi;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import de.jbio.radiowecker.BuildConfig;
import de.jbio.radiowecker.DataSource;
import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnAlarmEntryChanged;
import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.radiostreamapi.models.FavoriteRadioStations;
import de.jbio.radiowecker.radiostreamapi.models.RadioStation;
import de.jbio.radiowecker.receivers.WakeUpReceiver;
import de.jbio.radiowecker.restapi.api.RestApiBackend;
import de.jbio.radiowecker.services.AlarmHandlerService;
import de.jbio.radiowecker.services.AlarmNotificationService;

/**
 * {@link RestApiBackend} on top of the app's alarm storage and scheduling.
 * <p>
 * Alarm changes use the same calls as the alarm screen (SetAlarmClockActivity): persist via
 * {@link DataSource} (which publishes the webhook ALARM_CHANGED event and UI events) and
 * reschedule via {@link WakeUpReceiver#schedule}, which also updates notifications and
 * widgets. Stop and snooze send the same broadcasts as the alarm notification buttons.
 */
public final class AndroidRestApiBackend implements RestApiBackend {

    private final Context context;

    public AndroidRestApiBackend(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @NonNull
    @Override
    public List<SimpleTime> getAlarms() {
        DataSource db = new DataSource(context);
        try {
            db.open();
            return db.getAlarms();
        } finally {
            db.close();
        }
    }

    @Nullable
    @Override
    public SimpleTime getAlarm(long id) {
        DataSource db = new DataSource(context);
        try {
            db.open();
            return db.getAlarmEntry(id);
        } finally {
            db.close();
        }
    }

    @Override
    public long createAlarm(@NonNull SimpleTime alarm) {
        DataSource db = new DataSource(context);
        try {
            db.open();
            SimpleTime saved = db.save(alarm);
            if (saved == null || saved.id == -1L) return -1L;
            // DataSource does not publish an event for new alarms. An open alarm screen
            // needs it to show alarms created via the API.
            AppEventBus.publish(new OnAlarmEntryChanged(copy(saved)));
            WakeUpReceiver.schedule(context, db);
            return saved.id;
        } finally {
            db.close();
        }
    }

    @Override
    public void updateAlarm(@NonNull SimpleTime alarm) {
        DataSource db = new DataSource(context);
        try {
            db.open();
            // The saved object is handed over to the UI thread by the change event.
            db.save(copy(alarm));
            WakeUpReceiver.schedule(context, db);
        } finally {
            db.close();
        }
    }

    @Override
    public boolean deleteAlarm(long id) {
        DataSource db = new DataSource(context);
        try {
            db.open();
            SimpleTime alarm = db.getAlarmEntry(id);
            if (alarm == null) return false;
            db.delete(alarm);
            AlarmNotificationService.cancelNotification(context);
            WakeUpReceiver.schedule(context, db);
            return true;
        } finally {
            db.close();
        }
    }

    @NonNull
    @Override
    public AlarmDefaults getAlarmDefaults() {
        return new AlarmDefaults(
                context.getString(R.string.alarm),
                Settings.getDefaultAlarmTone(context),
                Settings.getDefaultRadioStation(context)
        );
    }

    @NonNull
    @Override
    public List<RadioStationInfo> getRadioStations() {
        FavoriteRadioStations favorites = Settings.getFavoriteRadioStations(context);
        List<RadioStationInfo> stations = new ArrayList<>();
        for (int i = 0; i < FavoriteRadioStations.getMaxNumEntries(); i++) {
            RadioStation station = favorites.get(i);
            if (station != null) {
                stations.add(new RadioStationInfo(i, station.name, station.countryCode));
            }
        }
        return stations;
    }

    @Override
    public boolean isAlarmRinging() {
        return AlarmHandlerService.alarmIsRunning();
    }

    @Nullable
    @Override
    public SimpleTime getRingingAlarm() {
        return AlarmHandlerService.getCurrentlyActiveAlarm();
    }

    @Override
    public void stopAlarm() {
        context.sendBroadcast(AlarmHandlerService.getStopIntent(context));
    }

    @Override
    public void snoozeAlarm() {
        context.sendBroadcast(AlarmHandlerService.getSnoozeIntent(context));
    }

    @NonNull
    @Override
    public String getAppVersionName() {
        return BuildConfig.VERSION_NAME;
    }

    @Override
    public int getAppVersionCode() {
        return BuildConfig.VERSION_CODE;
    }

    @Override
    public long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    private static SimpleTime copy(SimpleTime alarm) {
        SimpleTime copy = new SimpleTime(alarm.toBundle());
        // the bundle maps a missing value to 0
        copy.nextEventAfter = alarm.nextEventAfter;
        return copy;
    }
}
