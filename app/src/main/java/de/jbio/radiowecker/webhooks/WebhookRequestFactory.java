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

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Map;

import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;

/**
 * Decides whether an {@link AlarmEvent} triggers a webhook and builds the request.
 */
public final class WebhookRequestFactory {

    private final AlarmEventFormatter formatter;

    public WebhookRequestFactory(@NonNull AlarmEventFormatter formatter) {
        this.formatter = formatter;
    }

    /**
     * @return the request to send or null if webhooks are disabled, no URL is configured for
     * the event type or the URL is invalid.
     */
    @Nullable
    public WebhookRequest create(@NonNull WebhookConfig config, @NonNull AlarmEvent event) {
        if (!config.enabled) return null;
        String url = config.getUrl(event.type);
        if (!WebhookUrlValidator.isValid(url)) return null;
        if (config.method == WebhookConfig.Method.GET) {
            String target = appendQuery(url, formatter.toQueryParameters(event));
            return new WebhookRequest(WebhookConfig.Method.GET, target, null);
        }
        return new WebhookRequest(
                WebhookConfig.Method.POST, url, formatter.toJsonString(event)
        );
    }

    @NonNull
    static String appendQuery(@NonNull String url, @NonNull Map<String, String> params) {
        if (params.isEmpty()) return url;
        String base = url;
        String fragment = "";
        int fragmentStart = url.indexOf('#');
        if (fragmentStart >= 0) {
            base = url.substring(0, fragmentStart);
            fragment = url.substring(fragmentStart);
        }
        StringBuilder builder = new StringBuilder(base);
        int queryStart = base.indexOf('?');
        boolean needsSeparator = queryStart >= 0 && queryStart < base.length() - 1
                && !base.endsWith("&");
        if (queryStart < 0) {
            builder.append('?');
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (needsSeparator) {
                builder.append('&');
            }
            builder.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
            needsSeparator = true;
        }
        return builder.append(fragment).toString();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            // UTF-8 is always supported
            throw new IllegalStateException(e);
        }
    }
}
