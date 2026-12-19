/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import java.util.HashMap;
import java.util.Map;

/** Colour tokens and bundled IBM Plex typefaces for Thor Touch. */
public final class ThorTheme {
    public static final String PREFS = "thor_touch";
    public static final String KEY_THEME = "theme";

    public enum Kind {
        NIGHT("night", "Night"),
        EMBER("ember", "Ember"),
        PAPER("paper", "Paper"),
        MIST("mist", "Mist");

        public final String key;
        public final String label;

        Kind(String key, String label) {
            this.key = key;
            this.label = label;
        }

        static Kind from(String value) {
            for (Kind kind : values()) {
                if (kind.key.equals(value)) return kind;
            }
            return NIGHT;
        }
    }

    public final Kind kind;
    public final int bg;
    public final int ink;
    public final int onInk;
    public final int hostMeta;
    public final int surface;
    public final int surface2;
    public final int surface3;
    public final int key;
    public final int keyFn;
    public final int keyPressed;
    public final int keyFnPressed;
    public final int line;
    public final int lineSoft;
    public final int lineFaint;
    public final int keyBorder;
    public final int text;
    public final int text2;
    public final int text3;
    public final int primary;
    public final int onPrimary;
    public final int primaryContainer;
    public final int onPrimaryContainer;
    public final int error;
    public final int errorContainer;
    public final int ok;

    private ThorTheme(Kind kind, int bg, int ink, int onInk, int hostMeta,
                      int surface, int surface2, int surface3,
                      int key, int keyFn, int keyPressed, int keyFnPressed,
                      int line, int lineSoft, int lineFaint, int keyBorder,
                      int text, int text2, int text3, int primary, int onPrimary,
                      int primaryContainer, int onPrimaryContainer,
                      int error, int errorContainer, int ok) {
        this.kind = kind;
        this.bg = bg;
        this.ink = ink;
        this.onInk = onInk;
        this.hostMeta = hostMeta;
        this.surface = surface;
        this.surface2 = surface2;
        this.surface3 = surface3;
        this.key = key;
        this.keyFn = keyFn;
        this.keyPressed = keyPressed;
        this.keyFnPressed = keyFnPressed;
        this.line = line;
        this.lineSoft = lineSoft;
        this.lineFaint = lineFaint;
        this.keyBorder = keyBorder;
        this.text = text;
        this.text2 = text2;
        this.text3 = text3;
        this.primary = primary;
        this.onPrimary = onPrimary;
        this.primaryContainer = primaryContainer;
        this.onPrimaryContainer = onPrimaryContainer;
        this.error = error;
        this.errorContainer = errorContainer;
        this.ok = ok;
    }

    public static ThorTheme get(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return of(Kind.from(prefs.getString(KEY_THEME, Kind.NIGHT.key)));
    }

    public static ThorTheme of(Kind kind) {
        switch (kind) {
            case EMBER:
                return new ThorTheme(kind, 0xff171914, 0xffe9e0ce, 0xff1a1c17, 0xff625d50,
                        0xff20231c, 0xff2c3026, 0xff3c4134,
                        0xff30342b, 0xff24271f, 0xff3b4035, 0xff30352a,
                        0xff5b5d4e, 0x38ede5d4, 0x21ede5d4, 0x26ede5d4,
                        0xffede5d4, 0xffb6ae9c, 0xff8e8778, 0xfff06a33, 0xff1c130b,
                        0xffede4d2, 0xff1a1c17, 0xffffb4a8, 0xff422620, 0xff82c896);
            case PAPER:
                return new ThorTheme(kind, 0xffefe8d8, 0xff1d221d, 0xfff4eedf, 0xffb8b6a9,
                        0xffe4dccb, 0xffd8cfbc, 0xffc9bfa8,
                        0xfff4eedf, 0xffdbd2bf, 0xffe7d9bc, 0xffcec4ad,
                        0xff25261f, 0x421c1d18, 0x211c1d18, 0x331c1d18,
                        0xff1b1c18, 0xff575a4f, 0xff78796c, 0xffee5b25, 0xff1c130b,
                        0xff1d221d, 0xfff4eedf, 0xffa83322, 0xfff1d7cd, 0xff4f8d64);
            case MIST:
                return new ThorTheme(kind, 0xffe9eff0, 0xff1e3039, 0xffeef7fa, 0xffa3b8c0,
                        0xffdfe7e9, 0xffd3dee1, 0xffc3d1d5,
                        0xfff5fafb, 0xffd6e0e3, 0xffd8e4e7, 0xffc6d5d9,
                        0xff1e2c32, 0x3d1e2c32, 0x1f1e2c32, 0x2e1e2c32,
                        0xff1b282e, 0xff51646c, 0xff75868c, 0xff205f8a, 0xfff4fbff,
                        0xff1e2b31, 0xffeef6f9, 0xffa13a2a, 0xfff1d9d3, 0xff377a63);
            case NIGHT:
            default:
                return new ThorTheme(Kind.NIGHT, 0xff101214, 0xff1b2d3d, 0xffe3e4e7, 0xff9bb4c5,
                        0xff15181b, 0xff1d2125, 0xff272b30,
                        0xff2a2e33, 0xff1d2125, 0xff34383d, 0xff282c31,
                        0xff2b3036, 0x33a3aab2, 0x1fa3aab2, 0x1cb4cfe0,
                        0xffe3e4e7, 0xffa3aab2, 0xff747c84, 0xffa8c7fa, 0xff0b2e4e,
                        0xff1c334a, 0xffd4e4ff, 0xffffb4ab, 0xff3c1e1c, 0xff7bda9a);
        }
    }

    private static final Map<String, Typeface> FONTS = new HashMap<>();

    private static Typeface font(Context context, String name, int fallbackStyle) {
        synchronized (FONTS) {
            Typeface cached = FONTS.get(name);
            if (cached != null) return cached;
            Typeface typeface;
            try {
                typeface = Typeface.createFromAsset(context.getApplicationContext().getAssets(),
                        "fonts/" + name);
            } catch (RuntimeException missing) {
                typeface = Typeface.create("sans-serif", fallbackStyle);
            }
            FONTS.put(name, typeface);
            return typeface;
        }
    }

    public Typeface sans(Context context) { return font(context, "IBMPlexSans-Regular.ttf", Typeface.NORMAL); }
    public Typeface sansMedium(Context context) { return font(context, "IBMPlexSans-Medium.ttf", Typeface.NORMAL); }
    public Typeface sansSemiBold(Context context) { return font(context, "IBMPlexSans-SemiBold.ttf", Typeface.BOLD); }
    public Typeface mono(Context context) { return font(context, "IBMPlexMono-Regular.ttf", Typeface.NORMAL); }
    public Typeface monoMedium(Context context) { return font(context, "IBMPlexMono-Medium.ttf", Typeface.NORMAL); }
    public Typeface monoSemiBold(Context context) { return font(context, "IBMPlexMono-SemiBold.ttf", Typeface.BOLD); }
}
