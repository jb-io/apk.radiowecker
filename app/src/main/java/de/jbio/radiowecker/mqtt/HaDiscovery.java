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

package de.jbio.radiowecker.mqtt;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates the Home Assistant MQTT discovery configuration
 * ({@code <prefix>/<component>/<node id>/<object id>/config}, retained). All entities
 * belong to one device and use the availability topic. Plain Java.
 */
public final class HaDiscovery {

    /** Device information shown in Home Assistant. */
    public static final class Device {
        @NonNull
        final String name;
        @NonNull
        final String model;
        @NonNull
        final String manufacturer;
        @NonNull
        final String swVersion;

        public Device(@NonNull String name, @NonNull String model,
                      @NonNull String manufacturer, @NonNull String swVersion) {
            this.name = name;
            this.model = model;
            this.manufacturer = manufacturer;
            this.swVersion = swVersion;
        }
    }

    private static final String PRESS = "PRESS";
    private static final String DIAGNOSTIC = "diagnostic";

    private final String prefix;
    private final String nodeId;
    private final MqttTopics topics;
    private final Device device;

    public HaDiscovery(@NonNull String prefix, @NonNull String clientId,
                       @NonNull MqttTopics topics, @NonNull Device device) {
        this.prefix = prefix;
        this.nodeId = nodeId(clientId);
        this.topics = topics;
        this.device = device;
    }

    /**
     * @return the client id reduced to the characters allowed in discovery topics.
     */
    @NonNull
    static String nodeId(@NonNull String clientId) {
        String id = clientId.replaceAll("[^a-zA-Z0-9_-]", "_");
        return id.isEmpty() ? "radiowecker" : id;
    }

    /**
     * @return the subscription topic of the Home Assistant birth message.
     */
    @NonNull
    public String statusTopic() {
        return prefix + "/status";
    }

    /**
     * @return the configuration of all entities except the alarm switches.
     */
    @NonNull
    public List<OutgoingMessage> staticConfigs() {
        List<OutgoingMessage> messages = new ArrayList<>();
        for (Entity entity : staticEntities()) {
            messages.add(OutgoingMessage.retained(entity.configTopic(), entity.json.toString()));
        }
        return messages;
    }

    /**
     * @return messages that remove all entities except the alarm switches.
     */
    @NonNull
    public List<OutgoingMessage> clearStaticConfigs() {
        List<OutgoingMessage> messages = new ArrayList<>();
        for (Entity entity : staticEntities()) {
            messages.add(OutgoingMessage.clear(entity.configTopic()));
        }
        return messages;
    }

    /**
     * A switch that enables or disables the alarm, with all alarm fields as attributes.
     */
    @NonNull
    public OutgoingMessage alarmSwitch(long id, @NonNull String label) {
        Entity entity = entity("switch", "alarm_" + id, label)
                .stateTopic(topics.alarm(id), "{{ 'ON' if value_json.enabled else 'OFF' }}")
                .put("command_topic", topics.command("alarms/" + id + "/set"))
                .put("payload_on", "ON")
                .put("payload_off", "OFF")
                .put("json_attributes_topic", topics.alarm(id))
                .put("icon", "mdi:alarm");
        return OutgoingMessage.retained(entity.configTopic(), entity.json.toString());
    }

    @NonNull
    public OutgoingMessage clearAlarmSwitch(long id) {
        return OutgoingMessage.clear(configTopic("switch", "alarm_" + id));
    }

    private List<Entity> staticEntities() {
        String state = topics.state();
        List<Entity> entities = new ArrayList<>();
        entities.add(entity("sensor", "next_alarm", "Next alarm")
                .stateTopic(state, "{{ value_json.next_alarm }}")
                .put("device_class", "timestamp")
                .put("icon", "mdi:alarm"));
        entities.add(entity("binary_sensor", "alarm_ringing", "Alarm ringing")
                .stateTopic(state, onOff("alarm_ringing"))
                .put("icon", "mdi:alarm-bell"));
        entities.add(button("alarm_stop", "Stop alarm", "alarm/stop", "mdi:alarm-off"));
        entities.add(button("alarm_snooze", "Snooze alarm", "alarm/snooze", "mdi:alarm-snooze"));
        entities.add(entity("binary_sensor", "radio_playing", "Radio playing")
                .stateTopic(state, onOff("radio_playing"))
                .put("icon", "mdi:radio"));
        entities.add(entity("sensor", "radio_station", "Radio station")
                .stateTopic(state, "{{ value_json.radio_station }}")
                .put("icon", "mdi:radio-tower"));
        entities.add(entity("sensor", "radio_title", "Radio title")
                .stateTopic(state, "{{ value_json.radio_title }}")
                .put("icon", "mdi:music-note"));
        addDeviceEntities(entities, state);
        entities.add(button("refresh", "Refresh", "refresh", "mdi:refresh")
                .put("entity_category", DIAGNOSTIC));
        return entities;
    }

