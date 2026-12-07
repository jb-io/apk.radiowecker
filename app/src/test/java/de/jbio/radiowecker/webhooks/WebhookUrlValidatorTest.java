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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WebhookUrlValidatorTest {

    @Test
    public void acceptsHttpAndHttpsUrls() {
        assertTrue(WebhookUrlValidator.isValid("https://example.com/hook"));
        assertTrue(WebhookUrlValidator.isValid("http://192.168.1.10:8123/api/webhook/abc"));
        assertTrue(WebhookUrlValidator.isValid("HTTP://homeassistant.local:8123/x?y=1"));
        assertTrue(WebhookUrlValidator.isValid("  https://example.com  "));
        assertTrue(WebhookUrlValidator.isValid("http://[fd00::1]:1880/alarm"));
        assertTrue(WebhookUrlValidator.isValid("http://my_host/alarm"));
        assertTrue(WebhookUrlValidator.isValid("http://user:pw@nas:1880/alarm"));
    }

    @Test
    public void rejectsOtherSchemesAndMalformedUrls() {
        assertFalse(WebhookUrlValidator.isValid(null));
        assertFalse(WebhookUrlValidator.isValid(""));
        assertFalse(WebhookUrlValidator.isValid("   "));
        assertFalse(WebhookUrlValidator.isValid("ftp://example.com"));
        assertFalse(WebhookUrlValidator.isValid("file:///sdcard/x"));
        assertFalse(WebhookUrlValidator.isValid("javascript:alert(1)"));
        assertFalse(WebhookUrlValidator.isValid("example.com/hook"));
        assertFalse(WebhookUrlValidator.isValid("http://"));
        assertFalse(WebhookUrlValidator.isValid("http:///path"));
        assertFalse(WebhookUrlValidator.isValid("http://exa mple.com"));
        assertFalse(WebhookUrlValidator.isValid("http://:8080/x"));
    }
}
