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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.Collections;

public class RouterTest {

    private static HttpRequest request(String method, String path) {
        return new HttpRequest(method, path, null, Collections.emptyMap(), new byte[0]);
    }

    private static HttpResponse text(String value) {
        JsonObject json = new JsonObject();
        json.addProperty("value", value);
        return HttpResponse.json(HttpStatus.OK, json);
    }

    private static String value(HttpResponse response) {
        return JsonParser.parseString(response.getBodyAsString())
                .getAsJsonObject().get("value").getAsString();
    }

    private final Router router = new Router()
            .add("GET", "/api/v1/alarms", (r, p) -> text("list"))
            .add("POST", "/api/v1/alarms/active/stop", (r, p) -> text("stop"))
            .add("GET", "/api/v1/alarms/{id}", (r, p) -> text("get " + p.get("id")))
            .add("DELETE", "/api/v1/alarms/{id}", (r, p) -> text("delete " + p.get("id")));

    @Test
    public void matchesStaticRoute() throws Exception {
        assertEquals("list", value(router.handle(request("GET", "/api/v1/alarms"))));
    }

    @Test
    public void ignoresTrailingSlash() throws Exception {
        assertEquals("list", value(router.handle(request("GET", "/api/v1/alarms/"))));
    }

    @Test
    public void extractsPathParameters() throws Exception {
        assertEquals("get 42", value(router.handle(request("GET", "/api/v1/alarms/42"))));
        assertEquals("delete 7", value(router.handle(request("DELETE", "/api/v1/alarms/7"))));
    }

    @Test
    public void prefersRoutesInRegistrationOrder() throws Exception {
        assertEquals("stop",
                value(router.handle(request("POST", "/api/v1/alarms/active/stop"))));
    }

    @Test
    public void unknownPathIs404() throws Exception {
        assertStatus(404, request("GET", "/api/v2/alarms"));
        assertStatus(404, request("GET", "/"));
        assertStatus(404, request("GET", "/api/v1/alarms/1/2"));
        assertStatus(404, request("GET", "/api/v1//alarms"));
    }

    @Test
    public void wrongMethodIs405WithAllowHeader() throws Exception {
        HttpResponse response = router.handle(request("PATCH", "/api/v1/alarms/1"));
        assertEquals(405, response.status);
        assertEquals("GET, DELETE", response.getHeaders().get("Allow"));
        JsonObject json = JsonParser.parseString(response.getBodyAsString()).getAsJsonObject();
        assertEquals("Method not allowed", json.get("error").getAsString());
    }

    private void assertStatus(int expected, HttpRequest request) {
        try {
            router.handle(request);
            fail();
        } catch (HttpException e) {
            assertEquals(expected, e.getStatus());
        }
    }
}
