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

import java.util.Locale;
import java.util.Objects;

import de.jbio.radiowecker.Utility;

/**
 * Immutable MQTT settings plus the validation and default rules for them. Plain Java, see
 * {@link MqttSettings} for loading the values from the preferences.
 */
public final class MqttConfig {

    /** Reasons why a configuration cannot be used to connect. */
    public enum Problem {
        HOST,
        PORT,
        CLIENT_ID,
        BASE_TOPIC,
        DISCOVERY_PREFIX,
        CHARGE_LIMITS
    }

    public static final int DEFAULT_PORT = 1883;
    public static final int DEFAULT_INTERVAL_SECONDS = 300;
    public static final int MIN_INTERVAL_SECONDS = 30;
    public static final int MAX_INTERVAL_SECONDS = 24 * 60 * 60;
    public static final String DEFAULT_DISCOVERY_PREFIX = "homeassistant";
    public static final String DEFAULT_TOPIC_ROOT = "radiowecker";
    public static final int DEFAULT_CHARGE_LOWER = 20;
    public static final int DEFAULT_CHARGE_UPPER = 80;

    static final int MAX_HOST_LENGTH = 253;
    static final int MAX_TOPIC_LENGTH = 200;
    static final int MAX_CLIENT_ID_LENGTH = 64;
    private static final String FALLBACK_DEVICE_NAME = "android";

    public final boolean enabled;
    @NonNull
    public final String host;
    public final int port;
    public final boolean tls;
    @NonNull
    public final String username;
    @NonNull
    public final String password;
    @NonNull
    public final String clientId;
    @NonNull
    public final String baseTopic;
    public final boolean discoveryEnabled;
    @NonNull
    public final String discoveryPrefix;
    /** Interval of the periodic state publication, 0 = only on changes. */
    public final int intervalSeconds;
    public final boolean singleTopics;
    public final int chargeLower;
    public final int chargeUpper;

    private MqttConfig(Builder builder) {
        enabled = builder.enabled;
        host = builder.host.trim();
        port = builder.port;
        tls = builder.tls;
        username = builder.username;
        password = builder.password;
        clientId = builder.clientId.trim();
        baseTopic = builder.baseTopic.trim();
        discoveryEnabled = builder.discoveryEnabled;
        discoveryPrefix = builder.discoveryPrefix.trim();
        intervalSeconds = builder.intervalSeconds;
        singleTopics = builder.singleTopics;
        chargeLower = builder.chargeLower;
        chargeUpper = builder.chargeUpper;
    }

    /**
     * @return the first problem of the configuration, null if it can be used.
     */
    @Nullable
    public Problem findProblem() {
        if (!isValidHost(host)) return Problem.HOST;
        if (port < 1 || port > 65535) return Problem.PORT;
        if (!isValidClientId(clientId)) return Problem.CLIENT_ID;
        if (!isValidTopic(baseTopic)) return Problem.BASE_TOPIC;
        if (discoveryEnabled && !isValidTopic(discoveryPrefix)) return Problem.DISCOVERY_PREFIX;
        if (!isValidChargeLimits(chargeLower, chargeUpper)) return Problem.CHARGE_LIMITS;
        return null;
    }

