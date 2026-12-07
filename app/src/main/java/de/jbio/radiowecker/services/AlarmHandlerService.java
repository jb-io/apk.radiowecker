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

package de.jbio.radiowecker.services;

import static android.content.Context.NOTIFICATION_SERVICE;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.Nullable;

import de.jbio.radiowecker.Config;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEvents;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnAlarmDeleted;
import de.jbio.radiowecker.events.OnAlarmStarted;
import de.jbio.radiowecker.events.OnAlarmStopped;
import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.receivers.WakeUpReceiver;

import java.util.Calendar;


public class AlarmHandlerService extends BroadcastReceiver {
    private static final String TAG = AlarmHandlerService.class.getSimpleName();
    private static final String ACTION_SKIP_ALARM = "de.jbio.radiowecker.ACTION_SKIP_ALARM";
    private static final String ACTION_STOP_ALARM = "de.jbio.radiowecker.ACTION_STOP_ALARM";
    private static final String ACTION_SNOOZE_ALARM = "de.jbio.radiowecker.ACTION_SNOOZE_ALARM";


    public static boolean alarmIsRunning() {
        return (AlarmService.isRunning
                || RadioStreamService.streamingMode == RadioStreamService.StreamingMode.ALARM);
    }

    public static void start(Context context) {
        Settings settings = new Settings(context);
        boolean hasNetworkConnection = settings.radioStreamRequireWiFi ?
                Utility.hasFastNetworkConnection(context) : Utility.hasNetworkConnection(context);

        SimpleTime alarmTime = getCurrentlyActiveAlarm();

        int radioStationIndex = -1;
        if (alarmTime != null) {
            radioStationIndex = alarmTime.radioStationIndex;
        }
        Log.d(TAG, "settings.radioStreamRequireWiFi: " + settings.radioStreamRequireWiFi);
        Log.d(TAG, "hasNetworkConnection: " + hasNetworkConnection);
        Log.d(TAG, "radioStationIndex: " + radioStationIndex);
        if (radioStationIndex > -1 && hasNetworkConnection) {
            RadioStreamService.start(context, alarmTime);
        } else {
            if (RadioStreamService.streamingMode != RadioStreamService.StreamingMode.INACTIVE) {
                RadioStreamService.stop(context);
            }
            AlarmService.startAlarm(context, alarmTime);
        }
        AlarmEvents.alarmStarted(context, alarmTime);
    }

    public static void stop(Context context) {
        AlarmHandlerService.stopAlarm(context, true, false, AlarmEvent.Type.ALARM_STOPPED);
    }

    public static void stop(Context context, boolean keepRadio) {
        AlarmHandlerService.stopAlarm(context, true, keepRadio, AlarmEvent.Type.ALARM_STOPPED);
    }

    public static void snooze(final Context context) {
        AlarmHandlerService.snoozeAlarm(context);
    }

    public static void autoSnooze(final Context context) {
        SimpleTime currentAlarm = getCurrentlyActiveAlarm();
        if (currentAlarm != null
                && currentAlarm.numAutoSnoozeCycles == Settings.getAutoSnoozeCycles(context)) {
            stopAlarm(context, true, false, AlarmEvent.Type.ALARM_EXPIRED);
        } else {
            snoozeAlarm(context, true);
        }
    }

    public static void cancel(Context context) {
        WakeUpReceiver.cancelAlarm(context);
    }

    public static void set(Context context, SimpleTime time) {
        SqliteIntentService.saveTime(context, time);
    }

    public static Intent getStopIntent(Context context) {
        Intent i = new Intent(context, AlarmHandlerService.class);
        i.setAction(ACTION_STOP_ALARM);
        return i;
    }

    public static Intent getSnoozeIntent(Context context) {
        Intent i = new Intent(context, AlarmHandlerService.class);
        i.setAction(ACTION_SNOOZE_ALARM);
        return i;
    }

