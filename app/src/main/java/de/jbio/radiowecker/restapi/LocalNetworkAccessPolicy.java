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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.InetAddress;

import de.jbio.radiowecker.radiostreamapi.LocalNetworkAddress;
import de.jbio.radiowecker.restapi.http.HttpServer;

/**
 * Safety net (not authentication) for the REST API: when enabled, only clients with a
 * loopback, private, link-local or CGNAT address are accepted, and the Host header must name
 * a local host. The latter prevents DNS rebinding attacks from web pages.
 */
public final class LocalNetworkAccessPolicy implements HttpServer.AccessPolicy {

    private volatile boolean localOnly;

    public LocalNetworkAccessPolicy(boolean localOnly) {
        this.localOnly = localOnly;
    }

    public void setLocalOnly(boolean localOnly) {
        this.localOnly = localOnly;
    }

    public boolean isLocalOnly() {
        return localOnly;
    }

    @Override
    public boolean isClientAllowed(@NonNull InetAddress address) {
        if (!localOnly) return true;
        if (address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()) {
            return true;
        }
        return LocalNetworkAddress.isLocalHost(address.getHostAddress());
    }

    @Override
    public boolean isHostAllowed(@Nullable String host) {
        if (!localOnly || host == null) return true;
        return LocalNetworkAddress.isLocalHost(LocalNetworkAddress.extractHost(host));
    }
}
