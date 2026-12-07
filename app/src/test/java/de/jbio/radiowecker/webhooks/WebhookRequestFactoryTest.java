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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;
import de.jbio.radiowecker.alarmevents.AlarmInfo;

public class WebhookRequestFactoryTest {

    private static final long TIMESTAMP = 1796625000000L;
    private final WebhookRequestFactory factory =
            new WebhookRequestFactory(new AlarmEventFormatter(ZoneId.of("UTC")));

    private static AlarmEvent startedEvent() {
        AlarmInfo alarm = new AlarmInfo.Builder()
                .setId(5)
                .setName("Good morning")
                .setTime(6, 30, 0)
                .setEnabled(true)
                .build();
        return AlarmEvent.builder(AlarmEvent.Type.ALARM_STARTED, TIMESTAMP)
                .setAlarm(alarm)
                .build();
    }

    @Test
    public void noRequestWhenDisabled() {
        WebhookConfig config = new WebhookConfig(false, WebhookConfig.Method.POST)
                .setUrl(AlarmEvent.Type.ALARM_STARTED, "https://example.com/hook");
        assertNull(factory.create(config, startedEvent()));
    }

    @Test
    public void noRequestWithoutOrWithInvalidUrl() {
        WebhookConfig config = new WebhookConfig(true, WebhookConfig.Method.POST)
                .setUrl(AlarmEvent.Type.ALARM_STOPPED, "https://example.com/hook");
        assertNull(factory.create(config, startedEvent()));

        config.setUrl(AlarmEvent.Type.ALARM_STARTED, "ftp://example.com/hook");
        assertNull(factory.create(config, startedEvent()));

        config.setUrl(AlarmEvent.Type.ALARM_STARTED, "   ");
        assertNull(config.getUrl(AlarmEvent.Type.ALARM_STARTED));
    }

    @Test
    public void postRequestContainsJsonBody() {
        WebhookConfig config = new WebhookConfig(true, WebhookConfig.Method.POST)
                .setUrl(AlarmEvent.Type.ALARM_STARTED, " https://example.com/hook ");

        WebhookRequest request = factory.create(config, startedEvent());

        assertNotNull(request);
        assertEquals(WebhookConfig.Method.POST, request.method);
        assertEquals("https://example.com/hook", request.url);
        assertNotNull(request.body);
        JsonObject json = JsonParser.parseString(request.body).getAsJsonObject();
        assertEquals("alarm_started", json.get("event").getAsString());
        assertEquals(5, json.getAsJsonObject("alarm").get("id").getAsInt());
    }

    @Test
    public void getRequestAppendsEncodedQueryParameters() {
        WebhookConfig config = new WebhookConfig(true, WebhookConfig.Method.GET)
                .setUrl(AlarmEvent.Type.ALARM_STARTED, "http://nas:1880/alarm?token=a1");

        WebhookRequest request = factory.create(config, startedEvent());

        assertNotNull(request);
        assertEquals(WebhookConfig.Method.GET, request.method);
        assertNull(request.body);
        assertEquals("http://nas:1880/alarm?token=a1&event=alarm_started"
                + "&timestamp=2026-12-07T06%3A30%3A00Z&alarmId=5"
                + "&alarmName=Good%20morning&alarmTime=06%3A30&alarmEnabled=true",
                request.url);
    }

    @Test
    public void appendQueryHandlesSeparatorsAndFragments() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("a", "1");
        params.put("b", "x&y");

        assertEquals("http://h/p?a=1&b=x%26y",
                WebhookRequestFactory.appendQuery("http://h/p", params));
        assertEquals("http://h/p?a=1&b=x%26y",
                WebhookRequestFactory.appendQuery("http://h/p?", params));
        assertEquals("http://h/p?c=3&a=1&b=x%26y",
                WebhookRequestFactory.appendQuery("http://h/p?c=3&", params));
        assertEquals("http://h/p?a=1&b=x%26y#top",
                WebhookRequestFactory.appendQuery("http://h/p#top", params));
        assertEquals("http://h/p",
                WebhookRequestFactory.appendQuery("http://h/p", new LinkedHashMap<>()));
    }

    @Test
    public void methodParsingDefaultsToPost() {
        assertEquals(WebhookConfig.Method.POST, WebhookConfig.Method.parse(null));
        assertEquals(WebhookConfig.Method.POST, WebhookConfig.Method.parse("foo"));
        assertEquals(WebhookConfig.Method.GET, WebhookConfig.Method.parse(" get "));
    }

    @Test
    public void testRequestsAreBuiltForEveryConfiguredUrl() {
        WebhookConfig config = new WebhookConfig(true, WebhookConfig.Method.POST)
                .setUrl(AlarmEvent.Type.ALARM_CHANGED, "https://example.com/changed")
                .setUrl(AlarmEvent.Type.ALARM_EXPIRED, "https://example.com/expired")
                .setUrl(AlarmEvent.Type.ALARM_STOPPED, "invalid");

        List<WebhookRequest> requests = WebhookPreferences.buildTestRequests(config);

        assertEquals(2, requests.size());
        assertEquals("https://example.com/changed", requests.get(0).url);
        JsonObject json = JsonParser.parseString(requests.get(0).body).getAsJsonObject();
        assertTrue(json.get("test").getAsBoolean());
        assertEquals("updated", json.get("change").getAsString());
        assertEquals("https://example.com/expired", requests.get(1).url);
    }
}
