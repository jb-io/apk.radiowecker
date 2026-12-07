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

/**
 * A message to publish. All messages are sent with QoS 1.
 */
public final class OutgoingMessage {

    @NonNull
    public final String topic;
    /** An empty payload with retain deletes a retained message. */
    @NonNull
    public final String payload;
    public final boolean retain;

    public OutgoingMessage(@NonNull String topic, @NonNull String payload, boolean retain) {
        this.topic = topic;
        this.payload = payload;
        this.retain = retain;
    }

    @NonNull
    public static OutgoingMessage retained(@NonNull String topic, @NonNull String payload) {
        return new OutgoingMessage(topic, payload, true);
    }

    /**
     * @return a message that removes the retained message of the topic.
     */
    @NonNull
    public static OutgoingMessage clear(@NonNull String topic) {
        return new OutgoingMessage(topic, "", true);
    }

    @NonNull
    @Override
    public String toString() {
        return topic + (retain ? " (retained): " : ": ") + payload;
    }
}
