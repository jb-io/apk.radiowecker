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

import androidx.annotation.Nullable;

/**
 * Process wide state of the REST API server, displayed in the settings.
 */
public final class RestApiStatus {

    private static volatile int runningPort = -1;
    @Nullable
    private static volatile String error = null;

    private RestApiStatus() {
    }

    static void setRunning(int port) {
        runningPort = port;
        error = null;
    }

    static void setStopped() {
        runningPort = -1;
        error = null;
    }

    static void setError(@Nullable String message) {
        runningPort = -1;
        error = (message != null) ? message : "unknown error";
    }

    /**
     * @return the port the server listens on, -1 if it is not running.
     */
    public static int getRunningPort() {
        return runningPort;
    }

    /**
     * @return the reason why the server failed to start, null if there was no error.
     */
    @Nullable
    public static String getError() {
        return error;
    }
}
