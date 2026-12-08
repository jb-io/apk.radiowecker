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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.function.Consumer;

import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.events.AppEventBus;
import de.jbio.radiowecker.events.OnAlarmStarted;
import de.jbio.radiowecker.events.OnAlarmStopped;
import de.jbio.radiowecker.services.AlarmHandlerService;
import de.jbio.radiowecker.ui.AlarmSliderGeometry.Action;
import de.jbio.radiowecker.ui.AlarmSliderGeometry.Decorations;
import de.jbio.radiowecker.ui.AlarmSliderGeometry.Orientation;
import de.jbio.radiowecker.ui.AlarmSliderPlacement.Box;

/**
 * Slider to stop (right / up) or snooze (left / down) a ringing alarm. The view lives in
 * the root FrameLayout of the main screen and places itself either on the bottom panel
 * (horizontal) or at the end side of the screen (vertical). The area left for the clock is
 * reported to an {@link OnClockAreaChangeListener}, which moves the clock out of the way.
 * If there is no room for a vertical slider, the horizontal slider is shown instead.
 */
public class AlarmSliderView extends View {
    private static final String TAG = AlarmSliderView.class.getSimpleName();
    private static final long BLINK_INTERVAL_MILLIS = 1000L;
    private static final int HANDLE_ALPHA_ON = 255;
    private static final int HANDLE_ALPHA_OFF = 140;
    private static final int HINT_ALPHA = 150;
    private static final int RING_ALPHA = 140;
    /** Contrast of at least 3:1 against the black track. */
    private static final double HANDLE_MIN_LUMINANCE = 0.1;
    private static final double RING_MIN_LUMINANCE = 0.3;
    /** Labels next to icons shall not be smaller than this fraction of the preferred size. */
    private static final float COMFORTABLE_TEXT_FACTOR = 0.7f;
    /** The moon covers only a small part of its drawable. */
    private static final float SNOOZE_ICON_SCALE = 1.4f;

    public interface OnSlideListener {
        void onSlideStop();

        void onSlideSnooze();

        /** The slider switched between horizontal and vertical. */
        default void onOrientationChanged() {
        }
    }

    public interface OnClockAreaChangeListener {
        /**
         * @param area area the clock may use, relative to the content area, or null if the
         *             clock may use the whole content area
         */
        void onClockAreaChanged(@Nullable Box area);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final int[] parentLocation = new int[2];
    private final int[] anchorLocation = new int[2];
    private final AlarmSliderPlacement.Dimensions dimensions;
    private final AlarmSliderPlacement.Dimensions verticalDimensions;
    private final int bandHeight;
    /** The vertical track is wider than its handle to fit upright labels. */
    private final float verticalHandleRadius;
    private final float preferredTextSize;
    private final float minTextSize;
    private final float strokeWidth;
    private final int trackColor;
    private final int outlineColor;
    private final Drawable stopIcon;
    private final Drawable snoozeIcon;
    private final String stopLabel;
    private final String snoozeLabel;

    /** Orientation chosen in the settings. */
    private Orientation preferredOrientation = Orientation.HORIZONTAL;
    /** Geometry of the orientation actually shown. */
    private AlarmSliderGeometry geometry = new AlarmSliderGeometry(Orientation.HORIZONTAL);
    private Decorations decorations = geometry.layoutDecorations(0.f, 0.f, 0.f, 0.f);
    private OnSlideListener listener;
    private OnClockAreaChangeListener clockAreaListener;
    @Nullable
    private Box clockArea = null;
    /** Last vertical layout, kept to avoid jumping between its variants. */
    @Nullable
    private AlarmSliderPlacement.VerticalLayout verticalLayout = null;
    private View bottomPanel;
    private View contentArea;
    private View clockView;
    private int sideInset = 0;
    private int accentColor;
    private int textColor;
    private int handleColor;
    private int ringColor;
    private float stopLabelWidth;
    private float snoozeLabelWidth;
    private float textBaselineOffset;
    private boolean useSlider = false;
    private boolean locked = false;
    private boolean alarmRunning = false;
    private boolean sliding = false;
    private boolean blinkOn = false;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downAxis = 0.f;
    private float handlePosition = 0.f;

