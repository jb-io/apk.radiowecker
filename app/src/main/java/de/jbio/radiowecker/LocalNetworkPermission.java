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

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import de.jbio.radiowecker.radiostreamapi.LocalNetworkAddress;

/**
 * Handles the ACCESS_LOCAL_NETWORK runtime permission (Android 17+), which is required to
 * play radio streams hosted in the local network and to accept connections from it (REST
 * API). Requests are only made from activities;
 * services rely on the regular stream failure handling (e.g. the alarm tone fallback).
 */
public final class LocalNetworkPermission {

    public static final int REQUEST_CODE = 1037;

    private LocalNetworkPermission() {
    }

    /**
     * @return true if the stream is hosted in the local network and the permission
     * still has to be granted.
     */
    public static boolean isRequiredFor(@NonNull Context context, @Nullable String streamUrl) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return false;
        if (!LocalNetworkAddress.isLocalUrl(streamUrl)) return false;
        return ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_LOCAL_NETWORK
        ) != PackageManager.PERMISSION_GRANTED;
    }

    /**
     * @return true if the permission is required (Android 17+) but not granted. Used for
     * features that talk to arbitrary local hosts, e.g. the REST API server, which needs it
     * to accept incoming connections from the local network.
     */
    public static boolean isMissing(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return false;
        return ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_LOCAL_NETWORK
        ) != PackageManager.PERMISSION_GRANTED;
    }

    public static void request(@NonNull Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return;
        ActivityCompat.requestPermissions(
                activity, new String[]{Manifest.permission.ACCESS_LOCAL_NETWORK}, REQUEST_CODE
        );
    }

    public static void request(@NonNull ActivityResultLauncher<String> launcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return;
        launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
    }

    public static boolean isGranted(@NonNull int[] grantResults) {
        return grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    }
}
