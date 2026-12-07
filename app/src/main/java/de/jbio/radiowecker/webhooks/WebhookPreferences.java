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

import android.app.Activity;
import android.content.Context;
import android.text.InputType;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import de.jbio.radiowecker.LocalNetworkPermission;
import de.jbio.radiowecker.R;
import de.jbio.radiowecker.alarmevents.AlarmEvent;
import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;
import de.jbio.radiowecker.alarmevents.AlarmInfo;

/**
 * Wires up the webhook preference screen (preferences_webhooks.xml): URL validation,
 * local network permission and the "send test" action.
 */
public final class WebhookPreferences {

    private WebhookPreferences() {
    }

    public static void setup(@NonNull PreferenceFragmentCompat fragment) {
        for (AlarmEvent.Type type : AlarmEvent.Type.values()) {
            EditTextPreference preference = fragment.findPreference(WebhookSettings.urlKey(type));
            if (preference == null) {
                continue;
            }
            preference.setOnBindEditTextListener(editText -> {
                editText.setInputType(
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                );
                editText.setSingleLine(true);
            });
            preference.setOnPreferenceChangeListener(
                    (pref, newValue) -> onUrlChanged(fragment, newValue)
            );
        }

        Preference test = fragment.findPreference(WebhookSettings.KEY_TEST);
        if (test != null) {
            test.setOnPreferenceClickListener(pref -> {
                sendTestEvents(fragment);
                return true;
            });
        }
    }

    private static boolean onUrlChanged(PreferenceFragmentCompat fragment, Object newValue) {
        String url = (newValue != null) ? newValue.toString().trim() : "";
        if (url.isEmpty()) return true;
        Activity activity = fragment.getActivity();
        if (activity == null) return true;
        if (!WebhookUrlValidator.isValid(url)) {
            Toast.makeText(activity, R.string.webhook_url_invalid, Toast.LENGTH_LONG).show();
            return false;
        }
        if (LocalNetworkPermission.isRequiredFor(activity, url)) {
            LocalNetworkPermission.request(activity);
        }
        return true;
    }

    private static void sendTestEvents(PreferenceFragmentCompat fragment) {
        Context context = fragment.getContext();
        if (context == null) return;
        List<WebhookRequest> requests = buildTestRequests(WebhookSettings.load(context));
        if (requests.isEmpty()) {
            Toast.makeText(context, R.string.webhook_test_none, Toast.LENGTH_SHORT).show();
            return;
        }

        final int total = requests.size();
        final AtomicInteger finished = new AtomicInteger();
        final AtomicInteger succeeded = new AtomicInteger();
        WebhookClient client = WebhookClient.getInstance(context);
        for (WebhookRequest request : requests) {
            client.send(request, success -> {
                if (success) {
                    succeeded.incrementAndGet();
                }
                if (finished.incrementAndGet() < total || !fragment.isAdded()) return;
                Context ctx = fragment.requireContext();
                String text = ctx.getString(R.string.webhook_test_result, succeeded.get(), total);
                Toast.makeText(ctx, text, Toast.LENGTH_LONG).show();
            });
        }
    }

    @NonNull
    static List<WebhookRequest> buildTestRequests(@NonNull WebhookConfig config) {
        WebhookRequestFactory factory = new WebhookRequestFactory(new AlarmEventFormatter());
        AlarmInfo sample = new AlarmInfo.Builder()
                .setName("Test")
                .setTime(7, 0, 0)
                .setEnabled(true)
                .build();
        long now = System.currentTimeMillis();
        List<WebhookRequest> requests = new ArrayList<>();
        for (AlarmEvent.Type type : AlarmEvent.Type.values()) {
            AlarmEvent event = AlarmEvent.builder(type, now)
                    .setAlarm(sample)
                    .setChange(type == AlarmEvent.Type.ALARM_CHANGED
                            ? AlarmEvent.Change.UPDATED : null)
                    .setTest(true)
                    .build();
            WebhookRequest request = factory.create(config, event);
            if (request != null) {
                requests.add(request);
            }
        }
        return requests;
    }
}