    private final Runnable blink = new Runnable() {
        @Override
        public void run() {
            handler.removeCallbacks(this);
            if (getVisibility() != VISIBLE) {
                blinkOn = false;
                return;
            }
            if (!isAlarmActive()) {
                // e.g. the alarm service ended without an OnAlarmStopped event
                alarmRunning = false;
                updateVisibility();
                return;
            }
            blinkOn = !blinkOn;
            invalidate();
            handler.postDelayed(this, BLINK_INTERVAL_MILLIS);
        }
    };

    private final Runnable updatePlacement = this::updatePlacement;

    private final OnLayoutChangeListener anchorLayoutListener =
            (v, l, t, r, b, oldL, oldT, oldR, oldB) -> schedulePlacement();

    private final Consumer<Object> eventListener = event -> {
        if (event instanceof OnAlarmStarted) {
            alarmRunning = true;
            updateVisibility();
        } else if (event instanceof OnAlarmStopped) {
            alarmRunning = false;
            updateVisibility();
        }
    };

    public AlarmSliderView(Context context) {
        this(context, null);
    }

    public AlarmSliderView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        Resources res = context.getResources();
        dimensions = loadDimensions(res, R.dimen.alarm_slider_thickness);
        verticalDimensions = loadDimensions(res, R.dimen.alarm_slider_vertical_thickness);
        bandHeight = res.getDimensionPixelSize(R.dimen.alarm_slider_band_height);
        verticalHandleRadius =
                res.getDimension(R.dimen.alarm_slider_vertical_handle_size) / 2.f;
        preferredTextSize = res.getDimension(R.dimen.alarm_slider_label_text_size);
        minTextSize = res.getDimension(R.dimen.alarm_slider_label_min_text_size);
        strokeWidth = res.getDisplayMetrics().density * 2.f;
        trackColor = ContextCompat.getColor(context, R.color.alarm_slider_track);
        outlineColor = ContextCompat.getColor(context, R.color.alarm_slider_outline);
        stopLabel = context.getString(R.string.action_stop);
        snoozeLabel = context.getString(R.string.action_snooze);
        stopIcon = loadIcon(context, R.drawable.ic_no_audio);
        snoozeIcon = loadIcon(context, R.drawable.ic_moon);
        applyColors(ContextCompat.getColor(context, R.color.material_blue),
                ContextCompat.getColor(context, R.color.light_grey));

        setVisibility(GONE);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(context.getString(R.string.alarmSliderDescriptionHorizontal));
        ViewCompat.addAccessibilityAction(this, stopLabel, (view, arguments) -> {
            dispatchAction(Action.STOP);
            return true;
        });
        ViewCompat.addAccessibilityAction(this, snoozeLabel, (view, arguments) -> {
            dispatchAction(Action.SNOOZE);
            return true;
        });
    }

    private static AlarmSliderPlacement.Dimensions loadDimensions(Resources res,
                                                                  int thicknessResId) {
        return new AlarmSliderPlacement.Dimensions(
                res.getDimensionPixelSize(thicknessResId),
                res.getDimensionPixelSize(R.dimen.alarm_slider_min_length),
                res.getDimensionPixelSize(R.dimen.alarm_slider_max_length),
                res.getDimensionPixelSize(R.dimen.alarm_slider_margin),
                res.getDimensionPixelSize(R.dimen.alarm_slider_bottom_gap),
                res.getDimensionPixelSize(R.dimen.alarm_slider_min_clock_size)
        );
    }

