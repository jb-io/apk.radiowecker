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

package de.jbio.radiowecker;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.jbio.radiowecker.repositories.FlashlightProvider;
import de.jbio.radiowecker.repositories.FlashlightTimer;

/**
 * Adapts the flashlight preferences (preferences_behaviour.xml) to the capabilities of the
 * device's flash unit.
 */
public final class FlashlightPreferences {

    private static final String KEY_CATEGORY = "flashlightCategory";

    private FlashlightPreferences() {
    }

    public static void setup(@NonNull PreferenceFragmentCompat fragment) {
        Context context = fragment.requireContext().getApplicationContext();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        // Querying the camera characteristics is an IPC call, keep it off the main thread.
        executor.execute(() -> {
            FlashlightProvider flash = new FlashlightProvider(context);
            boolean hasFlash = flash.hasCameraFlash();
            int maxStrengthLevel = flash.getMaxStrengthLevel();
            mainHandler.post(() -> apply(fragment, hasFlash, maxStrengthLevel));
            executor.shutdown();
        });
    }

    private static void apply(PreferenceFragmentCompat fragment, boolean hasFlash,
                              int maxStrengthLevel) {
        if (!fragment.isAdded()) return;
        if (!hasFlash) {
            Preference category = fragment.findPreference(KEY_CATEGORY);
            if (category != null) {
                category.setVisible(false);
            }
            return;
        }
        Preference brightness = fragment.findPreference(Settings.KEY_FLASHLIGHT_BRIGHTNESS);
        if (brightness == null || FlashlightTimer.isDimmable(maxStrengthLevel)) return;
        brightness.setEnabled(false);
        brightness.setSummary(R.string.flashlight_brightness_unsupported);
    }
}