    /**
     * @return true if both configurations use the same connection (broker, credentials,
     * client id and last will topic), i.e. a change does not require a reconnect.
     */
    public boolean hasSameConnection(@NonNull MqttConfig other) {
        return host.equals(other.host)
                && port == other.port
                && tls == other.tls
                && username.equals(other.username)
                && password.equals(other.password)
                && clientId.equals(other.clientId)
                && baseTopic.equals(other.baseTopic);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MqttConfig)) return false;
        MqttConfig other = (MqttConfig) o;
        return enabled == other.enabled
                && hasSameConnection(other)
                && discoveryEnabled == other.discoveryEnabled
                && discoveryPrefix.equals(other.discoveryPrefix)
                && intervalSeconds == other.intervalSeconds
                && singleTopics == other.singleTopics
                && chargeLower == other.chargeLower
                && chargeUpper == other.chargeUpper;
    }

    @Override
    public int hashCode() {
        return Objects.hash(host, port, clientId, baseTopic);
    }

    /**
     * @return the port or -1 if the value is not a number between 1 and 65535.
     */
    public static int parsePort(@Nullable String value) {
        int port = parseNumber(value, 5);
        return (port >= 1 && port <= 65535) ? port : -1;
    }

    /**
     * @return the interval in seconds (0 = off) or -1 if the value is invalid.
     */
    public static int parseInterval(@Nullable String value) {
        int seconds = parseNumber(value, 6);
        if (seconds == 0) return 0;
        return (seconds >= MIN_INTERVAL_SECONDS && seconds <= MAX_INTERVAL_SECONDS)
                ? seconds : -1;
    }

    /**
     * @return the percentage or -1 if the value is not a number between 0 and 100.
     */
    public static int parsePercent(@Nullable String value) {
        int percent = parseNumber(value, 3);
        return (percent <= 100) ? percent : -1;
    }

    private static int parseNumber(@Nullable String value, int maxDigits) {
        if (value == null) return -1;
        String text = value.trim();
        if (text.isEmpty() || text.length() > maxDigits) return -1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') return -1;
        }
        return Integer.parseInt(text);
    }

    public static boolean isValidChargeLimits(int lower, int upper) {
        return lower >= 0 && upper <= 100 && lower < upper;
    }

    /**
     * Accepts host names and IP addresses (IPv6 optionally in brackets), no URLs.
     */
    public static boolean isValidHost(@Nullable String host) {
        if (Utility.isEmpty(host)) return false;
        String text = host.trim();
        if (text.isEmpty() || text.length() > MAX_HOST_LENGTH) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_'
                    || c == ':' || c == '[' || c == ']' || c == '%';
            if (!allowed) return false;
        }
        return true;
    }

    /**
     * @return true for a topic usable as prefix: no wildcards, no leading or trailing slash,
     * no empty levels, no control characters and no reserved topic ("$SYS", ...).
     */
    public static boolean isValidTopic(@Nullable String topic) {
        if (Utility.isEmpty(topic)) return false;
        if (topic.length() > MAX_TOPIC_LENGTH) return false;
        if (topic.startsWith("/") || topic.endsWith("/") || topic.contains("//")) return false;
        if (topic.startsWith("$")) return false;
        for (int i = 0; i < topic.length(); i++) {
            char c = topic.charAt(i);
            if (c == '+' || c == '#' || c < 0x20 || c == 0x7f) return false;
        }
        return true;
    }

    public static boolean isValidClientId(@Nullable String clientId) {
        if (Utility.isEmpty(clientId)) return false;
        if (clientId.length() > MAX_CLIENT_ID_LENGTH) return false;
        for (int i = 0; i < clientId.length(); i++) {
            char c = clientId.charAt(i);
            // wildcards are allowed by MQTT, but often rejected by broker ACLs
            if (c <= 0x20 || c == 0x7f || c == '+' || c == '#') return false;
        }
        return true;
    }

    /**
     * @return the device model as topic and id friendly name, e.g. "pixel-7".
     */
    @NonNull
    public static String deviceName(@Nullable String model) {
        if (model == null) return FALLBACK_DEVICE_NAME;
        String name = model.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        return name.isEmpty() ? FALLBACK_DEVICE_NAME : name;
    }

    /**
     * @param suffix random characters that make the id unique per installation.
     */
    @NonNull
    public static String defaultClientId(@Nullable String model, @NonNull String suffix) {
        return DEFAULT_TOPIC_ROOT + "-" + deviceName(model) + "-" + suffix;
    }

    @NonNull
    public static String defaultBaseTopic(@Nullable String model) {
        return DEFAULT_TOPIC_ROOT + "/" + deviceName(model);
    }

    public static final class Builder {
        private boolean enabled;
        private String host = "";
        private int port = DEFAULT_PORT;
        private boolean tls;
        private String username = "";
        private String password = "";
        private String clientId = "";
        private String baseTopic = "";
        private boolean discoveryEnabled = true;
        private String discoveryPrefix = DEFAULT_DISCOVERY_PREFIX;
        private int intervalSeconds = DEFAULT_INTERVAL_SECONDS;
        private boolean singleTopics = true;
        private int chargeLower = DEFAULT_CHARGE_LOWER;
        private int chargeUpper = DEFAULT_CHARGE_UPPER;

        @NonNull
        public Builder setEnabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        @NonNull
        public Builder setHost(@Nullable String host) {
            this.host = (host != null) ? host : "";
            return this;
        }

        @NonNull
        public Builder setPort(int port) {
            this.port = port;
            return this;
        }

        @NonNull
        public Builder setTls(boolean tls) {
            this.tls = tls;
            return this;
        }

        @NonNull
        public Builder setCredentials(@Nullable String username, @Nullable String password) {
            this.username = (username != null) ? username : "";
            this.password = (password != null) ? password : "";
            return this;
        }

        @NonNull
        public Builder setClientId(@Nullable String clientId) {
            this.clientId = (clientId != null) ? clientId : "";
            return this;
        }

        @NonNull
        public Builder setBaseTopic(@Nullable String baseTopic) {
            this.baseTopic = (baseTopic != null) ? baseTopic : "";
            return this;
        }

        @NonNull
        public Builder setDiscovery(boolean enabled, @Nullable String prefix) {
            this.discoveryEnabled = enabled;
            this.discoveryPrefix = (prefix != null) ? prefix : "";
            return this;
        }

        @NonNull
        public Builder setIntervalSeconds(int intervalSeconds) {
            this.intervalSeconds = intervalSeconds;
            return this;
        }

        @NonNull
        public Builder setSingleTopics(boolean singleTopics) {
            this.singleTopics = singleTopics;
            return this;
        }

        @NonNull
        public Builder setChargeLimits(int lower, int upper) {
            this.chargeLower = lower;
            this.chargeUpper = upper;
            return this;
        }

        @NonNull
        public MqttConfig build() {
            return new MqttConfig(this);
        }
    }
}
