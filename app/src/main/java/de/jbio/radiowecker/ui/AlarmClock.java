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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.SetAlarmClockActivity;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnAlarmDeleted;
import de.jbio.radiowecker.events.OnAlarmSet;
import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.repositories.VibrationHandler;
import de.jbio.radiowecker.services.AlarmHandlerService;
import de.jbio.radiowecker.services.SqliteIntentService;


public class AlarmClock extends RelativeLayout {
    private static final String TAG = AlarmClock.class.getSimpleName();
    private final TextView alarmTimeTextView;
    protected AlarmClockView alarmClockView;
    private int customSecondaryColor = Color.parseColor("#C2C2C2");
    private boolean hasUserInteraction = false;
    private SimpleTime currentlyActiveAlarm = null;
    private AlarmSliderView alarmSliderView = null;
    private boolean useAlarmStopSlider = false;
    private String alarmSliderOrientation = Settings.ALARM_SLIDER_ORIENTATION_HORIZONTAL;
    private final int[] sliderLocation = new int[2];
    private final int[] ownLocation = new int[2];
    private final Runnable updateLabelRunnable = this::updateLabel;
    // true while the label is placed by an estimate instead of the real slider bounds
    private boolean sliderLeftEstimated = false;
    // the slider positions itself, so its bounds may change without a change of this view
    private final OnLayoutChangeListener sliderLayoutListener =
            (v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                // a slider shown again keeps its old bounds, so check the estimate too
                if (l != oldL || r != oldR || sliderLeftEstimated) {
                    // never change layout params during a layout pass
                    removeCallbacks(updateLabelRunnable);
                    post(updateLabelRunnable);
                }
            };

    public AlarmClock(Context context) {
        super(context);
        alarmTimeTextView = new TextView(context); // initialize here to avoid final variable error
        init(null);
    }

