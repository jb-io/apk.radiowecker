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

package de.jbio.radiowecker.geocoder;

import androidx.annotation.NonNull;

import de.jbio.radiowecker.Utility;

import java.util.Locale;

public class City {

    public String name;
    public String countryCode;
    public String countryName;
    public String postalCode;
    public double lat = 0.0f;
    public double lon = 0.0f;

    @NonNull
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(name);
        if (!Utility.isEmpty(countryCode)) {
            sb.append(" (").append(countryCode).append(")");
        }
        if (!Utility.isEmpty(postalCode)) {
            sb.append(" [").append(postalCode).append("]");
        }
        sb.append(String.format(Locale.ROOT, " (%.2f, %.2f)", lat, lon));
        return sb.toString();
    }
}
