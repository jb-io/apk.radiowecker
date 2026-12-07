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

import androidx.annotation.Nullable;

/**
 * Charging recommendation with hysteresis, ported from the Device Info MQTT app: charge at
 * or below the lower limit, stop at or above the upper limit and keep the last
 * recommendation in between. Lets e.g. a smart plug keep the battery of a permanently
 * docked device between 20 and 80 %.
 */
public final class ChargeAdvisor {

    private ChargeAdvisor() {
    }

    /**
     * @param previous the last recommendation, null if there is none.
     * @param powered  whether the device is connected to a power source.
     * @return the previous recommendation if the state of charge is unknown.
     */
    @Nullable
    public static Boolean recommend(@Nullable Boolean previous, @Nullable Integer soc,
                                    int lower, int upper, boolean powered) {
        if (soc == null) return previous;
        if (soc <= lower) return true;
        if (soc >= upper) return false;
        return (previous != null) ? previous : powered;
    }
}