    @SuppressLint("ClickableViewAccessibility")
    public AlarmClock(Context context, AttributeSet attrs) {
        super(context, attrs);
        alarmTimeTextView = new TextView(context); // initialize here to avoid final variable error
        init(attrs);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void init(AttributeSet attrs) {
        setClipChildren(false);
        setHapticFeedbackEnabled(true);
        initColorFilters();

        alarmClockView = new AlarmClockView(getContext(), attrs);
        LayoutParams layoutAlarmClockView = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);

        alarmTimeTextView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        alarmTimeTextView.setMarqueeRepeatLimit(-1);
        alarmTimeTextView.setHorizontallyScrolling(true);
        alarmTimeTextView.setSingleLine();

        alarmTimeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        alarmTimeTextView.setShadowLayer(8f, 2f, 2f, Color.BLACK);
        alarmTimeTextView.setPadding(32, 16, 32, 16);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor("#99000000")); // Semi-transparent dark backing
        badgeBg.setCornerRadius(24f);
        alarmTimeTextView.setBackground(badgeBg);
        alarmTimeTextView.setHapticFeedbackEnabled(true);
        alarmTimeTextView.setOnTouchListener(new OnTouchListener() {
            final Handler handler = new Handler(Looper.getMainLooper());
            boolean isLongPressed = false;
            final Runnable longPress = () -> {
                Log.d(TAG, "longPress triggered");
                isLongPressed = true;
                alarmTimeTextView.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                );
                VibrationHandler vibrationHandler = new VibrationHandler(getContext());
                vibrationHandler.startOneShotVibration(150);
            };
            float startRawX = 0;
            float startRawY = 0;
            float max_move_seen = 0;
            boolean hasMovedBeyondSlop = false;
            long timestampDown = 0;
            final float threshold = 0.50f;

            @Override
            public boolean onTouch(View view, MotionEvent motionEvent) {
                if (AlarmHandlerService.alarmIsRunning() || !isClickable()) {
                    return false;
                }
                int action = motionEvent.getAction();
                float x = motionEvent.getX();
                float rawX = motionEvent.getRawX();
                float rawY = motionEvent.getRawY();
                long now = System.currentTimeMillis();

                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        Log.d(TAG, "DOWN:" + x);
                        hasUserInteraction = true;
                        timestampDown = now;
                        startRawX = rawX;
                        startRawY = rawY;
                        max_move_seen = 0;
                        hasMovedBeyondSlop = false;
                        isLongPressed = false;
                        handler.postDelayed(longPress, 500);

                        break;
                    case MotionEvent.ACTION_MOVE:
                        Log.d(TAG, "MOVE:" + x);
                        float deltaX = rawX - startRawX;
                        float deltaY = rawY - startRawY;
                        float totalDistance = (float) Math.hypot(deltaX, deltaY);
                        int touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (!isLongPressed && totalDistance > touchSlop) {
                            hasMovedBeyondSlop = true;
                            handler.removeCallbacks(longPress);
                        }
                        if (isLongPressed) {
                            if (deltaX > 0.f) {
                                alarmTimeTextView.setPadding((int) deltaX, 0, 0, 0);
                                float alpha = deltaX / (threshold * alarmTimeTextView.getWidth());
                                alarmTimeTextView.setAlpha(Math.max(0.f, 1.f - alpha));
                            }
                            if (deltaX > max_move_seen) {
                                max_move_seen = deltaX;
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(longPress);
                        Log.d(TAG, "UP:" + x);
                        alarmTimeTextView.setAlpha(1.f);
                        alarmTimeTextView.setPadding(0, 0, 0, 0);
                        if (
                                isLongPressed
                                        && (rawX - startRawX) > threshold * alarmTimeTextView.getWidth()
                        ) {
                            //skip next alarm
                            if (currentlyActiveAlarm != null) {
                                SqliteIntentService.skipAlarm(getContext(), currentlyActiveAlarm);
                            }
                        } else if (
                                !isLongPressed
                                        && !hasMovedBeyondSlop
                                        && now - timestampDown < 500
                        ) {
                            // treat as click
                            SetAlarmClockActivity.start(getContext());
                        }
                        isLongPressed = false;
                        hasMovedBeyondSlop = false;
                        hasUserInteraction = false;
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPress);
                        Log.d(TAG, "CANCEL:" + x);
                        alarmTimeTextView.setAlpha(1.f);
                        alarmTimeTextView.setPadding(0, 0, 0, 0);
                        isLongPressed = false;
                        hasMovedBeyondSlop = false;
                        hasUserInteraction = false;
                        break;
                }
                return false;
            }
        });
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.CENTER_VERTICAL);
        lp.addRule(RelativeLayout.CENTER_IN_PARENT);

        addView(alarmClockView, layoutAlarmClockView);
        addView(alarmTimeTextView, lp);

        alarmClockView.setOnAlarmChangedListener(alarmString -> {
            Log.i(TAG, "onAlarmChanged() alarmString: " + alarmString);
            alarmTimeTextView.setText(alarmString);
            alarmTimeTextView.setVisibility((alarmString.isEmpty() || alarmClockView.isUserChangesAlarmTime()) ? GONE : VISIBLE);
            alarmTimeTextView.setSelected(true);
            updateLabel();
            alarmTimeTextView.invalidate();
        });
    }

    private final java.util.function.Consumer<Object> eventListener = event -> {
        if (event instanceof OnAlarmSet || event instanceof OnAlarmDeleted) {
            post(() -> {
                if (event instanceof OnAlarmSet) {
                    currentlyActiveAlarm = ((OnAlarmSet) event).entry;
                } else {
                    currentlyActiveAlarm = null;
                }
                if (alarmClockView != null) {
                    alarmClockView.updateTime(currentlyActiveAlarm);
                }
            });
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        AppEventBus.addListener(eventListener);
        SqliteIntentService.broadcastAlarm(getContext());
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        AppEventBus.removeListener(eventListener);
        removeCallbacks(updateLabelRunnable);
    }

    public void setLocked(boolean on) {
        alarmClockView.setLocked(on);
        if (alarmSliderView != null) {
            alarmSliderView.setLocked(on);
        }
    }

    public void setCustomColor(int primary, int secondary) {
        customSecondaryColor = secondary;
        initColorFilters();
        alarmClockView.setCustomColor(primary);
        if (alarmSliderView != null) {
            alarmSliderView.setCustomColor(primary, secondary);
        }
        ColorStateList colorStateList = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_pressed},
                        new int[]{} // default
                },
                new int[]{primary, secondary}
        );

        alarmTimeTextView.setTextColor(colorStateList);
        invalidate();
    }

    private void initColorFilters() {
        ColorFilter customColorFilterImage = new PorterDuffColorFilter(
                customSecondaryColor, PorterDuff.Mode.SRC_ATOP);

        if (alarmTimeTextView != null) {
            Drawable icon = ContextCompat.getDrawable(getContext(), R.drawable.ic_alarm_clock);
            if (icon != null) {
                Drawable mutatedIcon = icon.mutate();
                mutatedIcon.setColorFilter(customColorFilterImage);
                alarmTimeTextView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        mutatedIcon, null, null, null);
            }
            alarmTimeTextView.setCompoundDrawablePadding(Utility.dpToPx(getContext(), 20.f));
        }
    }

    public boolean isInteractive() {
        return hasUserInteraction || alarmClockView.isInteractive()
                || (alarmSliderView != null && alarmSliderView.isSliding());
    }

    @Override
    public void setClickable(boolean clickable) {
        super.setClickable(clickable);
        alarmTimeTextView.setClickable(clickable);
        alarmClockView.setClickable(clickable);
    }

    public void activateAlarmUI() {
        updateLabel();
        alarmClockView.activateAlarmUI();
    }

    /**
     * Connects the slider that stops or snoozes a ringing alarm. The slider triggers the same
     * actions as before in {@link AlarmClockView}.
     */
    public void setAlarmSliderView(@Nullable AlarmSliderView sliderView) {
        if (alarmSliderView != null) {
            alarmSliderView.setOnSlideListener(null);
            alarmSliderView.removeOnLayoutChangeListener(sliderLayoutListener);
        }
        alarmSliderView = sliderView;
        if (sliderView != null) {
            sliderView.addOnLayoutChangeListener(sliderLayoutListener);
            sliderView.setOnSlideListener(new AlarmSliderView.OnSlideListener() {
                @Override
                public void onSlideStop() {
                    alarmClockView.onSliderStop();
                }

                @Override
                public void onSlideSnooze() {
                    alarmClockView.onSliderSnooze();
                }

                @Override
                public void onOrientationChanged() {
                    // a vertical slider without room falls back to the bottom panel
                    updateLabel();
                }
            });
        }
        setUseAlarmStopSlider(useAlarmStopSlider, alarmSliderOrientation);
    }

    public void setUseAlarmStopSlider(boolean enabled) {
        setUseAlarmStopSlider(enabled, alarmSliderOrientation);
    }

    public void setUseAlarmStopSlider(boolean enabled, @NonNull String orientation) {
        useAlarmStopSlider = enabled;
        alarmSliderOrientation = orientation;
        // without slider view fall back to the hot corner, otherwise the alarm can't be stopped
        alarmClockView.setUseAlarmStopSlider(enabled && alarmSliderView != null);
        if (alarmSliderView != null) {
            alarmSliderView.configure(enabled, orientation);
        }
        updateLabel();
    }

    private boolean isHorizontalSliderShown() {
        return AlarmHandlerService.alarmIsRunning() && alarmClockView.useAlarmStopSlider
                && alarmSliderView != null && !alarmSliderView.isVertical();
    }

    private void updateLabel() {
        LayoutParams lp = (LayoutParams) alarmTimeTextView.getLayoutParams();
        if (lp == null) return;

        if (isHorizontalSliderShown()) {
            int w = getWidth();
            if (w == 0) {
                removeCallbacks(updateLabelRunnable);
                post(updateLabelRunnable);
                return;
            }

            int sliderLeft = getSliderLeft(w);

            alarmTimeTextView.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            int textWidth = alarmTimeTextView.getMeasuredWidth();
            int margin = Utility.dpToPx(getContext(), 20);

            if (getPaddingLeft() + textWidth + margin < sliderLeft) {
                alarmTimeTextView.setVisibility(VISIBLE);
                lp.removeRule(RelativeLayout.CENTER_IN_PARENT);
                lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            } else {
                alarmTimeTextView.setVisibility(GONE);
            }
        } else {
            sliderLeftEstimated = false;
            String alarmString = alarmClockView.getAlarmTimeFormatted();
            if (alarmString.isEmpty() || alarmClockView.isUserChangesAlarmTime()) {
                alarmTimeTextView.setVisibility(GONE);
            } else {
                alarmTimeTextView.setVisibility(VISIBLE);
                lp.removeRule(RelativeLayout.ALIGN_PARENT_LEFT);
                lp.addRule(RelativeLayout.CENTER_IN_PARENT);
            }
        }
        alarmTimeTextView.setLayoutParams(lp);
        alarmTimeTextView.requestLayout();
    }

    /**
     * Left edge of the horizontal slider in the coordinates of this view. The slider is placed
     * in another parent, so its real bounds are used once it is laid out. Until then the
     * position is estimated: centered with its maximum length.
     */
    private int getSliderLeft(int width) {
        if (alarmSliderView.getVisibility() == VISIBLE && alarmSliderView.isLaidOut()
                && alarmSliderView.getWidth() > 0) {
            alarmSliderView.getLocationInWindow(sliderLocation);
            getLocationInWindow(ownLocation);
            sliderLeftEstimated = false;
            return sliderLocation[0] - ownLocation[0];
        }
        sliderLeftEstimated = true;
        int maxSliderWidth =
                getResources().getDimensionPixelSize(R.dimen.alarm_slider_max_length);
        return (width - Math.min(width, maxSliderWidth)) / 2;
    }

    public void snooze() {
        alarmClockView.snooze();
    }

    public void cancelAlarm() {
        alarmClockView.cancelAlarm();
    }

    public void setPaddingHorizontal(int paddingHorizontal) {
        alarmClockView.setPaddingHorizontal(paddingHorizontal);
        if (alarmSliderView != null) {
            alarmSliderView.setSideInset(paddingHorizontal);
        }
        alarmTimeTextView.setMaxWidth(getWidth() - 2 * alarmClockView.touch_zone_radius);
    }

    public boolean isPowerNapMode() {
        return alarmClockView != null && alarmClockView.isPowerNapMode();
    }
}