    private void addDeviceEntities(List<Entity> entities, String state) {
        entities.add(entity("sensor", "battery", "Battery")
                .stateTopic(state, "{{ value_json.soc }}")
                .put("device_class", "battery")
                .put("unit_of_measurement", "%")
                .put("state_class", "measurement"));
        entities.add(entity("binary_sensor", "charging", "Charging")
                .stateTopic(state, onOff("charging"))
                .put("device_class", "battery_charging"));
        entities.add(entity("binary_sensor", "charge_recommended", "Charging recommended")
                .stateTopic(state, onOff("charge_recommended"))
                .put("icon", "mdi:battery-sync"));
        entities.add(entity("sensor", "power_source", "Power source")
                .stateTopic(state, "{{ value_json.power_source }}")
                .put("icon", "mdi:power-plug")
                .put("entity_category", DIAGNOSTIC));
        entities.add(entity("binary_sensor", "display_on", "Display")
                .stateTopic(state, onOff("display_on"))
                .put("icon", "mdi:cellphone-screenshot"));
        entities.add(entity("sensor", "battery_temperature", "Battery temperature")
                .stateTopic(state, "{{ value_json.temperature_c }}")
                .put("device_class", "temperature")
                .put("unit_of_measurement", "°C")
                .put("state_class", "measurement")
                .put("entity_category", DIAGNOSTIC));
        entities.add(entity("sensor", "battery_voltage", "Battery voltage")
                .stateTopic(state, "{{ value_json.voltage_mv }}")
                .put("device_class", "voltage")
                .put("unit_of_measurement", "mV")
                .put("state_class", "measurement")
                .put("entity_category", DIAGNOSTIC));
        entities.add(entity("sensor", "uptime", "Uptime")
                .stateTopic(state, "{{ value_json.uptime_s }}")
                .put("device_class", "duration")
                .put("unit_of_measurement", "s")
                .put("entity_category", DIAGNOSTIC));
    }

    private static String onOff(String field) {
        return "{{ 'ON' if value_json." + field + " else 'OFF' }}";
    }

    private Entity button(String objectId, String name, String command, String icon) {
        return entity("button", objectId, name)
                .put("command_topic", topics.command(command))
                .put("payload_press", PRESS)
                .put("icon", icon);
    }

    private Entity entity(String component, String objectId, String name) {
        return new Entity(component, objectId, name);
    }

    private String configTopic(String component, String objectId) {
        return prefix + "/" + component + "/" + nodeId + "/" + objectId + "/config";
    }

    private JsonObject deviceJson() {
        JsonObject json = new JsonObject();
        JsonArray identifiers = new JsonArray();
        identifiers.add(nodeId);
        json.add("identifiers", identifiers);
        json.addProperty("name", device.name);
        json.addProperty("model", device.model);
        json.addProperty("manufacturer", device.manufacturer);
        json.addProperty("sw_version", device.swVersion);
        return json;
    }

    private final class Entity {
        final String component;
        final String objectId;
        final JsonObject json = new JsonObject();

        Entity(String component, String objectId, String name) {
            this.component = component;
            this.objectId = objectId;
            json.addProperty("name", name);
            json.addProperty("unique_id", nodeId + "_" + objectId);
            json.addProperty("availability_topic", topics.availability());
            json.addProperty("payload_available", MqttTopics.ONLINE);
            json.addProperty("payload_not_available", MqttTopics.OFFLINE);
            json.add("device", deviceJson());
        }

        Entity stateTopic(String topic, String valueTemplate) {
            json.addProperty("state_topic", topic);
            json.addProperty("value_template", valueTemplate);
            return this;
        }

        Entity put(String key, @Nullable String value) {
            json.addProperty(key, value);
            return this;
        }

        String configTopic() {
            return HaDiscovery.this.configTopic(component, objectId);
        }
    }
}
