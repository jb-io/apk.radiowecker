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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;

public class LocalNetworkAccessPolicyTest {

    private final LocalNetworkAccessPolicy policy = new LocalNetworkAccessPolicy(true);

    private static InetAddress ip(String literal) throws UnknownHostException {
        // literals are parsed without DNS lookups
        return InetAddress.getByName(literal);
    }

    @Test
    public void allowsLocalClients() throws Exception {
        assertTrue(policy.isClientAllowed(ip("127.0.0.1")));
        assertTrue(policy.isClientAllowed(ip("::1")));
        assertTrue(policy.isClientAllowed(ip("192.168.178.20")));
        assertTrue(policy.isClientAllowed(ip("10.1.2.3")));
        assertTrue(policy.isClientAllowed(ip("172.16.0.1")));
        assertTrue(policy.isClientAllowed(ip("100.64.1.1")));
        assertTrue(policy.isClientAllowed(ip("fe80::1")));
        assertTrue(policy.isClientAllowed(ip("fd12:3456:789a::1")));
        // IPv4-mapped IPv6 addresses of dual-stack sockets
        assertTrue(policy.isClientAllowed(ip("::ffff:192.168.1.5")));
    }

    @Test
    public void rejectsPublicClients() throws Exception {
        assertFalse(policy.isClientAllowed(ip("8.8.8.8")));
        assertFalse(policy.isClientAllowed(ip("172.32.0.1")));
        assertFalse(policy.isClientAllowed(ip("2001:db8::1")));
        assertFalse(policy.isClientAllowed(ip("::ffff:8.8.8.8")));
    }

    @Test
    public void checksHostHeader() {
        assertTrue(policy.isHostAllowed(null));
        assertTrue(policy.isHostAllowed("192.168.1.5:8080"));
        assertTrue(policy.isHostAllowed("[fe80::1]:8080"));
        assertTrue(policy.isHostAllowed("localhost:8080"));
        assertTrue(policy.isHostAllowed("radiowecker.local"));
        assertTrue(policy.isHostAllowed("tablet"));
        assertFalse(policy.isHostAllowed("evil.example.com"));
        assertFalse(policy.isHostAllowed("8.8.8.8"));
        assertTrue(policy.isHostAllowed("[::1]:8080"));
        assertTrue(policy.isHostAllowed("[::ffff:192.168.1.5]:8080"));
        assertFalse(policy.isHostAllowed("[::ffff:8.8.8.8]:8080"));
        assertFalse(policy.isHostAllowed("[2001:db8::1]"));
        assertFalse(policy.isHostAllowed("evil.example.com:8080"));
    }

    @Test
    public void allowsEverythingWhenDisabled() throws Exception {
        policy.setLocalOnly(false);
        assertTrue(policy.isClientAllowed(ip("8.8.8.8")));
        assertTrue(policy.isHostAllowed("evil.example.com"));
    }
}
