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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocalNetworkAddressTest {

    @Test
    public void privateIpv4AddressesAreLocal() {
        assertTrue(LocalNetworkAddress.isLocalUrl("http://192.168.1.10:8000/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://10.0.0.5/radio.mp3"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://172.16.0.1/live"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://172.31.255.254/live"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://169.254.3.4/live"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://127.0.0.1:8080"));
    }

    @Test
    public void publicIpv4AddressesAreNotLocal() {
        assertFalse(LocalNetworkAddress.isLocalUrl("http://172.15.0.1/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://172.32.0.1/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://8.8.8.8/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://192.169.1.1/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://100.63.255.255/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://100.128.0.1/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://192.168.1.256/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://10.0.0.1.example.com/live"));
    }

    @Test
    public void sharedAddressSpaceIsLocal() {
        assertTrue(LocalNetworkAddress.isLocalUrl("http://100.64.0.1/live"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://100.127.255.254/live"));
    }

    @Test
    public void trailingDotAndUppercaseAreHandled() {
        assertTrue(LocalNetworkAddress.isLocalUrl("HTTP://NAS.LOCAL./stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://192.168.0.1.:8000/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://[FE80::1]/stream"));
        assertFalse(LocalNetworkAddress.isLocalUrl("https://STREAM.EXAMPLE.COM./live"));
    }

    @Test
    public void localHostNamesAreLocal() {
        assertTrue(LocalNetworkAddress.isLocalUrl("http://localhost:8000/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://nas.local/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://NAS.LAN:8000/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://server.home.arpa/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://nas:8000/stream"));
    }

    @Test
    public void publicHostNamesAreNotLocal() {
        assertFalse(LocalNetworkAddress.isLocalUrl("https://stream.example.com/live.mp3"));
        assertFalse(LocalNetworkAddress.isLocalUrl("https://local.example.com/live"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://example.com/?host=192.168.1.1"));
    }

    @Test
    public void ipv6Addresses() {
        assertTrue(LocalNetworkAddress.isLocalUrl("http://[::1]:8000/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://[fe80::1%25wlan0]/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://[fd12:3456::1]/stream"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://[::ffff:192.168.0.2]/stream"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://[2001:db8::1]/stream"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://[fd::1]/stream"));
    }

    @Test
    public void userInfoAndPortAreIgnored() {
        assertEquals("192.168.0.2",
                LocalNetworkAddress.extractHost("http://user:pw@192.168.0.2:8000/a?b=c"));
        assertTrue(LocalNetworkAddress.isLocalUrl("http://user:pw@192.168.0.2:8000/a"));
    }

    @Test
    public void invalidInputIsNotLocal() {
        assertFalse(LocalNetworkAddress.isLocalUrl(null));
        assertFalse(LocalNetworkAddress.isLocalUrl(""));
        assertNull(LocalNetworkAddress.extractHost("http:///path"));
        assertNull(LocalNetworkAddress.extractHost("http://[/path"));
        assertNull(LocalNetworkAddress.extractHost("http://[]:80/path"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://./"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://[:]/"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://[::ffff:999.1.1.1]/"));
        assertFalse(LocalNetworkAddress.isLocalUrl("http://user@/"));
        assertFalse(LocalNetworkAddress.isLocalUrl("   "));
    }
}
