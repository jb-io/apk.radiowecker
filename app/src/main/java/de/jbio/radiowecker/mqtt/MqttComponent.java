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
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.integrations.IntegrationComponent;

/**
 * Runs the MQTT client inside the {@link de.jbio.radiowecker.integrations.IntegrationService}.
 * Called on the service's worker thread; the connection itself runs on the
 * {@link MqttSession}'s own thread.
 */
public final class MqttComponent implements IntegrationComponent {

    private static final String TAG = MqttComponent.class.getSimpleName();

    private final Context context;
    private final Runnable onStatusChanged;
    @Nullable
    private MqttSession session;
    @Nullable
    private MqttConfig sessionConfig;

    /**
     * @param onStatusChanged called (on any thread) when the connection state changes, to
     *                        update the notification.
     */
    public MqttComponent(@NonNull Context context, @NonNull Runnable onStatusChanged) {
        this.context = context.getApplicationContext();
        this.onStatusChanged = onStatusChanged;
    }

    @Override
    public boolean isEnabled() {
        return MqttSettings.isEnabled(context);
    }

    @Override
    public void apply() {
        MqttConfig config = MqttSettings.load(context);
        if (!config.enabled) {
            stop();
            return;
        }
        MqttConfig.Problem problem = config.findProblem();
        if (problem != null) {
            stop();
            Log.w(TAG, "Invalid MQTT configuration: " + problem);
            MqttStatus.set(MqttStatus.State.CONFIG_ERROR, problem.name());
            return;
        }
        if (session != null && sessionConfig != null && sessionConfig.hasSameConnection(config)) {
            if (!sessionConfig.equals(config)) {
                session.update(config);
                sessionConfig = config;
            }
            return;
        }
        stop();
        session = new MqttSession(context, config, onStatusChanged);
        sessionConfig = config;
        session.start();
    }

    @Override
    public void stop() {
        if (session != null) {
            session.stop();
            session = null;
            sessionConfig = null;
            Log.i(TAG, "MQTT stopped");
        }
        MqttStatus.set(MqttStatus.State.STOPPED, null);
    }

    @Override
    public void onNetworkAvailable() {
        if (session != null) {
            session.onNetworkAvailable();
        }
    }

    @Nullable
    @Override
    public String getNotificationText() {
        String detail = MqttStatus.getDetail();
        switch (MqttStatus.getState()) {
            case CONNECTED:
                return context.getString(R.string.mqtt_status_connected, detail);
            case CONNECTING:
                return context.getString(R.string.mqtt_status_connecting, detail);
            case DISCONNECTED:
                return context.getString(R.string.mqtt_status_disconnected, detail);
            case CONFIG_ERROR:
                return context.getString(R.string.mqtt_status_config_error);
            default:
                return null;
        }
    }
}
