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

package de.jbio.radiowecker.restapi.http;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable parsed HTTP request. Header names are stored in lower case.
 */
public final class HttpRequest {

    @NonNull
    public final String method;
    @NonNull
    public final String path;
    @Nullable
    public final String query;
    @NonNull
    public final Map<String, String> headers;
    @NonNull
    private final byte[] body;

    public HttpRequest(@NonNull String method, @NonNull String path, @Nullable String query,
                       @NonNull Map<String, String> headers, @NonNull byte[] body) {
        this.method = method;
        this.path = path;
        this.query = query;
        this.headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        this.body = body.clone();
    }

    @Nullable
    public String getHeader(@NonNull String name) {
        return headers.get(name.toLowerCase(Locale.ROOT));
    }

    @NonNull
    public byte[] getBody() {
        return body.clone();
    }

    public boolean hasBody() {
        return body.length > 0;
    }

    @NonNull
    public String getBodyAsString() {
        return new String(body, StandardCharsets.UTF_8);
    }

    @NonNull
    @Override
    public String toString() {
        return method + " " + path;
    }
}
