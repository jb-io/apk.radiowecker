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

package de.jbio.radiowecker.repositories;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;

import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnFlashlightChanged;
import de.jbio.radiowecker.receivers.FlashlightOffReceiver;


public class FlashlightProvider {

    private static final String TAG = FlashlightProvider.class.getSimpleName();
    private final CameraManager camManager;
    private final Context context;
    private String cameraId;
    private int maxStrengthLevel = 1;

    public FlashlightProvider(Context context) {
        this.context = context.getApplicationContext();
        camManager = (CameraManager) this.context.getSystemService(Context.CAMERA_SERVICE);
        findCamera();
    }

    public boolean hasCameraFlash() {
        return (
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
                        && cameraId != null
        );
    }

    /**
     * Maximum torch strength level of the flash unit, 1 if the torch can not be dimmed.
     */
    public int getMaxStrengthLevel() {
        return maxStrengthLevel;
    }

    private boolean turnFlashlightOn() {
        if (cameraId == null) {
            return false;
        }
        try {
            enableTorch();
        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.e(TAG, e.toString());
            return false;
        }
        Settings.setFlashlightIsOn(context, true);
        return true;
    }

    private void enableTorch() throws CameraAccessException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && FlashlightTimer.isDimmable(maxStrengthLevel)) {
            int percent = Settings.getFlashlightBrightnessPercent(context);
            int level = FlashlightTimer.toStrengthLevel(percent, maxStrengthLevel);
            camManager.turnOnTorchWithStrengthLevel(cameraId, level);
        } else {
            camManager.setTorchMode(cameraId, true);
        }
    }

    private void turnFlashlightOff() {
        if (cameraId == null) {
            return;
        }

        try {
            camManager.setTorchMode(cameraId, false);
        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.e(TAG, "Failed to turn off torch mode", e);
        }
        Settings.setFlashlightIsOn(context, false);
    }

    public void toggleFlashlight() {
        if (isFlashlightOn()) {
            turnOff();
        } else {
            turnOn();
        }
    }

    /**
     * Turns the torch on without auto-off timer. A running timer is cancelled.
     */
    public void turnOn() {
        cancelAutoOff();
        turnFlashlightOn();
    }

    /**
     * Turns the torch on and schedules turning it off after the given duration.
     */
    public void turnOnFor(int durationMinutes) {
        if (!turnFlashlightOn()) return;
        long offAtMillis = FlashlightTimer.offAtMillis(System.currentTimeMillis(),
                durationMinutes);
        scheduleAutoOff(offAtMillis);
    }

    public void turnOff() {
        cancelAutoOff();
        turnFlashlightOff();
    }

    /**
     * Called by {@link FlashlightOffReceiver} when the auto-off time is reached.
     */
    public void onAutoOffTimeReached() {
        if (Settings.getFlashlightOffAtMillis(context) == FlashlightTimer.NO_TIMER) return;
        Log.i(TAG, "auto-off timer expired");
        Settings.setFlashlightOffAtMillis(context, FlashlightTimer.NO_TIMER);
        turnFlashlightOff();
        AppEventBus.publish(new OnFlashlightChanged());
    }

    /**
     * Remaining minutes until the torch is turned off automatically, 0 if no timer is running.
     */
    public int getRemainingMinutes() {
        if (!isFlashlightOn()) return 0;
        return FlashlightTimer.remainingMinutes(
                Settings.getFlashlightOffAtMillis(context), System.currentTimeMillis()
        );
    }

    /**
     * Time at which the torch is turned off automatically, {@link FlashlightTimer#NO_TIMER} if
     * the torch is off or on without a running timer.
     */
    public long getAutoOffAtMillis() {
        if (!isFlashlightOn()) return FlashlightTimer.NO_TIMER;
        long offAtMillis = Settings.getFlashlightOffAtMillis(context);
        if (!FlashlightTimer.isTimerRunning(offAtMillis, System.currentTimeMillis())) {
            return FlashlightTimer.NO_TIMER;
        }
        return offAtMillis;
    }

    public boolean isFlashlightOn() {
        return Settings.getFlashlightIsOn(context);
    }

    private void scheduleAutoOff(long offAtMillis) {
        Settings.setFlashlightOffAtMillis(context, offAtMillis);
        AlarmManager alarmManager = getAlarmManager(context);
        if (alarmManager == null) return;
        PendingIntent pendingIntent = FlashlightOffReceiver.getPendingIntent(context);
        // Allowed while idle: a torch left on all night drains the battery and heats the device.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, offAtMillis, pendingIntent);
            return;
        }
        try {
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, offAtMillis, pendingIntent
            );
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm not permitted, using inexact alarm", e);
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, offAtMillis, pendingIntent);
        }
    }

    private void cancelAutoOff() {
        if (Settings.getFlashlightOffAtMillis(context) == FlashlightTimer.NO_TIMER) return;
        Settings.setFlashlightOffAtMillis(context, FlashlightTimer.NO_TIMER);
        AlarmManager alarmManager = getAlarmManager(context);
        if (alarmManager != null) {
            alarmManager.cancel(FlashlightOffReceiver.getPendingIntent(context));
        }
    }

    private static AlarmManager getAlarmManager(@NonNull Context context) {
        return (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    private void findCamera() {
        try {
            String[] ids = camManager.getCameraIdList();
            for (String id : ids) {
                CameraCharacteristics c = camManager.getCameraCharacteristics(id);
                Boolean hasFlash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer flashDirection = c.get(CameraCharacteristics.LENS_FACING);
                if (hasFlash != null && hasFlash && flashDirection != null
                        && flashDirection == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    maxStrengthLevel = readMaxStrengthLevel(c);
                    return;
                }
            }
        } catch (CameraAccessException e) {
            Log.e(TAG, "Failed to get camera ID list", e);
        }
    }

    private static int readMaxStrengthLevel(@NonNull CameraCharacteristics characteristics) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 1;
        Integer level = characteristics.get(
                CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL
        );
        return (level != null) ? level : 1;
    }
}
