/*
 * NightDream
 * Copyright (C) 2025 Stefan Fruhner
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

package de.jbio.radiowecker.ui;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;

import androidx.exifinterface.media.ExifInterface;

import de.jbio.radiowecker.databinding.ExifViewBinding;

import java.io.File;
import java.io.IOException;

public class ExifView {
    private static final String TAG = ExifView.class.getSimpleName();
    private final ExifViewBinding exifBinding;

    public ExifView(Context mContext) {
        LayoutInflater inflater = LayoutInflater.from(mContext);
        exifBinding = ExifViewBinding.inflate(inflater);
    }

    public View getView() {
        return exifBinding.getRoot();
    }

    public Boolean getExifView(File file, int secondaryColor) {
        Log.d(TAG, "getExifInformation");

        if (file == null) {
            return false;
        }

        try {
            String exifDate = "";
            String exifTime = "";

            exifBinding.setExifTextColor(secondaryColor);

            ExifInterface exif = new ExifInterface(file);

            String tagDateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (tagDateTime != null) {
                String[] exifDateTime = tagDateTime.split(" ");
                String[] exifDateSplit = exifDateTime[0].split(":");
                exifDate = exifDateSplit[2] + "." + exifDateSplit[1] + "." + exifDateSplit[0];
                exifTime = exifDateTime[1];
            }

            exifBinding.setExifDate(exifDate);
            exifBinding.setExifTime(exifTime);

            return true;
        } catch (IOException | IndexOutOfBoundsException e) {
            Log.e(TAG, "exception: ", e);
            return false;
        }
    }
}