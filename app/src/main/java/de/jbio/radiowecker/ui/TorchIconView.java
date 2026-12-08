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
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.content.ContextCompat;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.repositories.FlashlightTimer;

/**
 * Flashlight icon that shows the remaining time of the auto-off timer as a small badge at its
 * bottom edge. The badge is drawn inside the icon bounds, so the layout is not affected.
 * The countdown only ticks while a timer runs, the view is attached and ticking is enabled.
 */
public class TorchIconView extends AppCompatImageView {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::updateCountdown;
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF badgeRect = new RectF();
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private float textSize;
    private float badgePadding;
    private float cornerRadius;
    private long offAtMillis = FlashlightTimer.NO_TIMER;
    private String label = "";
    private boolean ticking = true;

    public TorchIconView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public TorchIconView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public TorchIconView(@NonNull Context context, @Nullable AttributeSet attrs,
                         int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        Resources res = context.getResources();
        textSize = res.getDimension(R.dimen.flashlight_badge_text_size);
        badgePadding = res.getDimension(R.dimen.flashlight_badge_padding);
        cornerRadius = res.getDimension(R.dimen.flashlight_badge_corner_radius);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextSize(textSize);
        textPaint.setColor(Color.WHITE);
        badgePaint.setColor(ContextCompat.getColor(context, R.color.flashlight_badge_background));
    }

    /**
     * Sets the time at which the torch turns off. Pass {@link FlashlightTimer#NO_TIMER} to hide
     * the badge and stop the countdown.
     */
    public void setAutoOffAtMillis(long offAtMillis) {
        this.offAtMillis = offAtMillis;
        updateCountdown();
    }

    /**
     * Enables or disables the per-second countdown, e.g. while the icon is off-screen. When
     * enabled again, the label is resynced from the stored end time immediately.
     */
    public void setTicking(boolean ticking) {
        if (this.ticking == ticking) return;
        this.ticking = ticking;
        updateCountdown();
    }

    public void setBadgeTextColor(int color) {
        textPaint.setColor(color);
        if (!label.isEmpty()) {
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Resync from the stored end time, the view may have been detached for a while.
        updateCountdown();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void updateCountdown() {
        handler.removeCallbacks(tick);
        long now = System.currentTimeMillis();
        String newLabel = isAttachedToWindow()
                ? FlashlightTimer.formatRemaining(offAtMillis, now) : "";
        if (!newLabel.equals(label)) {
            label = newLabel;
            invalidate();
        }
        // While detached the end time is kept, so that onAttachedToWindow() can resync.
        if (label.isEmpty() || !ticking) return;
        handler.postDelayed(tick, FlashlightTimer.millisUntilNextTick(offAtMillis, now));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (label.isEmpty()) return;
        fitTextSize();
        textPaint.getFontMetrics(metrics);
        float textWidth = textPaint.measureText(label);
        float textHeight = metrics.descent - metrics.ascent;
        float centerX = getWidth() / 2f;
        float bottom = getHeight();
        float top = bottom - textHeight - badgePadding;
        float halfWidth = textWidth / 2f + 2 * badgePadding;
        badgeRect.set(centerX - halfWidth, top, centerX + halfWidth, bottom);
        canvas.drawRoundRect(badgeRect, cornerRadius, cornerRadius, badgePaint);
        float baseline = bottom - badgePadding / 2f - metrics.descent;
        canvas.drawText(label, centerX, baseline, textPaint);
    }

    // Shrinks the text if the label (e.g. "1:00:00" or large font scale) is wider than the icon.
    private void fitTextSize() {
        textPaint.setTextSize(textSize);
        float available = getWidth() - 4 * badgePadding;
        float width = textPaint.measureText(label);
        if (available > 0 && width > available) {
            textPaint.setTextSize(textSize * available / width);
        }
    }
}
