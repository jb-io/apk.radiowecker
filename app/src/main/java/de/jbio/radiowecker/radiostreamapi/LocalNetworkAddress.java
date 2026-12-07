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

package de.jbio.radiowecker.radiostreamapi;

import androidx.annotation.Nullable;

import java.util.Locale;

import de.jbio.radiowecker.Utility;

/**
 * Detects stream URLs that point into the local network. Such hosts require the
 * ACCESS_LOCAL_NETWORK runtime permission on Android 17+.
 * Works on the URL string only and never performs DNS lookups.
 */
public final class LocalNetworkAddress {

    private static final String[] LOCAL_HOST_SUFFIXES = {
            ".local", ".lan", ".localhost", ".home.arpa"
    };

    private LocalNetworkAddress() {
    }

    public static boolean isLocalUrl(@Nullable String url) {
        return isLocalHost(extractHost(url));
    }

    @Nullable
    public static String extractHost(@Nullable String url) {
        if (Utility.isEmpty(url)) return null;
        String rest = url.trim();
        int schemeEnd = rest.indexOf("://");
        if (schemeEnd >= 0) {
            rest = rest.substring(schemeEnd + 3);
        }
        int pathStart = indexOfAny(rest, "/?#");
        if (pathStart >= 0) {
            rest = rest.substring(0, pathStart);
        }
        int userInfoEnd = rest.lastIndexOf('@');
        if (userInfoEnd >= 0) {
            rest = rest.substring(userInfoEnd + 1);
        }
        if (rest.startsWith("[")) {
            int end = rest.indexOf(']');
            return end > 1 ? rest.substring(1, end).toLowerCase(Locale.ROOT) : null;
        }
        int portStart = rest.indexOf(':');
        if (portStart >= 0) {
            rest = rest.substring(0, portStart);
        }
        return rest.isEmpty() ? null : rest.toLowerCase(Locale.ROOT);
    }

    public static boolean isLocalHost(@Nullable String host) {
        if (Utility.isEmpty(host)) return false;
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        if (host.isEmpty()) return false;
        if (host.contains(":")) return isLocalIpv6(host);
        int[] ipv4 = parseIpv4(host);
        if (ipv4 != null) return isLocalIpv4(ipv4);
        if ("localhost".equals(host)) return true;
        for (String suffix : LOCAL_HOST_SUFFIXES) {
            if (host.endsWith(suffix)) return true;
        }
        // Single-label names (e.g. "nas") are resolved within the local network.
        return !host.contains(".");
    }

    private static boolean isLocalIpv4(int[] ip) {
        return ip[0] == 10
                || ip[0] == 127
                || (ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31)
                || (ip[0] == 192 && ip[1] == 168)
                || (ip[0] == 169 && ip[1] == 254)
                // 100.64.0.0/10 shared address space (CGNAT, also used by VPNs like Tailscale)
                || (ip[0] == 100 && ip[1] >= 64 && ip[1] <= 127);
    }

    private static boolean isLocalIpv6(String host) {
        int zoneStart = host.indexOf('%');
        if (zoneStart >= 0) {
            host = host.substring(0, zoneStart);
        }
        if ("::1".equals(host)) return true;
        int mappedStart = host.lastIndexOf(':');
        if (host.startsWith("::ffff:") && host.indexOf('.') > mappedStart) {
            int[] ipv4 = parseIpv4(host.substring(mappedStart + 1));
            return ipv4 != null && isLocalIpv4(ipv4);
        }
        String firstGroup = host.substring(0, host.indexOf(':'));
        if (firstGroup.length() != 4) return false;
        // fe80::/10 link-local, fc00::/7 unique local
        return firstGroup.startsWith("fe8") || firstGroup.startsWith("fe9")
                || firstGroup.startsWith("fea") || firstGroup.startsWith("feb")
                || firstGroup.startsWith("fc") || firstGroup.startsWith("fd");
    }

    @Nullable
    private static int[] parseIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        int[] result = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) return null;
            for (int j = 0; j < part.length(); j++) {
                if (!Character.isDigit(part.charAt(j))) return null;
            }
            result[i] = Integer.parseInt(part);
            if (result[i] > 255) return null;
        }
        return result;
    }

    private static int indexOfAny(String s, String chars) {
        for (int i = 0; i < s.length(); i++) {
            if (chars.indexOf(s.charAt(i)) >= 0) return i;
        }
        return -1;
    }
}
