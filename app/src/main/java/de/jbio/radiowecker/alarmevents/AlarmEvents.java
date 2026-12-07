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

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.radiostreamapi.models.RadioStation;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Entry points used by the alarm logic to publish {@link AlarmEvent}s.
 * <p>
 * Every method only takes a cheap snapshot of the alarm on the calling thread and enqueues
 * the rest; it never throws, never blocks and never performs I/O on the calling thread.
 */
public final class AlarmEvents {

    private static final String TAG = AlarmEvents.class.getSimpleName();

    /**
     * True between ALARM_STARTED and the first end event (stopped, snoozed, expired). An alarm
     * can be ended by several components (e.g. AlarmHandlerService and RadioStreamService),
     * this guarantees at most one end event per ringing alarm.
     */
    private static final AtomicBoolean ringing = new AtomicBoolean(false);

    private AlarmEvents() {
    }

    public static void alarmChanged(@Nullable Context context, @Nullable SimpleTime alarm,
                                    @NonNull AlarmEvent.Change change) {
        publish(context, AlarmEvent.Type.ALARM_CHANGED, alarm, change, false);
    }

    public static void alarmStarted(@Nullable Context context, @Nullable SimpleTime alarm) {
        ringing.set(true);
        publish(context, AlarmEvent.Type.ALARM_STARTED, alarm, null, false);
    }

    public static void alarmStopped(@Nullable Context context, @Nullable SimpleTime alarm) {
        if (!endRinging()) return;
        publish(context, AlarmEvent.Type.ALARM_STOPPED, alarm, null, false);
    }

    public static void alarmSnoozed(@Nullable Context context, @Nullable SimpleTime alarm,
                                    boolean autoSnooze) {
        if (!endRinging()) return;
        publish(context, AlarmEvent.Type.ALARM_SNOOZED, alarm, null, autoSnooze);
    }

    public static void alarmExpired(@Nullable Context context, @Nullable SimpleTime alarm) {
        if (!endRinging()) return;
        publish(context, AlarmEvent.Type.ALARM_EXPIRED, alarm, null, false);
    }

    /**
     * @return true if an alarm was ringing, i.e. the caller shall publish its end event.
     */
    static boolean endRinging() {
        return ringing.getAndSet(false);
    }

    private static void publish(@Nullable Context context, @NonNull AlarmEvent.Type type,
                                @Nullable SimpleTime alarm, @Nullable AlarmEvent.Change change,
                                boolean autoSnooze) {
        try {
            AlarmEventDispatcher dispatcher = AlarmEventDispatcher.getInstance();
            if (context == null || !dispatcher.hasSinks()) return;
            final Context appContext = context.getApplicationContext();
            final long now = System.currentTimeMillis();
            boolean withNextAlarm = type == AlarmEvent.Type.ALARM_CHANGED
                    && change != AlarmEvent.Change.DELETED;
            final AlarmInfo snapshot = snapshot(alarm, withNextAlarm);
            dispatcher.dispatchLazily(() -> AlarmEvent.builder(type, now)
                    .setAlarm(withRadioStationName(appContext, snapshot))
                    .setChange(change)
                    .setAutoSnooze(autoSnooze)
                    .build());
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to publish alarm event " + type, e);
        }
    }

    @Nullable
    static AlarmInfo snapshot(@Nullable SimpleTime alarm, boolean withNextAlarm) {
        if (alarm == null) return null;
        Long nextAlarmMillis = (withNextAlarm && alarm.isActive) ? alarm.getMillis() : null;
        return new AlarmInfo.Builder()
                .setId(alarm.id)
                .setName(alarm.name)
                .setTime(alarm.hour, alarm.min, alarm.second)
                .setRecurringDays(alarm.recurringDays)
                .setEnabled(alarm.isActive)
                .setVibrate(alarm.vibrate)
                .setRadioStation(alarm.radioStationIndex, null)
                .setAutoSnoozeCount(alarm.numAutoSnoozeCycles)
                .setNextAlarmMillis(nextAlarmMillis)
                .build();
    }

    /**
     * Resolves the radio station name. Reads the preferences, thus must run in the background.
     */
    @Nullable
    private static AlarmInfo withRadioStationName(Context context, @Nullable AlarmInfo alarm) {
        if (alarm == null || alarm.radioStationIndex < 0) return alarm;
        RadioStation station =
                Settings.getFavoriteRadioStations(context).get(alarm.radioStationIndex);
        if (station == null) return alarm;
        return alarm.toBuilder()
                .setRadioStation(alarm.radioStationIndex, station.name)
                .build();
    }
}
