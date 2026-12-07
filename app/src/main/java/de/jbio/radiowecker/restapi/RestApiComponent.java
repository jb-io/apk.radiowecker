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
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.time.ZoneId;
import java.util.List;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.integrations.IntegrationComponent;
import de.jbio.radiowecker.restapi.api.RestApiController;
import de.jbio.radiowecker.restapi.http.HttpServer;

/**
 * Runs the REST API server inside the {@link de.jbio.radiowecker.integrations.IntegrationService}.
 */
public final class RestApiComponent implements IntegrationComponent {

    private static final String TAG = RestApiComponent.class.getSimpleName();

    private final Context context;
    @Nullable
    private HttpServer server;
    private int serverPort = -1;
    @Nullable
    private LocalNetworkAccessPolicy accessPolicy;

    public RestApiComponent(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public boolean isEnabled() {
        return RestApiSettings.isEnabled(context);
    }

    @Override
    public void apply() {
        RestApiSettings settings = RestApiSettings.load(context);
        if (!settings.enabled) {
            stop();
            return;
        }
        if (server != null && server.isRunning() && serverPort == settings.port
                && accessPolicy != null) {
            accessPolicy.setLocalOnly(settings.localNetworkOnly);
            return;
        }
        stop();
        startServer(settings);
    }

    private void startServer(RestApiSettings settings) {
        LocalNetworkAccessPolicy policy = new LocalNetworkAccessPolicy(settings.localNetworkOnly);
        RestApiController controller = new RestApiController(
                new AndroidRestApiBackend(context), ZoneId::systemDefault
        );
        HttpServer newServer = new HttpServer(settings.port, controller, policy);
        try {
            newServer.start();
        } catch (IOException e) {
            Log.e(TAG, "Failed to start the REST API on port " + settings.port, e);
            newServer.stop();
            RestApiStatus.setError(e.getMessage());
            return;
        }
        Log.i(TAG, "REST API listening on port " + settings.port);
        server = newServer;
        serverPort = settings.port;
        accessPolicy = policy;
        RestApiStatus.setRunning(settings.port);
    }

    @Override
    public void stop() {
        if (server != null) {
            server.stop();
            server = null;
            Log.i(TAG, "REST API stopped");
        }
        serverPort = -1;
        accessPolicy = null;
        RestApiStatus.setStopped();
    }

    @Nullable
    @Override
    public String getNotificationText() {
        String title = context.getString(R.string.rest_api);
        if (server == null) {
            String error = RestApiStatus.getError();
            return (error != null) ? context.getString(R.string.rest_api_error, error) : null;
        }
        List<String> urls = NetworkAddresses.buildUrls(
                NetworkAddresses.getDeviceAddresses(), serverPort
        );
        if (urls.isEmpty()) {
            return title + ": " + context.getString(R.string.rest_api_address_none);
        }
        return title + ": " + String.join(", ", urls);
    }
}
