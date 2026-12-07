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

package de.jbio.radiowecker.ui;

import android.content.Context;
import android.view.Menu;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.repositories.FlashlightProvider;

/**
 * Popup menu shown on a long press on the flashlight icon. It offers switching the torch on
 * permanently or for one of the two configured durations.
 */
public final class FlashlightMenu {

    private static final int ITEM_REMAINING = 1;
    private static final int ITEM_ON = 2;
    private static final int ITEM_ON_SHORT = 3;
    private static final int ITEM_ON_LONG = 4;
    private static final int ITEM_OFF = 5;

    private FlashlightMenu() {
    }

    /**
     * Shows the menu anchored to the given view. {@code onChanged} runs after the torch state
     * was changed. Returns the menu so that the caller can dismiss it.
     */
    @NonNull
    public static PopupMenu show(@NonNull View anchor, @NonNull FlashlightProvider flash,
                            @NonNull Runnable onChanged) {
        Context context = anchor.getContext();
        int shortMinutes = Settings.getFlashlightTimerMinutes(context, false);
        int longMinutes = Settings.getFlashlightTimerMinutes(context, true);

        PopupMenu popup = new PopupMenu(context, anchor);
        Menu menu = popup.getMenu();
        int remaining = flash.getRemainingMinutes();
        if (remaining > 0) {
            menu.add(Menu.NONE, ITEM_REMAINING, Menu.NONE,
                    context.getString(R.string.flashlight_turns_off_in, remaining))
                    .setEnabled(false);
        }
        menu.add(Menu.NONE, ITEM_ON, Menu.NONE, R.string.flashlight_menu_on);
        menu.add(Menu.NONE, ITEM_ON_SHORT, Menu.NONE,
                context.getString(R.string.flashlight_menu_on_for, shortMinutes));
        if (longMinutes != shortMinutes) {
            menu.add(Menu.NONE, ITEM_ON_LONG, Menu.NONE,
                    context.getString(R.string.flashlight_menu_on_for, longMinutes));
        }
        if (flash.isFlashlightOn()) {
            menu.add(Menu.NONE, ITEM_OFF, Menu.NONE, R.string.flashlight_menu_off);
        }
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == ITEM_ON) {
                flash.turnOn();
            } else if (id == ITEM_ON_SHORT) {
                turnOnFor(context, flash, shortMinutes);
            } else if (id == ITEM_ON_LONG) {
                turnOnFor(context, flash, longMinutes);
            } else if (id == ITEM_OFF) {
                flash.turnOff();
            } else {
                return false;
            }
            onChanged.run();
            return true;
        });
        popup.show();
        return popup;
    }

    private static void turnOnFor(Context context, FlashlightProvider flash, int minutes) {
        flash.turnOnFor(minutes);
        if (!flash.isFlashlightOn()) return;
        String text = context.getString(R.string.flashlight_turns_off_in, minutes);
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }
}
