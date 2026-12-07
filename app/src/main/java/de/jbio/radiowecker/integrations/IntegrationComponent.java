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

import androidx.annotation.Nullable;

/**
 * A long-running integration (REST API, MQTT) hosted by
 * {@link IntegrationService}. All methods are called on the service's single worker thread,
 * so implementations may block (e.g. bind sockets, read preferences).
 */
public interface IntegrationComponent {

    /**
     * @return true if the component is enabled in the settings.
     */
    boolean isEnabled();

    /**
     * Starts the component or applies changed settings to the running component.
     */
    void apply();

    /**
     * Stops the component and releases all resources. Must be idempotent.
     */
    void stop();

    /**
     * Called when a network became the default network, e.g. to reconnect immediately.
     */
    default void onNetworkAvailable() {
    }

    /**
     * @return one line for the foreground notification, null for none.
     */
    @Nullable
    String getNotificationText();
}
