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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Maps method and path patterns such as {@code /api/v1/alarms/{id}} to handlers.
 * Routes are matched in registration order; unknown paths yield 404, known paths with an
 * unsupported method yield 405 including an "Allow" header.
 */
public final class Router implements HttpHandler {

    /**
     * Handler of a route. {@code params} contains the values of the path placeholders.
     */
    public interface RouteHandler {
        @NonNull
        HttpResponse handle(@NonNull HttpRequest request, @NonNull Map<String, String> params)
                throws HttpException;
    }

    private static final class Route {
        final String method;
        final String[] segments;
        final RouteHandler handler;

        Route(String method, String[] segments, RouteHandler handler) {
            this.method = method;
            this.segments = segments;
            this.handler = handler;
        }
    }

    private final List<Route> routes = new ArrayList<>();

    @NonNull
    public Router add(@NonNull String method, @NonNull String pattern,
                      @NonNull RouteHandler handler) {
        routes.add(new Route(method, split(pattern), handler));
        return this;
    }

    @NonNull
    @Override
    public HttpResponse handle(@NonNull HttpRequest request) throws HttpException {
        String[] segments = split(request.path);
        Set<String> allowed = new LinkedHashSet<>();
        for (Route route : routes) {
            Map<String, String> params = match(route.segments, segments);
            if (params == null) continue;
            if (route.method.equals(request.method)) {
                return route.handler.handle(request, params);
            }
            allowed.add(route.method);
        }
        if (allowed.isEmpty()) {
            throw new HttpException(HttpStatus.NOT_FOUND, "Not found");
        }
        return HttpResponse.error(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed")
                .withHeader("Allow", String.join(", ", allowed));
    }

    @Nullable
    static Map<String, String> match(String[] pattern, String[] segments) {
        if (pattern.length != segments.length) return null;
        Map<String, String> params = new HashMap<>();
        for (int i = 0; i < pattern.length; i++) {
            String p = pattern[i];
            if (p.startsWith("{") && p.endsWith("}")) {
                if (segments[i].isEmpty()) return null;
                params.put(p.substring(1, p.length() - 1), segments[i]);
            } else if (!p.equals(segments[i])) {
                return null;
            }
        }
        return params;
    }

    /**
     * Splits a path into segments, ignoring a trailing slash.
     */
    @NonNull
    static String[] split(@NonNull String path) {
        String p = path;
        if (p.startsWith("/")) {
            p = p.substring(1);
        }
        if (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        if (p.isEmpty()) return new String[0];
        return p.split("/", -1);
    }
}
