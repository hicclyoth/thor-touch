/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.undatech.remoteClientUi.R;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A touch-only keyboard, pointer pad, and settings panel on the lower Thor display. */
public final class ThorInputDeck implements AutoCloseable {
    public interface Actions {
        void disconnect();
        float zoomIn();
        float zoomOut();
        float zoomFit();
        int zoomPercent();
    }

    private interface IntChoice { void onChoice(int index); }

    private static final String PREF_PLACEMENT = "placement";
    private static final String PREF_POINTER = "pointer_speed";
    private static final String PREF_REVERSE = "reverse_scroll";
    private static final String PREF_HAPTIC = "haptic";
    private static final int KEY_NORMAL = 0;
    private static final int KEY_FN = 1;
    private static final int KEY_ENTER = 2;
    private static final int KEY_SPACE = 3;

    private final Activity activity;
    private final ThorInputController controller;
    private final Actions actions;
    private final DisplayManager displayManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final Set<Integer> lockedModifiers = new HashSet<>();
    private final Map<Integer, Long> lastModifierTap = new HashMap<>();
    private final Map<Integer, TextView> modifierViews = new LinkedHashMap<>();

    private Presentation presentation;
    private boolean listening;
    private boolean closed;
    private int attachedDisplayId = -1;
    private ThorTheme theme;
    private ThorTrackpadView trackpadView;
    private TextView zoomValue;
    private TextView pointerSpeedView;
    private TextView endButton;
    private boolean keyboardMode;
    private boolean settingsOpen;
    private String page = "letters";
    private boolean hintsStarted;
    private boolean hintExpired;
    private long hintDeadline;
    private int repeatCode;
    private TextView repeatView;
    private long confirmEndUntil;

    public ThorInputDeck(Activity activity, ThorInputController controller, Actions actions) {
        this.activity = activity;
        this.controller = controller;
        this.actions = actions;
        this.prefs = activity.getSharedPreferences(ThorTheme.PREFS, Context.MODE_PRIVATE);
        this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
    }

