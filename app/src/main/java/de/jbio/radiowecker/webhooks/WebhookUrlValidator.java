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

import androidx.annotation.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Validates webhook URLs: only absolute http:// and https:// URLs with a host are allowed.
 */
public final class WebhookUrlValidator {

    private WebhookUrlValidator() {
    }

    public static boolean isValid(@Nullable String url) {
        if (url == null) return false;
        String trimmed = url.trim();
        if (trimmed.isEmpty() || containsWhitespace(trimmed)) return false;
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) return false;
        String authority = uri.getRawAuthority();
        if (authority == null) return false;
        // getHost() is null for some valid local names (e.g. with "_"), so fall back to
        // the authority without user info and port.
        String host = uri.getHost();
        if (host == null) {
            host = stripUserInfoAndPort(authority);
        }
        return !host.isEmpty();
    }

    private static boolean containsWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) return true;
        }
        return false;
    }

    private static String stripUserInfoAndPort(String authority) {
        String host = authority;
        int userInfoEnd = host.lastIndexOf('@');
        if (userInfoEnd >= 0) {
            host = host.substring(userInfoEnd + 1);
        }
        if (host.startsWith("[")) return host;
        int portStart = host.indexOf(':');
        if (portStart >= 0) {
            host = host.substring(0, portStart);
        }
        return host;
    }
}
