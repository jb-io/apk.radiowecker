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

package de.jbio.radiowecker.integrations;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import de.jbio.radiowecker.Config;
import de.jbio.radiowecker.PreferencesActivity;
import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.mqtt.MqttComponent;
import de.jbio.radiowecker.mqtt.MqttSettings;
import de.jbio.radiowecker.restapi.RestApiComponent;
import de.jbio.radiowecker.restapi.RestApiSettings;

/**
 * Permanent foreground service hosting all enabled {@link IntegrationComponent}s (REST API
 * and MQTT), which share its single, low-importance notification.
 * <p>
 * The service runs while at least one component is enabled. It holds no wake lock: incoming
 * connections and messages wake up the device by themselves, and the device is usually
 * charging.
 */
public class IntegrationService extends Service {

    private static final String TAG = IntegrationService.class.getSimpleName();
    private static final String ACTION_APPLY = "de.jbio.radiowecker.action.APPLY_INTEGRATIONS";

    private static volatile boolean isRunning = false;

    private final List<IntegrationComponent> components = new CopyOnWriteArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean notificationUpdatePending = new AtomicBoolean(false);
    private ExecutorService worker;
    @Nullable
    private ConnectivityManager.NetworkCallback networkCallback;

    /**
     * Starts, reconfigures or stops the service according to the current settings. Call it
     * after a relevant setting changed, on boot and on app start.
     */
    public static void update(@NonNull Context context) {
        if (isAnyEnabled(context)) {
            Intent intent = new Intent(context, IntegrationService.class);
            intent.setAction(ACTION_APPLY);
            Utility.startForegroundService(context, intent);
        } else if (isRunning) {
            context.stopService(new Intent(context, IntegrationService.class));
        }
    }

    private static boolean isAnyEnabled(Context context) {
        return RestApiSettings.isEnabled(context) || MqttSettings.isEnabled(context);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "onCreate()");
        isRunning = true;
        worker = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, TAG);
            thread.setDaemon(true);
            return thread;
        });
        Utility.createNotificationChannels(this);
        if (!startForegroundCompat(buildNotification(getString(R.string.app_name)))) {
            stopSelf();
            return;
        }
        components.add(new RestApiComponent(this));
        components.add(new MqttComponent(this, this::scheduleNotificationUpdate));
        registerNetworkCallback();
    }

    private boolean startForegroundCompat(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(Config.NOTIFICATION_ID_INTEGRATIONS, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(Config.NOTIFICATION_ID_INTEGRATIONS, notification);
            }
            return true;
        } catch (IllegalStateException | SecurityException e) {
            // e.g. ForegroundServiceStartNotAllowedException when started from the background
            Log.e(TAG, "Failed to start foreground service", e);
            return false;
        }
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        execute(this::applyComponents);
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "onDestroy()");
        isRunning = false;
        unregisterNetworkCallback();
        mainHandler.removeCallbacksAndMessages(null);
        List<IntegrationComponent> toStop = new ArrayList<>(components);
        components.clear();
        NotificationManager manager = getSystemService(NotificationManager.class);
        execute(() -> {
            stopComponents(toStop);
            // an update that was in progress during onDestroy() may have re-posted it
            if (manager != null) {
                manager.cancel(Config.NOTIFICATION_ID_INTEGRATIONS);
            }
        });
        worker.shutdown();
        super.onDestroy();
    }

    private void execute(Runnable task) {
        try {
            worker.execute(task);
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Worker already shut down", e);
        }
    }

    /** Runs on the worker thread. */
    private void applyComponents() {
        boolean anyEnabled = false;
        for (IntegrationComponent component : components) {
            try {
                if (component.isEnabled()) {
                    component.apply();
                    anyEnabled = true;
                } else {
                    component.stop();
                }
            } catch (RuntimeException e) {
                Log.e(TAG, "Failed to apply " + component.getClass().getSimpleName(), e);
            }
        }
        if (!anyEnabled) {
            mainHandler.post(this::stopSelf);
            return;
        }
        updateNotification();
    }

    /** Runs on the worker thread. */
    private static void stopComponents(List<IntegrationComponent> components) {
        for (IntegrationComponent component : components) {
            try {
                component.stop();
            } catch (RuntimeException e) {
                Log.e(TAG, "Failed to stop " + component.getClass().getSimpleName(), e);
            }
        }
    }

    /** Runs on the worker thread. */
    private void updateNotification() {
        notificationUpdatePending.set(false);
        List<String> lines = new ArrayList<>();
        for (IntegrationComponent component : components) {
            String text = component.getNotificationText();
            if (text != null) {
                lines.add(text);
            }
        }
        if (lines.isEmpty() || !isRunning) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(Config.NOTIFICATION_ID_INTEGRATIONS,
                    buildNotification(String.join("\n", lines)));
        }
    }

    private Notification buildNotification(String text) {
        Intent activityIntent = new Intent(this, PreferencesActivity.class);
        PendingIntent contentIntent = Utility.getImmutableActivity(this, 0, activityIntent);
        return Utility.buildNotification(this, Config.NOTIFICATION_CHANNEL_ID_SERVICES)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setSmallIcon(R.drawable.ic_api)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setShowWhen(false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    /**
     * The device addresses shown in the notification change with the network, and the MQTT
     * client reconnects as soon as a network is available.
     */
    private void registerNetworkCallback() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                execute(IntegrationService.this::notifyNetworkAvailable);
                scheduleNotificationUpdate();
            }

            @Override
            public void onLost(@NonNull Network network) {
                scheduleNotificationUpdate();
            }

            @Override
            public void onLinkPropertiesChanged(@NonNull Network network,
                                                @NonNull LinkProperties linkProperties) {
                scheduleNotificationUpdate();
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to register network callback", e);
            networkCallback = null;
        }
    }

    private void unregisterNetworkCallback() {
        if (networkCallback == null) return;
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        try {
            if (cm != null) {
                cm.unregisterNetworkCallback(networkCallback);
            }
        } catch (IllegalArgumentException e) {
            Log.w(TAG, "Network callback was not registered", e);
        }
        networkCallback = null;
    }

    /** Runs on the worker thread. */
    private void notifyNetworkAvailable() {
        for (IntegrationComponent component : components) {
            try {
                component.onNetworkAvailable();
            } catch (RuntimeException e) {
                Log.e(TAG, "Failed to notify " + component.getClass().getSimpleName(), e);
            }
        }
    }

    private void scheduleNotificationUpdate() {
        if (notificationUpdatePending.compareAndSet(false, true)) {
            execute(this::updateNotification);
        }
    }
}