    public static Intent getSkipIntent(Context context, SimpleTime next) {
        Intent i = new Intent(context, AlarmHandlerService.class);
        i.putExtras(next.toBundle());
        i.setAction(AlarmHandlerService.ACTION_SKIP_ALARM);
        return i;
    }

    public static SimpleTime getCurrentlyActiveAlarm() {
        OnAlarmStarted event = AppEventBus.getStickyEvent(OnAlarmStarted.class);
        return (event != null) ? event.entry : null;
    }

    public static void stopAlarm(Context context, boolean reschedule) {
        stopAlarm(context, reschedule, false, null);
    }

    /**
     * @param stopEvent the event to publish if a running alarm was stopped, null for none.
     */
    private static void stopAlarm(Context context, boolean reschedule, boolean keepRadio,
                                  @Nullable AlarmEvent.Type stopEvent) {
        boolean isRunning = alarmIsRunning();
        SimpleTime activeAlarm = getCurrentlyActiveAlarm();
        if (isRunning) {
            AlarmService.stop(context);
        }

        if (RadioStreamService.streamingMode == RadioStreamService.StreamingMode.ALARM) {
            if (keepRadio) {
                RadioStreamService.switchToRadioMode(context);
            } else {
                RadioStreamService.stop(context);
            }
        }

        AlarmHandlerService.cancel(context);

        if (isRunning) {
            NotificationManager notificationManager =
                    (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
            notificationManager.cancel(Config.NOTIFICATION_ID_DISMISS_ALARMS);
        } else {
            AppEventBus.publish(new OnAlarmDeleted());
        }

        AlarmNotificationService.cancelNotification(context);

        if (reschedule) {
            SqliteIntentService.scheduleAlarm(context);
        }

        AppEventBus.publish(new OnAlarmStopped());

        if (isRunning && stopEvent == AlarmEvent.Type.ALARM_EXPIRED) {
            AlarmEvents.alarmExpired(context, activeAlarm);
        } else if (isRunning && stopEvent == AlarmEvent.Type.ALARM_STOPPED) {
            AlarmEvents.alarmStopped(context, activeAlarm);
        }
    }

    public static void skipAlarm(Context context, SimpleTime time) {
        SqliteIntentService.skipAlarm(context, time);
    }

    public static void snoozeAlarm(Context context) {
        snoozeAlarm(context, false);
    }

    public static void snoozeAlarm(Context context, boolean isAutoSnooze) {
        SimpleTime currentAlarm = getCurrentlyActiveAlarm();
        stopAlarm(context, false);

        Calendar now = Calendar.getInstance();
        SimpleTime time = new SimpleTime(
                now.getTimeInMillis() + Settings.getSnoozeTimeMillis(context)
        );
        time.isActive = true;
        time.name = (currentAlarm != null) ? currentAlarm.name : "S N O O Z E";
        time.soundUri = (currentAlarm != null) ? currentAlarm.soundUri : null;
        time.radioStationIndex = (currentAlarm != null) ? currentAlarm.radioStationIndex : -1;
        time.vibrate = currentAlarm != null && currentAlarm.vibrate;
        time.numAutoSnoozeCycles = (currentAlarm != null && isAutoSnooze)
                ? currentAlarm.numAutoSnoozeCycles + 1
                : 0;
        SqliteIntentService.snooze(context, time);
        AlarmEvents.alarmSnoozed(context, currentAlarm, isAutoSnooze);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d(TAG, TAG + " started");
        String action = intent.getAction();

        if (ACTION_STOP_ALARM.equals(action)) {
            stopAlarm(context, true, false, AlarmEvent.Type.ALARM_STOPPED);
        } else if (ACTION_SKIP_ALARM.equals(action)) {
            Bundle bundle = intent.getExtras();
            if (bundle != null) {
                SimpleTime time = new SimpleTime(bundle);
                SqliteIntentService.skipAlarm(context, time);
            }
        } else if (ACTION_SNOOZE_ALARM.equals(action)) {
            snoozeAlarm(context);
        }
    }
}