    @Nullable
    private static Drawable loadIcon(Context context, int resId) {
        Drawable drawable = ContextCompat.getDrawable(context, resId);
        return (drawable == null) ? null : DrawableCompat.wrap(drawable.mutate());
    }

    public void setOnSlideListener(@Nullable OnSlideListener listener) {
        this.listener = listener;
    }

    public void setOnClockAreaChangeListener(@Nullable OnClockAreaChangeListener listener) {
        this.clockAreaListener = listener;
    }

    /**
     * Views used to position the slider: the bottom panel (horizontal slider), the area
     * between top and bottom panel (the clock area is relative to it) and the clock, whose
     * unscaled size decides how the clock is moved out of the way of a vertical slider.
     */
    public void setAnchorViews(@Nullable View bottomPanel, @Nullable View contentArea,
                               @Nullable View clockView) {
        unregisterAnchorListeners();
        this.bottomPanel = bottomPanel;
        this.contentArea = contentArea;
        this.clockView = clockView;
        if (isAttachedToWindow()) {
            registerAnchorListeners();
        }
        schedulePlacement();
    }

    public void configure(boolean useSlider, @Nullable String orientation) {
        Orientation newOrientation = Settings.ALARM_SLIDER_ORIENTATION_VERTICAL.equals(orientation)
                ? Orientation.VERTICAL : Orientation.HORIZONTAL;
        if (newOrientation != preferredOrientation) {
            preferredOrientation = newOrientation;
            // the vertical slider may fall back to horizontal, see updatePlacement()
            setShownOrientation(newOrientation);
            schedulePlacement();
        }
        this.useSlider = useSlider;
        // called on every UI setup (e.g. onResume): re-sync with the alarm state
        alarmRunning = isAlarmActive();
        updateVisibility();
    }

    /**
     * True while an alarm rings or is about to ring. The sticky start event is posted before
     * the alarm services start and removed when the alarm is stopped or snoozed.
     */
    private static boolean isAlarmActive() {
        return AlarmHandlerService.alarmIsRunning()
                || AppEventBus.getStickyEvent(OnAlarmStarted.class) != null;
    }

    /** True if the slider is currently shown vertically. */
    public boolean isVertical() {
        return geometry.getOrientation() == Orientation.VERTICAL;
    }

    public boolean isSliding() {
        return sliding;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
        if (locked) {
            resetSlider();
        }
    }

    public void setSideInset(int sideInset) {
        if (this.sideInset == sideInset) return;
        this.sideInset = sideInset;
        schedulePlacement();
    }

    public void setCustomColor(int accentColor, int textColor) {
        if (this.accentColor == accentColor && this.textColor == textColor) return;
        applyColors(accentColor, textColor);
        invalidate();
    }

