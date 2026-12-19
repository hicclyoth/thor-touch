/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.content.Context;
import android.media.AudioManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Touch-only input bridge for the bottom deck. Physical gamepad buttons are swallowed. */
public final class ThorInputController implements AutoCloseable {
    public static final int BUTTON_LEFT = 1;
    public static final int BUTTON_RIGHT = 2;

    public interface Sink {
        boolean isConnected();
        int getCursorX();
        int getCursorY();
        int getRemoteWidth();
        int getRemoteHeight();
        void moveMouse(int x, int y);
        void mouseButton(int button, boolean down);
        void scroll(int steps);
        void scrollHorizontal(int steps);
        void key(int androidKeyCode, boolean down, int metaState);
        void text(String text);
    }

    private final Sink sink;
    private final AudioManager audioManager;
    private final Set<Integer> pressedKeys = new HashSet<>();
    private final Set<Integer> pressedButtons = new HashSet<>();
    private final Map<Integer, Set<String>> buttonOwners = new HashMap<>();
    private boolean active;
    private boolean closed;
    private float fractionalX, fractionalY;

    public ThorInputController(Context context, Sink sink) {
        this.sink = sink;
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    public boolean isConnected() { return !closed && sink.isConnected(); }
    public boolean isActive() { return active && !closed; }

    /** Pause input when the owner activity is no longer visible. */
    public void setActive(boolean value) {
        if (!value) releaseAll();
        active = value && !closed;
    }

    private boolean canSend() { return active && isConnected(); }

    /** Keeps volume on the Thor local. Gamepad events are consumed but do nothing. */
    public boolean handleKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && audioManager != null) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        code == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI);
            }
            return true;
        }
        boolean gamepad = (event.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        if (!gamepad && event.getDevice() != null) {
            gamepad = (event.getDevice().getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
        }
        if (gamepad) {
            return KeyEvent.isGamepadButton(code)
                    || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                    || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_CENTER;
        }
        return false;
    }

    /** Joystick motion is ignored completely; the deck is touch-only. */
    public boolean handleGenericMotionEvent(MotionEvent event) {
        int source = event.getSource();
        return (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    public void moveRelative(float dx, float dy) {
        if (!canSend()) return;
        fractionalX += dx;
        fractionalY += dy;
        int xDelta = (int) fractionalX;
        int yDelta = (int) fractionalY;
        fractionalX -= xDelta;
        fractionalY -= yDelta;
        if (xDelta == 0 && yDelta == 0) return;
        int x = Math.max(0, Math.min(Math.max(0, sink.getRemoteWidth() - 1), sink.getCursorX() + xDelta));
        int y = Math.max(0, Math.min(Math.max(0, sink.getRemoteHeight() - 1), sink.getCursorY() + yDelta));
        sink.moveMouse(x, y);
    }

    public void setMouseButton(int button, boolean down) {
        setMouseButtonForOwner(button, down, "touch");
    }

    private void setMouseButtonForOwner(int button, boolean down, String owner) {
        if (down) {
            if (!canSend()) return;
            Set<String> owners = buttonOwners.get(button);
            if (owners == null) { owners = new HashSet<>(); buttonOwners.put(button, owners); }
            if (!owners.add(owner)) return;
            if (canSend() && pressedButtons.add(button)) sink.mouseButton(button, true);
        } else {
            Set<String> owners = buttonOwners.get(button);
            if (owners == null || !owners.remove(owner) || !owners.isEmpty()) return;
            buttonOwners.remove(button);
            if (pressedButtons.remove(button) && isConnected()) sink.mouseButton(button, false);
        }
    }

    public void click(int button) {
        setMouseButtonForOwner(button, true, "tap");
        setMouseButtonForOwner(button, false, "tap");
    }

    public void scroll(int steps) {
        if (canSend() && steps != 0) sink.scroll(steps);
    }

    public void scrollHorizontal(int steps) {
        if (canSend() && steps != 0) sink.scrollHorizontal(steps);
    }

    public int getMetaState() {
        int meta = 0;
        if (pressedKeys.contains(KeyEvent.KEYCODE_SHIFT_LEFT)) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        if (pressedKeys.contains(KeyEvent.KEYCODE_CTRL_LEFT)) meta |= KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (pressedKeys.contains(KeyEvent.KEYCODE_ALT_LEFT)) meta |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        if (pressedKeys.contains(KeyEvent.KEYCODE_META_LEFT)) meta |= KeyEvent.META_META_ON | KeyEvent.META_META_LEFT_ON;
        return meta;
    }

    public boolean isKeyPressed(int code) { return pressedKeys.contains(code); }

    public void keyDown(int code) {
        if (canSend() && pressedKeys.add(code)) sink.key(code, true, getMetaState());
    }

    public void keyUp(int code) {
        int meta = getMetaState();
        if (pressedKeys.remove(code) && isConnected()) sink.key(code, false, meta);
    }

    public void tapKey(int code) { keyDown(code); keyUp(code); }

    public void toggleModifier(int code) {
        if (isKeyPressed(code)) keyUp(code); else keyDown(code);
    }

    public void sendText(String text) {
        if (canSend() && text != null && !text.isEmpty()) sink.text(text);
    }

    private void releaseMouseButtons() {
        if (isConnected()) {
            for (int button : pressedButtons) sink.mouseButton(button, false);
        }
        pressedButtons.clear();
        buttonOwners.clear();
    }

    /** Must run on focus loss, disconnect, display removal, and activity destruction. */
    public void releaseAll() {
        fractionalX = fractionalY = 0;
        releaseMouseButtons();
        for (int code : new HashSet<>(pressedKeys)) keyUp(code);
    }

    @Override public void close() {
        releaseAll();
        active = false;
        closed = true;
    }
}
