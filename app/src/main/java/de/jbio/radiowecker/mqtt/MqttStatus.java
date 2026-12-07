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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Process wide connection state of the MQTT client, displayed in the settings and in the
 * notification.
 */
public final class MqttStatus {

    public enum State {
        STOPPED,
        CONFIG_ERROR,
        CONNECTING,
        CONNECTED,
        DISCONNECTED
    }

    @NonNull
    private static State state = State.STOPPED;
    @Nullable
    private static String detail = null;

    private MqttStatus() {
    }

    static synchronized void set(@NonNull State newState, @Nullable String newDetail) {
        state = newState;
        detail = newDetail;
    }

    @NonNull
    public static synchronized State getState() {
        return state;
    }

    /**
     * @return the broker address, the error message or the invalid setting.
     */
    @Nullable
    public static synchronized String getDetail() {
        return detail;
    }
}