    private void applyColors(int accentColor, int textColor) {
        this.accentColor = accentColor;
        this.textColor = textColor;
        // e.g. the dark blue default night color is hardly visible on the black track
        handleColor = AlarmSliderColors.ensureMinLuminance(accentColor, HANDLE_MIN_LUMINANCE);
        ringColor = AlarmSliderColors.withAlpha(
                AlarmSliderColors.ensureMinLuminance(textColor, RING_MIN_LUMINANCE), RING_ALPHA
        );
        if (stopIcon != null) {
            DrawableCompat.setTint(stopIcon, textColor);
        }
        if (snoozeIcon != null) {
            DrawableCompat.setTint(snoozeIcon, textColor);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        AppEventBus.addListener(eventListener);
        registerAnchorListeners();
        alarmRunning = isAlarmActive();
        updateVisibility();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        AppEventBus.removeListener(eventListener);
        unregisterAnchorListeners();
        handler.removeCallbacks(blink);
        setClockArea(null);
        removeCallbacks(updatePlacement);
        resetSlider();
    }

    private void registerAnchorListeners() {
        if (bottomPanel != null) {
            bottomPanel.addOnLayoutChangeListener(anchorLayoutListener);
        }
        if (contentArea != null) {
            contentArea.addOnLayoutChangeListener(anchorLayoutListener);
        }
        if (clockView != null) {
            clockView.addOnLayoutChangeListener(anchorLayoutListener);
        }
    }

    private void unregisterAnchorListeners() {
        if (bottomPanel != null) {
            bottomPanel.removeOnLayoutChangeListener(anchorLayoutListener);
        }
        if (contentArea != null) {
            contentArea.removeOnLayoutChangeListener(anchorLayoutListener);
        }
        if (clockView != null) {
            clockView.removeOnLayoutChangeListener(anchorLayoutListener);
        }
    }

    private void updateVisibility() {
        boolean show = useSlider && alarmRunning;
        int visibility = show ? VISIBLE : GONE;
        if (getVisibility() != visibility) {
            Log.d(TAG, "visible: " + show);
            setVisibility(visibility);
        }
        handler.removeCallbacks(blink);
        if (show) {
            handler.postDelayed(blink, BLINK_INTERVAL_MILLIS);
            schedulePlacement();
        } else {
            removeCallbacks(updatePlacement);
            blinkOn = false;
            resetSlider();
            setClockArea(null);
        }
    }

    private void schedulePlacement() {
        removeCallbacks(updatePlacement);
        if (getVisibility() == VISIBLE) {
            // never change layout params during a layout pass
            post(updatePlacement);
        }
    }

    private void updatePlacement() {
        // moving the view under the finger would corrupt the gesture, place it after release
        if (sliding) return;
        View parent = (View) getParent();
        if (parent == null || bottomPanel == null || contentArea == null) return;
        if (!(getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        parent.getLocationInWindow(parentLocation);
        Box content = boxRelativeToParent(contentArea);
        Box safe = safeBox();

        Box box = null;
        Box area = null;
        if (preferredOrientation == Orientation.VERTICAL) {
            AlarmSliderPlacement.VerticalLayout layout = AlarmSliderPlacement.vertical(
                    content, safe, sideInset, getRootView().getHeight(),
                    clockSize(true), clockSize(false), verticalLayout, verticalDimensions
            );
            verticalLayout = layout;
            if (layout != null) {
                box = layout.slider;
                area = layout.clockArea;
            }
        }
        if (box == null) {
            bottomPanel.getLocationInWindow(anchorLocation);
            int bandTop = anchorLocation[1] - parentLocation[1];
            int band = Math.min(bottomPanel.getHeight(), bandHeight);
            box = AlarmSliderPlacement.horizontal(
                    parent.getWidth(), bandTop, band, safe.bottom, sideInset, dimensions
            );
            area = AlarmSliderPlacement.clockAreaAbove(content, box, dimensions.margin);
            setShownOrientation(Orientation.HORIZONTAL);
        } else {
            setShownOrientation(Orientation.VERTICAL);
        }
        applyBox(box);
        setClockArea(relativeTo(area, content));
    }

    /** Notifies the listener; a set area is passed again so the clock is re-checked. */
    private void setClockArea(@Nullable Box area) {
        if (area == null) {
            verticalLayout = null;
        }
        if (area == null && clockArea == null) return;
        clockArea = area;
        if (clockAreaListener != null) {
            clockAreaListener.onClockAreaChanged(area);
        }
    }

    @Nullable
    private static Box relativeTo(@Nullable Box box, @NonNull Box origin) {
        if (box == null) return null;
        return new Box(box.left - origin.left, box.top - origin.top,
                box.right - origin.left, box.bottom - origin.top);
    }

    /** Window without system bars, mandatory gesture areas and cutouts, parent coordinates. */
    private Box safeBox() {
        View root = getRootView();
        int left = -parentLocation[0];
        int top = -parentLocation[1];
        int right = left + root.getWidth();
        int bottom = top + root.getHeight();
        WindowInsetsCompat windowInsets = ViewCompat.getRootWindowInsets(this);
        if (windowInsets == null) return new Box(left, top, right, bottom);
        Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout()
                | WindowInsetsCompat.Type.mandatorySystemGestures());
        return new Box(left + insets.left, top + insets.top,
                right - insets.right, bottom - insets.bottom);
    }

    /** Unscaled width or height of the clock, 0 if unknown. */
    private int clockSize(boolean width) {
        if (clockView == null || clockView.getVisibility() == GONE) return 0;
        return width ? clockView.getWidth() : clockView.getHeight();
    }

    private void setShownOrientation(@NonNull Orientation orientation) {
        if (orientation == geometry.getOrientation()) return;
        Log.d(TAG, "orientation: " + orientation);
        geometry = new AlarmSliderGeometry(orientation);
        if (orientation == Orientation.VERTICAL) {
            geometry.setMaxHandleRadius(verticalHandleRadius);
        }
        geometry.setSize(getWidth(), getHeight());
        resetSlider();
        updateDecorations();
        setContentDescription(getContext().getString(
                orientation == Orientation.VERTICAL
                        ? R.string.alarmSliderDescriptionVertical
                        : R.string.alarmSliderDescriptionHorizontal
        ));
        if (listener != null) {
            listener.onOrientationChanged();
        }
    }

    private Box boxRelativeToParent(@NonNull View view) {
        view.getLocationInWindow(anchorLocation);
        int left = anchorLocation[0] - parentLocation[0];
        int top = anchorLocation[1] - parentLocation[1];
        return new Box(left, top, left + view.getWidth(), top + view.getHeight());
    }

    // the box is in absolute (left based) coordinates, also in RTL layouts
    @SuppressLint("RtlHardcoded")
    private void applyBox(@NonNull Box box) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp.width == box.width() && lp.height == box.height()
                && lp.leftMargin == box.left && lp.topMargin == box.top
                && lp.gravity == (Gravity.TOP | Gravity.LEFT)) {
            return;
        }
        lp.width = box.width();
        lp.height = box.height();
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.setMargins(box.left, box.top, 0, 0);
        setLayoutParams(lp);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        geometry.setSize(w, h);
        resetSlider();
        updateDecorations();
    }

