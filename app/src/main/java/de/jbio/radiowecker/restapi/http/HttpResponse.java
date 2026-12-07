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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP response with an optional JSON body.
 */
public final class HttpResponse {

    public static final String CONTENT_TYPE_JSON = "application/json; charset=utf-8";

    public final int status;
    @Nullable
    private final byte[] body;
    private final Map<String, String> headers = new LinkedHashMap<>();

    private HttpResponse(int status, @Nullable byte[] body) {
        this.status = status;
        this.body = body;
    }

    @NonNull
    public static HttpResponse json(int status, @NonNull JsonElement json) {
        return new HttpResponse(status, json.toString().getBytes(StandardCharsets.UTF_8));
    }

    @NonNull
    public static HttpResponse error(int status, @NonNull String message) {
        JsonObject json = new JsonObject();
        json.addProperty("error", message);
        return json(status, json);
    }

    @NonNull
    public static HttpResponse noContent() {
        return new HttpResponse(HttpStatus.NO_CONTENT, null);
    }

    @NonNull
    public HttpResponse withHeader(@NonNull String name, @NonNull String value) {
        headers.put(name, value);
        return this;
    }

    @NonNull
    public Map<String, String> getHeaders() {
        return Collections.unmodifiableMap(headers);
    }

    @NonNull
    public byte[] getBody() {
        return (body != null) ? body.clone() : new byte[0];
    }

    public boolean hasBody() {
        return body != null;
    }

    @NonNull
    public String getBodyAsString() {
        return new String(getBody(), StandardCharsets.UTF_8);
    }
}
