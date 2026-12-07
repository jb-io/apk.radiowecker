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

package de.jbio.radiowecker.restapi;

import android.util.Log;

import androidx.annotation.NonNull;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

import de.jbio.radiowecker.restapi.api.RestApiController;

/**
 * Determines the addresses under which the REST API is reachable.
 */
public final class NetworkAddresses {

    private static final String TAG = NetworkAddresses.class.getSimpleName();

    private NetworkAddresses() {
    }

    /**
     * @return the IPv4 addresses of all active, non-loopback interfaces. Performs system
     * calls, do not call on the main thread.
     */
    @NonNull
    public static List<String> getDeviceAddresses() {
        List<String> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) return result;
            for (NetworkInterface nif : Collections.list(interfaces)) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress()) {
                        result.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            Log.w(TAG, "Failed to list network interfaces", e);
        }
        return result;
    }

    /**
     * @return the base URLs of the API, e.g. "http://192.168.1.5:8080/api/v1".
     */
    @NonNull
    public static List<String> buildUrls(@NonNull List<String> hosts, int port) {
        List<String> urls = new ArrayList<>();
        for (String host : hosts) {
            String h = host.contains(":") ? "[" + host + "]" : host;
            urls.add(String.format(Locale.ROOT, "http://%s:%d%s",
                    h, port, RestApiController.BASE_PATH));
        }
        return urls;
    }
}