    /** Decides which hints, icons and labels fit and precomputes their size and bounds. */
    private void updateDecorations() {
        float thickness = geometry.getThickness();
        paint.setTextSize(preferredTextSize);
        float stopWidth = paint.measureText(stopLabel);
        float snoozeWidth = paint.measureText(snoozeLabel);
        float widthPerSize = Math.max(stopWidth, snoozeWidth) / preferredTextSize;
        float heightPerSize = (paint.descent() - paint.ascent()) / preferredTextSize;
        float comfortableSize = preferredTextSize * COMFORTABLE_TEXT_FACTOR;
        decorations = geometry.layoutUprightDecorations(stopWidth / preferredTextSize,
                snoozeWidth / preferredTextSize, heightPerSize, preferredTextSize,
                comfortableSize, minTextSize);
        if (decorations == null) {
            float maxTextSize = Math.min(preferredTextSize, thickness / 3.2f);
            decorations = geometry.layoutDecorations(widthPerSize, maxTextSize,
                    comfortableSize, minTextSize);
        }

        float textSize = decorations.textSize;
        stopLabelWidth = stopWidth * textSize / preferredTextSize;
        snoozeLabelWidth = snoozeWidth * textSize / preferredTextSize;
        if (textSize > 0.f) {
            paint.setTextSize(textSize);
            textBaselineOffset = -(paint.descent() + paint.ascent()) / 2.f;
        }
        float iconSize = geometry.getIconSize();
        setIconBounds(stopIcon, geometry.getStopEndPosition(decorations.stopIconOffset),
                iconSize);
        setIconBounds(snoozeIcon, geometry.getSnoozeEndPosition(decorations.snoozeIconOffset),
                iconSize * SNOOZE_ICON_SCALE);
    }

