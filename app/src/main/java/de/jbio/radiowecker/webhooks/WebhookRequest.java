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

/**
 * A fully prepared HTTP request for a webhook, independent of the HTTP library.
 */
public final class WebhookRequest {

    public static final String CONTENT_TYPE_JSON = "application/json; charset=utf-8";

    @NonNull
    public final WebhookConfig.Method method;
    @NonNull
    public final String url;
    /** JSON body for POST requests, null for GET. */
    @Nullable
    public final String body;

    WebhookRequest(@NonNull WebhookConfig.Method method, @NonNull String url,
                   @Nullable String body) {
        this.method = method;
        this.url = url;
        this.body = body;
    }
}