    /** Returns false when Android does not expose a usable second display. */
    public boolean show() {
        if (closed) return false;
        if (presentation != null && presentation.isShowing()) return true;
        if (displayManager == null) return false;
        if (!hintsStarted) {
            hintsStarted = true;
            hintDeadline = SystemClock.uptimeMillis() + 5000L;
            handler.postDelayed(expireHints, 5000L);
        }
        if (!listening) {
            displayManager.registerDisplayListener(displayListener, handler);
            listening = true;
        }
        int owner = activity.getWindowManager().getDefaultDisplay().getDisplayId();
        List<Display> candidates = new ArrayList<>();
        for (Display display : displayManager.getDisplays()) {
            if (display.getDisplayId() != owner && display.isValid() && display.getState() != Display.STATE_OFF) {
                candidates.add(display);
            }
        }
        // Favor a built-in panel and then the smaller screen, rather than a connected TV.
        candidates.sort(Comparator.comparingInt(ThorInputDeck::displayRank).thenComparingLong(ThorInputDeck::displayArea));
        for (Display display : candidates) {
            Presentation next = new Presentation(activity, display) {
                @Override public boolean dispatchKeyEvent(KeyEvent event) {
                    return controller.handleKeyEvent(event) || super.dispatchKeyEvent(event);
                }

                @Override protected void onCreate(Bundle state) {
                    super.onCreate(state);
                    Window window = getWindow();
                    if (window != null) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
                        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                    }
                    setContentView(buildRoot(getContext()));
                }
            };
            next.setOnDismissListener(dialog -> {
                if (presentation == dialog) {
                    presentation = null;
                    attachedDisplayId = -1;
                    controller.releaseAll();
                    lockedModifiers.clear();
                    handler.removeCallbacks(restoreDeck);
                    handler.postDelayed(restoreDeck, 200);
                }
            });
            try {
                if (next.getWindow() != null) next.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                next.show();
                if (next.getWindow() != null) next.getWindow().setLayout(-1, -1);
                presentation = next;
                attachedDisplayId = display.getDisplayId();
                return true;
            } catch (WindowManager.InvalidDisplayException | SecurityException exception) {
                next.dismiss();
            }
        }
        return false;
    }

    private static int displayRank(Display display) {
        String name = display.getName().toLowerCase(Locale.ROOT);
        return display.getDisplayId() == Display.DEFAULT_DISPLAY || name.contains("built-in")
                || name.contains("internal") || name.contains("thor") ? 0 : 1;
    }

    private static long displayArea(Display display) {
        Point size = new Point();
        display.getRealSize(size);
        return (long) size.x * size.y;
    }

    public int getDisplayId() { return attachedDisplayId; }

    private final Runnable expireHints = new Runnable() {
        @Override public void run() {
            hintExpired = true;
            if (trackpadView != null) trackpadView.setShowHints(false);
        }
    };

    private final Runnable restoreDeck = new Runnable() {
        @Override public void run() {
            if (!closed && controller.isActive() && !activity.isFinishing() && !activity.isDestroyed()) show();
        }
    };

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) {
            if (presentation == null && !closed && controller.isActive()) show();
        }
        @Override public void onDisplayRemoved(int id) {
            if (id == attachedDisplayId) dismissPresentation();
        }
        @Override public void onDisplayChanged(int id) {
            if (id != attachedDisplayId) return;
            if (displayManager.getDisplay(id) == null) {
                dismissPresentation();
            } else if (presentation != null) {
                // A resolution or rotation change can leave a Presentation with stale metrics.
                presentation.setContentView(buildRoot(presentation.getContext()));
            }
        }
    };

    /** The owner may add this as an explicit fallback drawer when only one display exists. */
    public View getViewForSingleScreen() { return buildRoot(activity); }

    private void dismissPresentation() {
        Presentation old = presentation;
        presentation = null;
        attachedDisplayId = -1;
        if (old != null) old.dismiss();
        controller.releaseAll();
        lockedModifiers.clear();
        lastModifierTap.clear();
    }

    public void dismiss() {
        handler.removeCallbacks(restoreDeck);
        dismissPresentation();
        if (listening && displayManager != null) displayManager.unregisterDisplayListener(displayListener);
        listening = false;
    }

    @Override public void close() {
        closed = true;
        handler.removeCallbacks(expireHints);
        handler.removeCallbacks(repeatRunnable);
        handler.removeCallbacks(endConfirmReset);
        handler.removeCallbacks(releaseReset);
        dismiss();
    }

    private final Runnable repeatRunnable = new Runnable() {
        @Override public void run() {
            if (repeatCode == 0 || !controller.isKeyPressed(repeatCode)) {
                repeatCode = 0;
                repeatView = null;
                return;
            }
            controller.keyUp(repeatCode);
            controller.keyDown(repeatCode);
            handler.postDelayed(this, 55L);
        }
    };

    private void cancelRepeat() {
        handler.removeCallbacks(repeatRunnable);
        repeatCode = 0;
        repeatView = null;
    }

    private final Runnable endConfirmReset = new Runnable() {
        @Override public void run() {
            confirmEndUntil = 0;
            if (endButton != null) endButton.setText("End session");
        }
    };

    private final Runnable releaseReset = new Runnable() {
        @Override public void run() {
            if (pointerSpeedView == null) return;
            TextView release = (TextView) pointerSpeedView.getRootView().findViewWithTag("release");
            if (release != null) release.setText("Release all keys");
        }
    };

    private void rebuildDeck() {
        if (presentation != null) {
            presentation.setContentView(buildRoot(presentation.getContext()));
        } else if (!closed && controller.isActive() && !activity.isFinishing() && !activity.isDestroyed()) {
            handler.removeCallbacks(restoreDeck);
            handler.postDelayed(restoreDeck, 80L);
        }
    }

    private View buildRoot(Context context) {
        theme = ThorTheme.get(context);
        zoomValue = null;
        pointerSpeedView = null;
        endButton = null;
        trackpadView = null;
        modifierViews.clear();
        if (settingsOpen) return buildSettings(context);

        LinearLayout root = ThorUi.column(context);
        root.setBackgroundColor(theme.bg);
        boolean top = topPlacement();
        if (top) {
            root.setOrientation(LinearLayout.VERTICAL);
            root.addView(buildControls(context, true),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(context, 52)));
            View content = buildContent(context);
            root.addView(content, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            root.setOrientation(LinearLayout.HORIZONTAL);
            View content = buildContent(context);
            LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 5f);
            root.addView(content, contentParams);
            LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            root.addView(buildControls(context, false), controlsParams);
        }
        refreshZoomValue();
        return root;
    }

    private boolean topPlacement() {
        String placement = prefs.getString(PREF_PLACEMENT, "auto");
        if ("top".equals(placement)) return true;
        if ("right".equals(placement)) return false;
        return keyboardMode;
    }

    private int placementIndex() {
        String placement = prefs.getString(PREF_PLACEMENT, "auto");
        if ("right".equals(placement)) return 1;
        if ("top".equals(placement)) return 2;
        return 0;
    }

    private float pointerSpeed() { return prefs.getFloat(PREF_POINTER, 1.4f); }
    private boolean reverseScroll() { return prefs.getBoolean(PREF_REVERSE, false); }
    private boolean haptic() { return prefs.getBoolean(PREF_HAPTIC, true); }

    private void haptic(View view) {
        if (haptic() && view != null) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private View buildContent(Context context) {
        if (keyboardMode) {
            View keyboard = buildKeyboard(context);
            refreshModifierVisuals();
            return keyboard;
        }
        trackpadView = new ThorTrackpadView(context, theme, controller);
        trackpadView.setPointerScale(pointerSpeed());
        trackpadView.setReverseScroll(reverseScroll());
        trackpadView.setHaptics(haptic());
        trackpadView.setShowHints(!hintExpired);
        return trackpadView;
    }

    private View buildControls(Context context, boolean top) {
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(top ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        controls.setGravity(top ? Gravity.CENTER_VERTICAL : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        controls.setBackground(ThorUi.outlined(theme.surface, theme.line, ThorUi.dp(context, 1), 0));
        controls.setPadding(ThorUi.dp(context, top ? 8 : 5), ThorUi.dp(context, top ? 0 : 5),
                ThorUi.dp(context, top ? 8 : 5), ThorUi.dp(context, top ? 0 : 6));

        TextView mode = modeButton(context, top);
        controls.addView(mode, top ? wrapParams(ThorUi.dp(context, 40), 0, ThorUi.dp(context, 6))
                : matchWidth(0, ThorUi.dp(context, 58)));
        mode.setOnClickListener(v -> {
            controller.releaseAll();
            lockedModifiers.clear();
            lastModifierTap.clear();
            keyboardMode = !keyboardMode;
            rebuildDeck();
            haptic(v);
        });

        View zoom = buildZoomControl(context, top);
        if (top) {
            controls.addView(zoom, wrapParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, ThorUi.dp(context, 8)));
        } else {
            controls.addView(zoom, matchWidth(0, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        if (top) {
            View spacer = new View(context);
            controls.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        } else {
            View spacer = new View(context);
            controls.addView(spacer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        TextView settings = iconLabelButton(context, R.drawable.tt_ic_settings, "Settings", top, false);
        settings.setOnClickListener(v -> {
            controller.releaseAll();
            lockedModifiers.clear();
            lastModifierTap.clear();
            settingsOpen = true;
            rebuildDeck();
        });
        controls.addView(settings, top ? wrapParams(ThorUi.dp(context, 40), 0, 0)
                : matchWidth(0, ThorUi.dp(context, 58)));
        return controls;
    }

    private LinearLayout.LayoutParams wrapParams(int height, int topMargin, int rightMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, height);
        params.topMargin = topMargin;
        params.rightMargin = rightMargin;
        return params;
    }

    private LinearLayout.LayoutParams matchWidth(int topMargin, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height);
        params.topMargin = topMargin;
        return params;
    }

    private TextView modeButton(Context context, boolean top) {
        // The control names the mode it will switch to, not the mode currently visible.
        boolean toKeyboard = !keyboardMode;
        String label = toKeyboard ? "Keyboard" : "Touchpad";
        TextView view = ThorUi.text(context, label, top ? 13 : 12, top ? theme.onPrimaryContainer : theme.text,
                theme.sansMedium(context));
        Drawable icon = ThorUi.tintedIcon(context, toKeyboard ? R.drawable.tt_ic_keyboard : R.drawable.tt_ic_touchpad,
                top ? theme.onPrimaryContainer : theme.text);
        if (top) {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(context, 6));
            view.setPadding(ThorUi.dp(context, 10), 0, ThorUi.dp(context, 12), 0);
            view.setBackground(ThorUi.states(theme.primaryContainer, theme.primary, 0, 0, ThorUi.dp(context, 16)));
        } else {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(context, 2));
            view.setPadding(ThorUi.dp(context, 2), ThorUi.dp(context, 4), ThorUi.dp(context, 2), ThorUi.dp(context, 4));
            view.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(context, 14)));
        }
        view.setClickable(true);
        view.setContentDescription("Switch to " + (toKeyboard ? "keyboard" : "touchpad"));
        return view;
    }

    private View buildZoomControl(Context context, boolean top) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(top ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        box.setGravity(top ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
        TextView caption = ThorUi.text(context, "ZOOM", 9.5f, theme.text2, theme.monoMedium(context));
        caption.setLetterSpacing(0.1f);
        if (top) {
            caption.setPadding(0, 0, ThorUi.dp(context, 4), 0);
            box.addView(caption);
        } else {
            LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            captionParams.bottomMargin = ThorUi.dp(context, 5);
            box.addView(caption, captionParams);
        }

        TextView out = zoomButton(context, "−", top, false);
        out.setContentDescription("Zoom out");
        box.addView(out, zoomButtonParams(context, top, top ? 0 : ThorUi.dp(context, 4)));
        out.setOnClickListener(v -> {
            actions.zoomOut();
            refreshZoomValue();
            haptic(v);
        });

        zoomValue = ThorUi.text(context, actions.zoomPercent() + "%", top ? 11 : 22, theme.text,
                top ? theme.monoMedium(context) : theme.monoSemiBold(context));
        if (top) {
            zoomValue.setPadding(0, 0, ThorUi.dp(context, 6), 0);
            box.addView(zoomValue, new LinearLayout.LayoutParams(ThorUi.dp(context, 38), ThorUi.dp(context, 40)));
        } else {
            LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(context, 38));
            valueParams.bottomMargin = ThorUi.dp(context, 4);
            box.addView(zoomValue, valueParams);
        }

        TextView in = zoomButton(context, "+", top, false);
        in.setContentDescription("Zoom in");
        box.addView(in, zoomButtonParams(context, top, top ? 0 : ThorUi.dp(context, 4)));
        in.setOnClickListener(v -> {
            actions.zoomIn();
            refreshZoomValue();
            haptic(v);
        });

        TextView fit = zoomButton(context, "Fit", top, true);
        fit.setContentDescription("Fit the whole PC screen");
        box.addView(fit, zoomButtonParams(context, top, top ? ThorUi.dp(context, 2) : ThorUi.dp(context, 6)));
        fit.setOnClickListener(v -> {
            actions.zoomFit();
            refreshZoomValue();
            haptic(v);
        });
        return box;
    }

    private LinearLayout.LayoutParams zoomButtonParams(Context context, boolean top, int gapPx) {
        if (top) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ThorUi.dp(context, 34), ThorUi.dp(context, 40));
            params.leftMargin = gapPx;
            return params;
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(context, 38));
        params.topMargin = gapPx;
        return params;
    }

    private TextView zoomButton(Context context, String label, boolean top, boolean fit) {
        TextView view = ThorUi.text(context, label, fit ? 12 : 21, theme.text, theme.sansMedium(context));
        view.setBackground(top
                ? ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(context, 12))
                : ThorUi.states(theme.surface2, theme.surface3, theme.lineSoft, ThorUi.dp(context, 1), ThorUi.dp(context, 12)));
        view.setClickable(true);
        return view;
    }

    private void refreshZoomValue() {
        if (zoomValue == null) return;
        zoomValue.setText(actions.zoomPercent() + "%");
    }

    private TextView iconLabelButton(Context context, int iconRes, String label, boolean top, boolean accent) {
        TextView view = ThorUi.text(context, label, top ? 13 : 12, accent ? theme.primary : theme.text,
                theme.sansMedium(context));
        Drawable icon = ThorUi.tintedIcon(context, iconRes, accent ? theme.primary : theme.text);
        if (top) {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(context, 5));
            view.setPadding(ThorUi.dp(context, 8), 0, ThorUi.dp(context, 8), 0);
            view.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(context, 14)));
        } else {
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(context, 2));
            view.setPadding(ThorUi.dp(context, 2), ThorUi.dp(context, 4), ThorUi.dp(context, 2), ThorUi.dp(context, 4));
            view.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(context, 14)));
        }
        view.setClickable(true);
        return view;
    }

    // ---------------------------------------------------------------------------------------------
    // Keyboard
    // ---------------------------------------------------------------------------------------------

    private View buildKeyboard(Context context) {
        LinearLayout wrapper = ThorUi.column(context);
        wrapper.setBackgroundColor(theme.bg);
        wrapper.setPadding(ThorUi.dp(context, 5), ThorUi.dp(context, 4),
                ThorUi.dp(context, 5), ThorUi.dp(context, 5));
        wrapper.addView(buildPcStrip(context), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(context, 40)));
        wrapper.addView(buildKeyboardBody(context), ThorUi.weightedHeight(1f, ThorUi.dp(context, 5)));
        return wrapper;
    }

    private View buildPcStrip(Context context) {
        LinearLayout strip = ThorUi.row(context);
        strip.setGravity(Gravity.CENTER_VERTICAL);

        TextView esc = makeChip(context, "Esc");
        attachOneShot(esc, KeyEvent.KEYCODE_ESCAPE, false);
        addStripChip(strip, esc);

        TextView tab = makeChip(context, "Tab");
        attachOneShot(tab, KeyEvent.KEYCODE_TAB, false);
        addStripChip(strip, tab);

        TextView ctrl = makeChip(context, "Ctrl");
        setupModifier(ctrl, KeyEvent.KEYCODE_CTRL_LEFT);
        addStripChip(strip, ctrl);

        TextView alt = makeChip(context, "Alt");
        setupModifier(alt, KeyEvent.KEYCODE_ALT_LEFT);
        addStripChip(strip, alt);

        View spacer = new View(context);
        strip.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView keys = iconLabelButton(context, R.drawable.tt_ic_arrows, "Keys", true, true);
        keys.setOnClickListener(v -> {
            page = "pc";
            keyboardMode = true;
            rebuildDeck();
            haptic(v);
        });
        strip.addView(keys, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT));
        return strip;
    }

    private TextView makeChip(Context context, String label) {
        TextView view = ThorUi.text(context, label, 13, theme.text, theme.sansMedium(context));
        view.setBackground(ThorUi.states(theme.surface2, theme.surface3, theme.lineSoft,
                ThorUi.dp(context, 1), ThorUi.dp(context, 12)));
        view.setPadding(ThorUi.dp(context, 11), 0, ThorUi.dp(context, 11), 0);
        view.setClickable(true);
        return view;
    }

    private void addStripChip(LinearLayout strip, TextView chip) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
        params.rightMargin = ThorUi.dp(strip.getContext(), 4);
        strip.addView(chip, params);
    }

    private View buildKeyboardBody(Context context) {
        LinearLayout body = ThorUi.column(context);
        body.setBackgroundColor(theme.bg);
        if ("letters".equals(page)) {
            buildLettersPage(context, body);
        } else if ("symbols".equals(page)) {
            buildSymbolsPage(context, body);
        } else if ("symbols2".equals(page)) {
            buildExtraSymbolsPage(context, body);
        } else {
            buildPcPage(context, body);
        }
        return body;
    }

    private void buildLettersPage(Context context, LinearLayout body) {
        int[] row1Codes = {KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_R,
                KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_I,
                KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P};
        String[] row1 = {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"};
        LinearLayout r1 = ThorUi.row(context);
        for (int i = 0; i < row1.length; i++) {
            TextView key = makeKey(context, row1[i], KEY_NORMAL);
            attachOneShot(key, row1Codes[i], false);
            addKey(r1, key, 1f);
        }
        appendRow(body, r1);

        int[] row2Codes = {KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_F,
                KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L};
        String[] row2 = {"a", "s", "d", "f", "g", "h", "j", "k", "l"};
        LinearLayout r2 = ThorUi.row(context);
        for (int i = 0; i < row2.length; i++) {
            TextView key = makeKey(context, row2[i], KEY_NORMAL);
            attachOneShot(key, row2Codes[i], false);
            addKey(r2, key, 1f);
        }
        appendRow(body, r2);

        LinearLayout r3 = ThorUi.row(context);
        TextView shift = makeKey(context, "⇧", KEY_FN);
        shift.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        shift.setContentDescription("Shift");
        setupModifier(shift, KeyEvent.KEYCODE_SHIFT_LEFT);
        addKey(r3, shift, 1.5f);
        String[] row3 = {"z", "x", "c", "v", "b", "n", "m"};
        int[] row3Codes = {KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_V,
                KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_M};
        for (int i = 0; i < row3.length; i++) {
            TextView key = makeKey(context, row3[i], KEY_NORMAL);
            attachOneShot(key, row3Codes[i], false);
            addKey(r3, key, 1f);
        }
        TextView backspace = makeKey(context, "⌫", KEY_FN);
        backspace.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        backspace.setContentDescription("Backspace");
        attachOneShot(backspace, KeyEvent.KEYCODE_DEL, true);
        addKey(r3, backspace, 1.5f);
        appendRow(body, r3);

        LinearLayout r4 = ThorUi.row(context);
        addKey(r4, pageSwitchKey(context, "?123", "symbols"), 1.5f);
        TextView comma = makeKey(context, ",", KEY_NORMAL);
        attachOneShot(comma, KeyEvent.KEYCODE_COMMA, false);
        addKey(r4, comma, 1f);
        TextView space = makeKey(context, "space", KEY_SPACE);
        space.setContentDescription("Space");
        attachOneShot(space, KeyEvent.KEYCODE_SPACE, false);
        addKey(r4, space, 4f);
        TextView period = makeKey(context, ".", KEY_NORMAL);
        attachOneShot(period, KeyEvent.KEYCODE_PERIOD, false);
        addKey(r4, period, 1f);
        TextView enter = makeKey(context, "Enter", KEY_ENTER);
        enter.setContentDescription("Enter");
        attachOneShot(enter, KeyEvent.KEYCODE_ENTER, true);
        addKey(r4, enter, 1.5f);
        appendRow(body, r4);
    }

    private void buildSymbolsPage(Context context, LinearLayout body) {
        String[] row1 = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
        LinearLayout r1 = ThorUi.row(context);
        for (String symbol : row1) addTextKey(context, r1, symbol, 1f);
        appendRow(body, r1);

        String[] row2 = {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""};
        LinearLayout r2 = ThorUi.row(context);
        for (String symbol : row2) addTextKey(context, r2, symbol, 1f);
        appendRow(body, r2);

        LinearLayout r3 = ThorUi.row(context);
        addKey(r3, pageSwitchKey(context, "#+=", "symbols2"), 1.35f);
        String[] row3 = {",", "?", "!", "'"};
        for (String symbol : row3) addTextKey(context, r3, symbol, 1f);
        TextView backspace = makeKey(context, "⌫", KEY_FN);
        backspace.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        backspace.setContentDescription("Backspace");
        attachOneShot(backspace, KeyEvent.KEYCODE_DEL, true);
        addKey(r3, backspace, 1.35f);
        appendRow(body, r3);

        LinearLayout r4 = ThorUi.row(context);
        addKey(r4, pageSwitchKey(context, "ABC", "letters"), 1.5f);
        TextView period = makeKey(context, ".", KEY_NORMAL);
        attachOneShot(period, KeyEvent.KEYCODE_PERIOD, false);
        addKey(r4, period, 1f);
        TextView space = makeKey(context, "space", KEY_SPACE);
        space.setContentDescription("Space");
        attachOneShot(space, KeyEvent.KEYCODE_SPACE, false);
        addKey(r4, space, 4f);
        TextView enter = makeKey(context, "Enter", KEY_ENTER);
        enter.setContentDescription("Enter");
        attachOneShot(enter, KeyEvent.KEYCODE_ENTER, true);
        addKey(r4, enter, 1.5f);
        appendRow(body, r4);
    }

    private void buildExtraSymbolsPage(Context context, LinearLayout body) {
        String[] row1 = {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="};
        LinearLayout r1 = ThorUi.row(context);
        for (String symbol : row1) addTextKey(context, r1, symbol, 1f);
        appendRow(body, r1);

        String[] row2 = {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "·"};
        LinearLayout r2 = ThorUi.row(context);
        for (String symbol : row2) addTextKey(context, r2, symbol, 1f);
        appendRow(body, r2);

        LinearLayout r3 = ThorUi.row(context);
        addKey(r3, pageSwitchKey(context, "123", "symbols"), 1.3f);
        String[] row3 = {",", ".", "?", "!", "'"};
        for (String symbol : row3) addTextKey(context, r3, symbol, 1f);
        TextView backspace = makeKey(context, "⌫", KEY_FN);
        backspace.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        backspace.setContentDescription("Backspace");
        attachOneShot(backspace, KeyEvent.KEYCODE_DEL, true);
        addKey(r3, backspace, 1.3f);
        appendRow(body, r3);

        LinearLayout r4 = ThorUi.row(context);
        addKey(r4, pageSwitchKey(context, "ABC", "letters"), 1.5f);
        TextView space = makeKey(context, "space", KEY_SPACE);
        space.setContentDescription("Space");
        attachOneShot(space, KeyEvent.KEYCODE_SPACE, false);
        addKey(r4, space, 5f);
        TextView enter = makeKey(context, "Enter", KEY_ENTER);
        enter.setContentDescription("Enter");
        attachOneShot(enter, KeyEvent.KEYCODE_ENTER, true);
        addKey(r4, enter, 1.5f);
        appendRow(body, r4);
    }

    private void buildPcPage(Context context, LinearLayout body) {
        LinearLayout r1 = ThorUi.row(context);
        String[] row1 = {"Esc", "Tab", "Home", "End", "Del"};
        int[] row1Codes = {KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_MOVE_HOME,
                KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_FORWARD_DEL};
        for (int i = 0; i < row1.length; i++) {
            TextView key = makeKey(context, row1[i], KEY_FN);
            attachOneShot(key, row1Codes[i], i == 4);
            addKey(r1, key, 1.25f);
        }
        appendRow(body, r1);

        LinearLayout r2 = ThorUi.row(context);
        String[] row2 = {"←", "↑", "↓", "→", "Win"};
        int[] row2Codes = {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_META_LEFT};
        for (int i = 0; i < row2.length; i++) {
            TextView key = makeKey(context, row2[i], KEY_FN);
            key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, i < 4 ? 21 : 15);
            attachOneShot(key, row2Codes[i], i < 4);
            addKey(r2, key, 1f);
        }
        appendRow(body, r2);

        LinearLayout r3 = ThorUi.row(context);
        TextView pgUp = makeKey(context, "PgUp", KEY_FN);
        attachOneShot(pgUp, KeyEvent.KEYCODE_PAGE_UP, false);
        addKey(r3, pgUp, 1.3f);
        TextView pgDn = makeKey(context, "PgDn", KEY_FN);
        attachOneShot(pgDn, KeyEvent.KEYCODE_PAGE_DOWN, false);
        addKey(r3, pgDn, 1.3f);
        TextView cad = makeKey(context, "Ctrl+Alt+Del", KEY_FN);
        cad.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        attachCtrlAltDel(cad);
        addKey(r3, cad, 2.4f);
        appendRow(body, r3);

        LinearLayout r4 = ThorUi.row(context);
        addKey(r4, pageSwitchKey(context, "ABC", "letters"), 1.5f);
        TextView space = makeKey(context, "space", KEY_SPACE);
        space.setContentDescription("Space");
        attachOneShot(space, KeyEvent.KEYCODE_SPACE, false);
        addKey(r4, space, 4f);
        TextView backspace = makeKey(context, "⌫", KEY_FN);
        backspace.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        backspace.setContentDescription("Backspace");
        attachOneShot(backspace, KeyEvent.KEYCODE_DEL, true);
        addKey(r4, backspace, 1.5f);
        TextView enter = makeKey(context, "Enter", KEY_ENTER);
        enter.setContentDescription("Enter");
        attachOneShot(enter, KeyEvent.KEYCODE_ENTER, true);
        addKey(r4, enter, 1.5f);
        appendRow(body, r4);
    }

    private TextView pageSwitchKey(Context context, String label, String nextPage) {
        TextView view = makeKey(context, label, KEY_FN);
        view.setContentDescription("Keyboard page: " + label);
        view.setOnClickListener(v -> {
            page = nextPage;
            keyboardMode = true;
            rebuildDeck();
            haptic(v);
        });
        return view;
    }

    private TextView makeKey(Context context, String label, int kind) {
        TextView view = ThorUi.text(context, label, kind == KEY_NORMAL ? 22 : kind == KEY_ENTER ? 16 : 15,
                kind == KEY_ENTER ? theme.onPrimary : (kind == KEY_NORMAL ? theme.text : theme.text2),
                kind == KEY_NORMAL ? theme.sans(context) : theme.sansMedium(context));
        if (kind == KEY_SPACE) {
            view.setTypeface(theme.monoMedium(context));
            view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f);
            view.setLetterSpacing(0.06f);
        }
        int normal = kind == KEY_ENTER ? theme.primary : (kind == KEY_NORMAL ? theme.key : theme.keyFn);
        int pressed = kind == KEY_ENTER ? theme.primary : (kind == KEY_NORMAL ? theme.keyPressed : theme.keyFnPressed);
        view.setBackground(ThorUi.states(normal, pressed, theme.keyBorder,
                ThorUi.dp(context, 1), ThorUi.dp(context, 9)));
        view.setClickable(true);
        return view;
    }

    private void addKey(LinearLayout row, TextView key, float weight) {
        LinearLayout.LayoutParams params = ThorUi.weighted(weight);
        int gap = ThorUi.dp(row.getContext(), 1.5f);
        params.setMargins(gap, 0, gap, 0);
        row.addView(key, params);
    }

    private void addTextKey(Context context, LinearLayout row, String text, float weight) {
        TextView key = makeKey(context, text, KEY_NORMAL);
        attachTextInput(key, text);
        addKey(row, key, weight);
    }

    private void appendRow(LinearLayout body, LinearLayout row) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        if (body.getChildCount() > 0) params.topMargin = ThorUi.dp(body.getContext(), 5);
        body.addView(row, params);
    }

    private void attachOneShot(TextView view, int code, boolean repeatable) {
        view.setClickable(true);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    cancelRepeat();
                    v.setPressed(true);
                    controller.keyDown(code);
                    haptic(v);
                    if (repeatable) {
                        repeatCode = code;
                        repeatView = (TextView) v;
                        handler.postDelayed(repeatRunnable, 420L);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    cancelRepeat();
                    v.setPressed(false);
                    controller.keyUp(code);
                    finishRegularKey();
                    v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    cancelRepeat();
                    v.setPressed(false);
                    controller.keyUp(code);
                    finishRegularKey();
                    return true;
                default:
                    return true;
            }
        });
    }

    private void attachTextInput(TextView view, String text) {
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    controller.sendText(text);
                    finishRegularKey();
                    haptic(v);
                    return true;
                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    return true;
                default:
                    return true;
            }
        });
    }

    private void attachCtrlAltDel(TextView view) {
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    boolean hadCtrl = controller.isKeyPressed(KeyEvent.KEYCODE_CTRL_LEFT);
                    boolean hadAlt = controller.isKeyPressed(KeyEvent.KEYCODE_ALT_LEFT);
                    if (!hadCtrl) controller.keyDown(KeyEvent.KEYCODE_CTRL_LEFT);
                    if (!hadAlt) controller.keyDown(KeyEvent.KEYCODE_ALT_LEFT);
                    controller.tapKey(KeyEvent.KEYCODE_FORWARD_DEL);
                    if (!hadCtrl) controller.keyUp(KeyEvent.KEYCODE_CTRL_LEFT);
                    if (!hadAlt) controller.keyUp(KeyEvent.KEYCODE_ALT_LEFT);
                    finishRegularKey();
                    haptic(v);
                    return true;
                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    v.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    return true;
                default:
                    return true;
            }
        });
    }

    private void setupModifier(TextView view, int code) {
        modifierViews.put(code, view);
        view.setContentDescription(code == KeyEvent.KEYCODE_CTRL_LEFT ? "Ctrl modifier"
                : code == KeyEvent.KEYCODE_ALT_LEFT ? "Alt modifier" : "Shift modifier");
        view.setClickable(true);
        view.setOnClickListener(v -> {
            boolean active = controller.isKeyPressed(code);
            long now = SystemClock.uptimeMillis();
            long last = lastModifierTap.containsKey(code) ? lastModifierTap.get(code) : 0L;
            if (!active) {
                if (now - last <= 350L) lockedModifiers.add(code);
                controller.keyDown(code);
                lastModifierTap.put(code, now);
            } else if (lockedModifiers.contains(code)) {
                lockedModifiers.remove(code);
                controller.keyUp(code);
                lastModifierTap.remove(code);
            } else if (now - last <= 350L && last != 0L) {
                lockedModifiers.add(code);
                lastModifierTap.put(code, now);
            } else {
                controller.keyUp(code);
                lastModifierTap.remove(code);
            }
            refreshModifierVisuals();
            haptic(v);
        });
    }

    private void refreshModifierVisuals() {
        for (Map.Entry<Integer, TextView> entry : modifierViews.entrySet()) {
            boolean active = controller.isKeyPressed(entry.getKey());
            TextView view = entry.getValue();
            Context context = view.getContext();
            if (active) {
                view.setBackground(ThorUi.states(theme.primary, theme.primary, 0, 0, ThorUi.dp(context, 9)));
                view.setTextColor(theme.onPrimary);
            } else {
                view.setBackground(ThorUi.states(theme.keyFn, theme.keyFnPressed, theme.keyBorder,
                        ThorUi.dp(context, 1), ThorUi.dp(context, 9)));
                view.setTextColor(theme.text);
            }
        }
    }

    private void finishRegularKey() {
        if (closed) return;
        for (int code : new ArrayList<>(lastModifierTap.keySet())) {
            if (!lockedModifiers.contains(code) && controller.isKeyPressed(code)) {
                controller.keyUp(code);
            }
        }
        lastModifierTap.clear();
        refreshModifierVisuals();
    }

    // ---------------------------------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------------------------------

    private View buildSettings(Context context) {
        LinearLayout root = ThorUi.column(context);
        root.setBackgroundColor(theme.bg);
        LinearLayout header = ThorUi.row(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(ThorUi.dp(context, 16), ThorUi.dp(context, 6), ThorUi.dp(context, 16), ThorUi.dp(context, 6));

        TextView back = ThorUi.text(context, "←", 23, theme.text, theme.sans(context));
        back.setContentDescription("Back to controls");
        back.setClickable(true);
        back.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(context, 18)));
        back.setOnClickListener(v -> {
            settingsOpen = false;
            rebuildDeck();
        });
        header.addView(back, new LinearLayout.LayoutParams(ThorUi.dp(context, 42), ThorUi.dp(context, 42)));

        TextView title = ThorUi.text(context, "Settings", 20, theme.text, theme.sansSemiBold(context));
        title.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        title.setPadding(ThorUi.dp(context, 8), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout status = ThorUi.row(context);
        status.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(context);
        dot.setBackground(ThorUi.shape(controller.isConnected() ? theme.ok : theme.text3, ThorUi.dp(context, 4)));
        status.addView(dot, new LinearLayout.LayoutParams(ThorUi.dp(context, 8), ThorUi.dp(context, 8)));
        TextView statusText = ThorUi.text(context, controller.isConnected() ? "Connected" : "Waiting", 12,
                theme.text2, theme.monoMedium(context));
        LinearLayout.LayoutParams statusTextParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusTextParams.leftMargin = ThorUi.dp(context, 6);
        status.addView(statusText, statusTextParams);
        header.addView(status);
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(context, 52)));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout columns = ThorUi.row(context);
        columns.setPadding(ThorUi.dp(context, 16), ThorUi.dp(context, 2), ThorUi.dp(context, 16), ThorUi.dp(context, 16));
        scroll.addView(columns, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout left = ThorUi.column(context);
        LinearLayout right = ThorUi.column(context);
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftParams.rightMargin = ThorUi.dp(context, 5);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rightParams.leftMargin = ThorUi.dp(context, 5);
        columns.addView(left, leftParams);
        columns.addView(right, rightParams);

        buildControlsSettings(context, left);
        buildScrollSettings(context, left);
        buildAppearanceSettings(context, left);
        buildSessionSettings(context, right);
        buildHelpCard(context, right);
        return root;
    }

    private LinearLayout addCard(Context context, LinearLayout column, String title) {
        LinearLayout card = ThorUi.column(context);
        card.setBackground(ThorUi.outlined(theme.surface, theme.lineFaint, ThorUi.dp(context, 1), ThorUi.dp(context, 16)));
        card.setPadding(ThorUi.dp(context, 12), ThorUi.dp(context, 11), ThorUi.dp(context, 12), ThorUi.dp(context, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = ThorUi.dp(context, 10);
        column.addView(card, params);
        if (title != null) {
            TextView heading = ThorUi.text(context, title, 9.5f, theme.text2, theme.monoMedium(context));
            heading.setLetterSpacing(0.12f);
            heading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            headingParams.bottomMargin = ThorUi.dp(context, 7);
            card.addView(heading, headingParams);
        }
        return card;
    }

    private TextView settingLabel(Context context, String text) {
        TextView label = ThorUi.text(context, text, 13, theme.text, theme.sans(context));
        label.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return label;
    }

    private LinearLayout settingsLine(Context context) {
        LinearLayout line = ThorUi.row(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }

    private void addFullWidth(LinearLayout card, View view, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = topMargin;
        card.addView(view, params);
    }

    private void buildControlsSettings(Context context, LinearLayout column) {
        LinearLayout card = addCard(context, column, "CONTROLS");
        TextView positionLabel = settingLabel(context, "Position");
        addFullWidth(card, positionLabel, 0);
        LinearLayout positions = segmented(context, new String[]{"Auto", "Right", "Top"}, placementIndex(), index -> {
            String value = index == 1 ? "right" : index == 2 ? "top" : "auto";
            prefs.edit().putString(PREF_PLACEMENT, value).apply();
            rebuildDeck();
        });
        addFullWidth(card, positions, ThorUi.dp(context, 6));

        LinearLayout speed = settingsLine(context);
        TextView speedLabel = settingLabel(context, "Pointer speed");
        speed.addView(speedLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView minus = stepButton(context, "−");
        minus.setContentDescription("Slower pointer");
        speed.addView(minus);
        pointerSpeedView = ThorUi.text(context, speedText(pointerSpeed()), 11.5f, theme.text, theme.monoMedium(context));
        pointerSpeedView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(ThorUi.dp(context, 44),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        speed.addView(pointerSpeedView, valueParams);
        TextView plus = stepButton(context, "+");
        plus.setContentDescription("Faster pointer");
        speed.addView(plus);
        addFullWidth(card, speed, ThorUi.dp(context, 12));
        minus.setOnClickListener(v -> adjustPointerSpeed(-0.1f));
        plus.setOnClickListener(v -> adjustPointerSpeed(0.1f));

        LinearLayout hapticLine = settingsLine(context);
        TextView hapticLabel = settingLabel(context, "Haptic tick");
        hapticLine.addView(hapticLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout hapticToggle = segmented(context, new String[]{"Off", "On"}, haptic() ? 1 : 0, index -> {
            prefs.edit().putBoolean(PREF_HAPTIC, index == 1).apply();
            rebuildDeck();
        });
        hapticLine.addView(hapticToggle);
        addFullWidth(card, hapticLine, ThorUi.dp(context, 9));
    }

    private void adjustPointerSpeed(float delta) {
        float next = Math.max(0.6f, Math.min(2.5f, Math.round((pointerSpeed() + delta) * 10f) / 10f));
        prefs.edit().putFloat(PREF_POINTER, next).apply();
        if (pointerSpeedView != null) pointerSpeedView.setText(speedText(next));
        if (trackpadView != null) trackpadView.setPointerScale(next);
    }

    private String speedText(float speed) { return String.format(Locale.US, "%.1f×", speed); }

    private TextView stepButton(Context context, String text) {
        TextView view = ThorUi.text(context, text, 19, theme.text, theme.sansMedium(context));
        view.setBackground(ThorUi.states(theme.surface2, theme.surface3, theme.lineSoft,
                ThorUi.dp(context, 1), ThorUi.dp(context, 10)));
        view.setLayoutParams(new LinearLayout.LayoutParams(ThorUi.dp(context, 36), ThorUi.dp(context, 34)));
        view.setClickable(true);
        return view;
    }

    private void buildScrollSettings(Context context, LinearLayout column) {
        LinearLayout card = addCard(context, column, "SCROLL");
        TextView label = settingLabel(context, "Direction");
        addFullWidth(card, label, 0);
        LinearLayout directions = segmented(context, new String[]{"Natural", "Reverse"}, reverseScroll() ? 1 : 0, index -> {
            prefs.edit().putBoolean(PREF_REVERSE, index == 1).apply();
            rebuildDeck();
        });
        addFullWidth(card, directions, ThorUi.dp(context, 6));
        TextView note = ThorUi.text(context, "Natural follows your finger.", 11.5f, theme.text3, theme.sans(context));
        note.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        addFullWidth(card, note, ThorUi.dp(context, 8));
    }

    private void buildAppearanceSettings(Context context, LinearLayout column) {
        LinearLayout card = addCard(context, column, "APPEARANCE");
        TextView label = settingLabel(context, "Theme");
        addFullWidth(card, label, 0);
        String[] names = new String[ThorTheme.Kind.values().length];
        for (int i = 0; i < names.length; i++) names[i] = ThorTheme.Kind.values()[i].label;
        LinearLayout themes = segmented(context, names, theme.kind.ordinal(), index -> {
            prefs.edit().putString(ThorTheme.KEY_THEME, ThorTheme.Kind.values()[index].key).apply();
            theme = ThorTheme.get(context);
            rebuildDeck();
        });
        addFullWidth(card, themes, ThorUi.dp(context, 6));
    }

    private LinearLayout segmented(Context context, String[] labels, int selected, IntChoice choice) {
        LinearLayout group = ThorUi.row(context);
        group.setBackground(ThorUi.outlined(theme.surface2, theme.lineSoft, ThorUi.dp(context, 1), ThorUi.dp(context, 10)));
        group.setPadding(ThorUi.dp(context, 3), ThorUi.dp(context, 3), ThorUi.dp(context, 3), ThorUi.dp(context, 3));
        for (int i = 0; i < labels.length; i++) {
            TextView button = ThorUi.text(context, labels[i], 11.5f,
                    i == selected ? theme.onPrimaryContainer : theme.text2, theme.sansMedium(context));
            button.setPadding(ThorUi.dp(context, 3), ThorUi.dp(context, 7), ThorUi.dp(context, 3), ThorUi.dp(context, 7));
            button.setBackground(i == selected ? ThorUi.shape(theme.primaryContainer, ThorUi.dp(context, 8))
                    : ThorUi.states(Color.TRANSPARENT, theme.surface3, 0, 0, ThorUi.dp(context, 8)));
            button.setClickable(true);
            final int index = i;
            button.setOnClickListener(v -> choice.onChoice(index));
            group.addView(button, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        return group;
    }

    private void buildSessionSettings(Context context, LinearLayout column) {
        LinearLayout card = addCard(context, column, "SESSION");
        LinearLayout state = settingsLine(context);
        state.addView(settingLabel(context, "RDP"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView status = ThorUi.text(context, controller.isConnected() ? "Connected" : "Waiting",
                11.5f, controller.isConnected() ? theme.ok : theme.text3, theme.monoMedium(context));
        state.addView(status);
        addFullWidth(card, state, 0);

        TextView release = ThorUi.text(context, "Release all keys", 13, theme.text, theme.sansMedium(context));
        release.setTag("release");
        release.setBackground(ThorUi.states(theme.surface2, theme.surface3, theme.lineSoft,
                ThorUi.dp(context, 1), ThorUi.dp(context, 11)));
        release.setPadding(0, ThorUi.dp(context, 11), 0, ThorUi.dp(context, 11));
        release.setClickable(true);
        release.setOnClickListener(v -> {
            controller.releaseAll();
            lockedModifiers.clear();
            lastModifierTap.clear();
            cancelRepeat();
            refreshModifierVisuals();
            release.setText("Released");
            handler.removeCallbacks(releaseReset);
            handler.postDelayed(releaseReset, 1300L);
        });
        addFullWidth(card, release, ThorUi.dp(context, 10));

        endButton = ThorUi.text(context, "End session", 13, theme.error, theme.sansMedium(context));
        endButton.setBackground(ThorUi.states(theme.errorContainer, theme.errorContainer, theme.error,
                ThorUi.dp(context, 1), ThorUi.dp(context, 11)));
        endButton.setPadding(0, ThorUi.dp(context, 11), 0, ThorUi.dp(context, 11));
        endButton.setClickable(true);
        endButton.setOnClickListener(v -> {
            long now = SystemClock.uptimeMillis();
            if (now < confirmEndUntil) {
                confirmEndUntil = 0;
                handler.removeCallbacks(endConfirmReset);
                controller.releaseAll();
                actions.disconnect();
            } else {
                confirmEndUntil = now + 2500L;
                endButton.setText("Tap again to end");
                handler.removeCallbacks(endConfirmReset);
                handler.postDelayed(endConfirmReset, 2500L);
            }
        });
        addFullWidth(card, endButton, ThorUi.dp(context, 8));
    }

    private void buildHelpCard(Context context, LinearLayout column) {
        LinearLayout card = addCard(context, column, "TOUCH ONLY");
        String[] notes = {
                "No gamepad. No floating toolbar. Everything lives on the two touch surfaces.",
                "Ctrl, Alt and Shift: tap once for the next key, double-tap to lock.",
                "Two-finger tap on the pad: right-click. Drag the scroll rails to scroll.",
                "Pinch the PC display to zoom. The view follows the cursor; Fit shows the whole desktop."
        };
        for (int i = 0; i < notes.length; i++) {
            TextView note = ThorUi.text(context, notes[i], 11.5f, theme.text2, theme.sans(context));
            note.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            note.setLineSpacing(ThorUi.dp(context, 2), 1f);
            addFullWidth(card, note, i == 0 ? 0 : ThorUi.dp(context, 7));
        }
    }
}