    private void setIconBounds(@Nullable Drawable icon, float axis, float size) {
        if (icon == null) return;
        float cross = geometry.getThickness() / 2.f;
        float x = geometry.isHorizontal() ? axis : cross;
        float y = geometry.isHorizontal() ? cross : axis;
        int left = Math.round(x - size / 2.f);
        int top = Math.round(y - size / 2.f);
        int px = Math.round(size);
        icon.setBounds(left, top, left + px, top + px);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (locked || getVisibility() != VISIBLE) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return startSlide(e);
            case MotionEvent.ACTION_MOVE:
                return moveSlide(e);
            case MotionEvent.ACTION_UP:
                if (!sliding) return false;
                if (finishSlide(e) == Action.NONE) {
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                // the finger holding the handle was lifted while others remain: abort
                if (sliding && e.getPointerId(e.getActionIndex()) == activePointerId) {
                    resetSlider();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                // the gesture was taken away (e.g. by the system): never trigger an action
                if (!sliding) return false;
                resetSlider();
                return true;
            default:
                // additional pointers are ignored
                return sliding;
        }
    }

    private boolean startSlide(MotionEvent e) {
        if (!AlarmHandlerService.alarmIsRunning()
                || !geometry.isOnHandle(e.getX(), e.getY())) {
            return false;
        }
        sliding = true;
        activePointerId = e.getPointerId(0);
        downAxis = geometry.toAxis(e.getX(), e.getY());
        handlePosition = geometry.getRestPosition();
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        invalidate();
        return true;
    }

    private boolean moveSlide(MotionEvent e) {
        if (!sliding) return false;
        int index = e.findPointerIndex(activePointerId);
        if (index < 0) return true;
        handlePosition = geometry.positionForDrag(
                downAxis, geometry.toAxis(e.getX(index), e.getY(index))
        );
        invalidate();
        return true;
    }

    /** Ends the slide and performs the selected action. */
    @NonNull
    private Action finishSlide(MotionEvent e) {
        int index = e.findPointerIndex(activePointerId);
        if (index < 0) {
            resetSlider();
            return Action.NONE;
        }
        handlePosition = geometry.positionForDrag(
                downAxis, geometry.toAxis(e.getX(index), e.getY(index))
        );
        Action action = geometry.resolve(handlePosition);
        resetSlider();
        if (action != Action.NONE) {
            dispatchAction(action);
        }
        return action;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void resetSlider() {
        boolean wasSliding = sliding;
        sliding = false;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        handlePosition = geometry.getRestPosition();
        invalidate();
        if (wasSliding) {
            // placement was skipped while sliding
            schedulePlacement();
        }
    }

    private void dispatchAction(Action action) {
        Log.i(TAG, "slider action: " + action);
        if (listener == null) return;
        if (action == Action.STOP) {
            listener.onSlideStop();
        } else if (action == Action.SNOOZE) {
            listener.onSlideSnooze();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (geometry.getLength() <= 0.f || geometry.getThickness() <= 0.f) return;
        drawTrack(canvas);
        drawIcons(canvas);
        drawLabels(canvas);
        drawDirectionHints(canvas);
        drawHandle(canvas);
    }

    private void drawTrack(Canvas canvas) {
        float half = strokeWidth / 2.f;
        trackRect.set(half, half, getWidth() - half, getHeight() - half);
        float radius = geometry.getThickness() / 2.f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(trackColor);
        canvas.drawRoundRect(trackRect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setColor(outlineColor);
        canvas.drawRoundRect(trackRect, radius, radius, paint);
    }

    private void drawIcons(Canvas canvas) {
        if (!decorations.showIcons) return;
        if (stopIcon != null) {
            stopIcon.draw(canvas);
        }
        if (snoozeIcon != null) {
            snoozeIcon.draw(canvas);
        }
    }

    /**
     * Labels are drawn along the track, rotated in the vertical slider, unless the vertical
     * slider has room for upright labels.
     */
    private void drawLabels(Canvas canvas) {
        if (decorations.textSize <= 0.f) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(textColor);
        paint.setTextSize(decorations.textSize);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setShadowLayer(8f, 2f, 2f, Color.BLACK);
        if (decorations.upright) {
            drawLabel(canvas, stopLabel,
                    geometry.getStopEndPosition(decorations.stopLabelOffset));
            drawLabel(canvas, snoozeLabel,
                    geometry.getSnoozeEndPosition(decorations.snoozeLabelOffset));
        } else {
            float offset = geometry.getLabelOffset(decorations.showIcons);
            drawLabel(canvas, stopLabel,
                    geometry.getStopEndPosition(offset + stopLabelWidth / 2.f));
            drawLabel(canvas, snoozeLabel,
                    geometry.getSnoozeEndPosition(offset + snoozeLabelWidth / 2.f));
        }
        paint.clearShadowLayer();
    }

    private void drawLabel(Canvas canvas, String label, float axis) {
        float cross = geometry.getThickness() / 2.f;
        if (geometry.isHorizontal()) {
            canvas.drawText(label, axis, cross + textBaselineOffset, paint);
            return;
        }
        if (decorations.upright) {
            canvas.drawText(label, cross, axis + textBaselineOffset, paint);
            return;
        }
        canvas.save();
        canvas.rotate(-90.f, cross, axis);
        canvas.drawText(label, cross, axis + textBaselineOffset, paint);
        canvas.restore();
    }

    /** Chevrons next to the resting handle pointing to the stop and snooze ends. */
    private void drawDirectionHints(Canvas canvas) {
        if (decorations.hintCount <= 0) return;
        float thickness = geometry.getThickness();
        float rest = geometry.getRestPosition();
        float size = geometry.getHintSize();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth * 1.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(textColor);
        paint.setAlpha(HINT_ALPHA);
        float cross = thickness / 2.f;
        for (int i = 0; i < decorations.hintCount; i++) {
            float offset = geometry.getHintOffset(i);
            drawChevron(canvas, rest + offset, cross, size, 1.f);
            drawChevron(canvas, rest - offset, cross, size, -1.f);
        }
        paint.setAlpha(255);
    }

    /** Draws a chevron whose tip points along the axis in direction {@code sign}. */
    private void drawChevron(Canvas canvas, float axis, float cross, float size, float sign) {
        float tip = axis + sign * size / 2.f;
        float back = axis - sign * size / 2.f;
        if (geometry.isHorizontal()) {
            canvas.drawLine(back, cross - size, tip, cross, paint);
            canvas.drawLine(back, cross + size, tip, cross, paint);
        } else {
            canvas.drawLine(cross - size, back, cross, tip, paint);
            canvas.drawLine(cross + size, back, cross, tip, paint);
        }
    }

    private void drawHandle(Canvas canvas) {
        float axis = sliding ? handlePosition : geometry.getRestPosition();
        float cross = geometry.getThickness() / 2.f;
        float x = geometry.isHorizontal() ? axis : cross;
        float y = geometry.isHorizontal() ? cross : axis;
        float radius = geometry.getHandleRadius();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(handleColor);
        paint.setAlpha(blinkOn || sliding ? HANDLE_ALPHA_ON : HANDLE_ALPHA_OFF);
        canvas.drawCircle(x, y, radius, paint);
        // a subtle ring keeps dark handles visible, a white one shows that releasing now
        // triggers the action
        boolean armed = sliding && geometry.resolve(handlePosition) != Action.NONE;
        float ringWidth = armed ? strokeWidth * 1.5f : strokeWidth * 0.75f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ringWidth);
        paint.setColor(armed ? Color.WHITE : ringColor);
        canvas.drawCircle(x, y, radius - ringWidth / 2.f, paint);
        paint.setAlpha(255);
    }
}
