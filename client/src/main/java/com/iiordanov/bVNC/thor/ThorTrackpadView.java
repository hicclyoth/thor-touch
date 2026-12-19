/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** The touch surface: pointer pad, vertical scroll strip, horizontal scroll strip. */
public final class ThorTrackpadView extends View {
    private static final int NONE = 0;
    private static final int TAP = 1;
    private static final int MOVE = 2;
    private static final int DRAG = 3;
    private static final int MULTI = 4;
    private static final int VSCROLL = 5;
    private static final int HSCROLL = 6;
    private static final long LONG_PRESS_MS = 380L;
    private static final long TAP_MAX_MS = 450L;

    private final ThorTheme theme;
    private final ThorInputController controller;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float slop;
    private final float railSize;

    private float pointerScale = 1.4f;
    private float scrollStepPixels;
    private boolean reverseScroll;
    private boolean haptics = true;
    private boolean showHints = true;

    private int state = NONE;
    private int activePointerId = -1;
    private float lastX, lastY, downX, downY;
    private float lastCentroidX, lastCentroidY, downCentroidX, downCentroidY;
    private long downTime;
    private boolean moved;
    private boolean multiMoved;
    private boolean scrollStartTicked;
    private boolean railAxisDecided;
    private float scrollAccumulatorX, scrollAccumulatorY;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (state == TAP) {
                state = DRAG;
                controller.setMouseButton(ThorInputController.BUTTON_LEFT, true);
                tick(HapticFeedbackConstants.LONG_PRESS);
            }
        }
    };

    public ThorTrackpadView(Context context, ThorTheme theme, ThorInputController controller) {
        super(context);
        this.theme = theme;
        this.controller = controller;
        slop = Math.max(dp(4), ViewConfiguration.get(context).getScaledTouchSlop());
        railSize = dp(72);
        scrollStepPixels = dp(18);
        setFocusable(false);
    }

    public void setPointerScale(float value) { pointerScale = Math.max(0.4f, Math.min(3.5f, value)); }
    public void setReverseScroll(boolean value) { reverseScroll = value; }
    public void setHaptics(boolean value) { haptics = value; }
    public void setShowHints(boolean value) { if (showHints != value) { showHints = value; invalidate(); } }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
    private float sp(float value) { return value * getResources().getDisplayMetrics().scaledDensity; }

    private void tick(int effect) {
        if (haptics) performHapticFeedback(effect == HapticFeedbackConstants.LONG_PRESS
                ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private int zoneAt(float x, float y) {
        if (y >= getHeight() - railSize) return HSCROLL;
        if (x >= getWidth() - railSize) return VSCROLL;
        return 0;
    }

    private float centroidX(MotionEvent event, int skipIndex) {
        float sum = 0; int count = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == skipIndex) continue;
            sum += event.getX(i); count++;
        }
        return count == 0 ? 0 : sum / count;
    }

    private float centroidY(MotionEvent event, int skipIndex) {
        float sum = 0; int count = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == skipIndex) continue;
            sum += event.getY(i); count++;
        }
        return count == 0 ? 0 : sum / count;
    }

    private void addScroll(float dx, float dy) {
        // Natural scrolling: the desktop content follows the finger.
        // scroll() positive = wheel up; scrollHorizontal() positive = wheel right.
        float direction = reverseScroll ? -1f : 1f;
        scrollAccumulatorY += (dy * direction) / scrollStepPixels;
        scrollAccumulatorX += (-dx * direction) / scrollStepPixels;
        int ySteps = (int) scrollAccumulatorY;
        int xSteps = (int) scrollAccumulatorX;
        if (ySteps != 0) {
            controller.scroll(ySteps);
            scrollAccumulatorY -= ySteps;
        }
        if (xSteps != 0) {
            controller.scrollHorizontal(xSteps);
            scrollAccumulatorX -= xSteps;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                activePointerId = event.getPointerId(0);
                downX = lastX = event.getX(0);
                downY = lastY = event.getY(0);
                downTime = SystemClock.uptimeMillis();
                moved = multiMoved = false;
                scrollAccumulatorX = scrollAccumulatorY = 0;
                scrollStartTicked = false;
                railAxisDecided = false;
                handler.removeCallbacks(longPress);
                int zone = zoneAt(lastX, lastY);
                if (zone == VSCROLL) {
                    state = VSCROLL;
                    tick(HapticFeedbackConstants.KEYBOARD_TAP);
                } else if (zone == HSCROLL) {
                    state = HSCROLL;
                    tick(HapticFeedbackConstants.KEYBOARD_TAP);
                } else {
                    state = TAP;
                    handler.postDelayed(longPress, LONG_PRESS_MS);
                }
                invalidate(); // The three text/label states can be read at a glance.
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (state == TAP || state == MOVE) {
                    handler.removeCallbacks(longPress);
                    state = MULTI;
                    multiMoved = false;
                    scrollStartTicked = false;
                    downCentroidX = lastCentroidX = centroidX(event, -1);
                    downCentroidY = lastCentroidY = centroidY(event, -1);
                    scrollAccumulatorX = scrollAccumulatorY = 0;
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (state == TAP || state == MOVE) {
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) return true;
                    float x = event.getX(index), y = event.getY(index);
                    float dx = x - lastX, dy = y - lastY;
                    if (state == TAP && Math.hypot(x - downX, y - downY) > slop) {
                        handler.removeCallbacks(longPress);
                        state = MOVE;
                        moved = true;
                        dx = x - downX;
                        dy = y - downY;
                    }
                    if (state == MOVE) {
                        controller.moveRelative(dx * pointerScale, dy * pointerScale);
                        moved = true;
                    }
                    lastX = x; lastY = y;
                } else if (state == DRAG) {
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) return true;
                    float x = event.getX(index), y = event.getY(index);
                    controller.moveRelative((x - lastX) * pointerScale, (y - lastY) * pointerScale);
                    lastX = x; lastY = y;
                } else if (state == MULTI) {
                    float cx = centroidX(event, -1), cy = centroidY(event, -1);
                    float dx = cx - lastCentroidX, dy = cy - lastCentroidY;
                    if (Math.hypot(cx - downCentroidX, cy - downCentroidY) > slop) {
                        if (!scrollStartTicked) {
                            scrollStartTicked = true;
                            tick(HapticFeedbackConstants.KEYBOARD_TAP);
                        }
                        multiMoved = true;
                        addScroll(dx, dy);
                    }
                    lastCentroidX = cx; lastCentroidY = cy;
                } else if (state == VSCROLL || state == HSCROLL) {
                    int index = event.findPointerIndex(activePointerId);
                    if (index < 0) return true;
                    float x = event.getX(index), y = event.getY(index);
                    if (!railAxisDecided) {
                        float totalX = x - downX, totalY = y - downY;
                        if (Math.hypot(totalX, totalY) <= slop) return true;
                        railAxisDecided = true;
                        boolean alongRail = state == VSCROLL
                                ? Math.abs(totalY) > Math.abs(totalX)
                                : Math.abs(totalX) > Math.abs(totalY);
                        if (!alongRail) {
                            // Touching the rail is not permission to scroll. Moving
                            // sideways away from it must not consume the gesture.
                            state = NONE;
                            return true;
                        }
                        if (state == VSCROLL) addScroll(0, totalY); else addScroll(totalX, 0);
                        lastX = x; lastY = y;
                        return true;
                    }
                    float dx = x - lastX, dy = y - lastY;
                    if (state == VSCROLL) addScroll(0, dy); else addScroll(dx, 0);
                    lastX = x; lastY = y;
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (state == MULTI) {
                    lastCentroidX = centroidX(event, event.getActionIndex());
                    lastCentroidY = centroidY(event, event.getActionIndex());
                } else if (state == VSCROLL || state == HSCROLL) {
                    if (event.getPointerId(event.getActionIndex()) == activePointerId) {
                        state = NONE;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPress);
                if (state == TAP && !moved && SystemClock.uptimeMillis() - downTime <= TAP_MAX_MS) {
                    controller.click(ThorInputController.BUTTON_LEFT);
                    tick(HapticFeedbackConstants.KEYBOARD_TAP);
                } else if (state == DRAG) {
                    controller.setMouseButton(ThorInputController.BUTTON_LEFT, false);
                } else if (state == MULTI && !moved && !multiMoved
                        && SystemClock.uptimeMillis() - downTime <= TAP_MAX_MS) {
                    controller.click(ThorInputController.BUTTON_RIGHT);
                    tick(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                state = NONE;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPress);
                if (state == DRAG) controller.setMouseButton(ThorInputController.BUTTON_LEFT, false);
                state = NONE;
                invalidate();
                return true;
            }
            default:
                return true;
        }
    }

    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(longPress);
        if (state == DRAG) controller.setMouseButton(ThorInputController.BUTTON_LEFT, false);
        state = NONE;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float r = railSize;
        float railTop = h - r;
        float railLeft = w - r;
        canvas.drawColor(theme.bg);

        if (showHints) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(withAlpha(theme.line, 0x33));
            canvas.drawLine(railLeft, 0, railLeft, railTop, paint);
            canvas.drawLine(0, railTop, w, railTop, paint);
            paint.setStyle(Paint.Style.FILL);

            paint.setTypeface(theme.monoMedium(getContext()));
            paint.setTextSize(sp(9));
            paint.setLetterSpacing(0.06f);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(theme.text3);
            canvas.save();
            canvas.rotate(-90, w - r / 2f, railTop / 2f);
            canvas.drawText("SCROLL", w - r / 2f, railTop / 2f + sp(3), paint);
            canvas.restore();
            paint.setLetterSpacing(0);
            drawChevron(canvas, w - r / 2f, dp(24), dp(5), true, theme.text3);
            drawChevron(canvas, w - r / 2f, railTop - dp(24), dp(5), false, theme.text3);
            float hxc = w / 2f;
            canvas.drawText("SCROLL", hxc, railTop + r / 2f + sp(3), paint);
            drawChevron(canvas, hxc - dp(60), railTop + r / 2f, dp(5), true, theme.text3);
            drawChevron(canvas, hxc + dp(60), railTop + r / 2f, dp(5), false, theme.text3);

            drawHint(canvas, railLeft, railTop, h);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(withAlpha(theme.line, 0x0D));
            canvas.drawLine(railLeft, 0, railLeft, railTop, paint);
            canvas.drawLine(0, railTop, w, railTop, paint);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(withAlpha(theme.text3, 0x3D));
            canvas.drawLine(w - r / 2f, railTop / 2f - dp(24), w - r / 2f, railTop / 2f + dp(24), paint);
            canvas.drawLine(w / 2f - dp(24), railTop + r / 2f, w / 2f + dp(24), railTop + r / 2f, paint);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }

    private void drawHint(Canvas canvas, float mainWidth, float mainHeight, int totalHeight) {
        float cx = mainWidth / 2f;
        float cy = mainHeight / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setLetterSpacing(0f);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(theme.sansMedium(getContext()));
        paint.setTextSize(sp(24));
        paint.setColor(theme.text);
        canvas.drawText("Trackpad", cx, cy - dp(23), paint);

        paint.setTypeface(theme.sans(getContext()));
        paint.setTextSize(sp(15));
        paint.setColor(theme.text2);
        canvas.drawText("Drag to move the pointer.", cx, cy + dp(10), paint);

        paint.setTextSize(sp(13));
        paint.setColor(theme.text3);
        canvas.drawText("Tap: left-click  ·  Hold + drag: grab", cx, cy + dp(40), paint);
        canvas.drawText("Two-finger tap: right-click", cx, cy + dp(60), paint);
    }

    private void drawChevron(Canvas canvas, float cx, float cy, float radius, boolean up, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.8f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        path.reset();
        float half = radius * 0.7f;
        path.moveTo(cx - half, cy + (up ? half : -half));
        path.lineTo(cx, cy + (up ? -half : half));
        path.lineTo(cx + half, cy + (up ? half : -half));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
