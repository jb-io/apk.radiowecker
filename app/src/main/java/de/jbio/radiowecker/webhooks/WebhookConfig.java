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

package de.jbio.radiowecker.webhooks;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import de.jbio.radiowecker.alarmevents.AlarmEvent;

/**
 * Webhook configuration: global switch, HTTP method and one URL per event type.
 */
public final class WebhookConfig {

    public enum Method {
        POST,
        GET;

        @NonNull
        public static Method parse(@Nullable String value) {
            if (value != null && "GET".equals(value.trim().toUpperCase(Locale.ROOT))) {
                return GET;
            }
            return POST;
        }
    }

    public final boolean enabled;
    @NonNull
    public final Method method;
    private final Map<AlarmEvent.Type, String> urls = new EnumMap<>(AlarmEvent.Type.class);

    public WebhookConfig(boolean enabled, @NonNull Method method) {
        this.enabled = enabled;
        this.method = method;
    }

    @NonNull
    public WebhookConfig setUrl(@NonNull AlarmEvent.Type type, @Nullable String url) {
        String trimmed = (url != null) ? url.trim() : "";
        if (trimmed.isEmpty()) {
            urls.remove(type);
        } else {
            urls.put(type, trimmed);
        }
        return this;
    }

    /**
     * @return the configured URL for the event type or null if none is configured.
     */
    @Nullable
    public String getUrl(@NonNull AlarmEvent.Type type) {
        return urls.get(type);
    }
}
