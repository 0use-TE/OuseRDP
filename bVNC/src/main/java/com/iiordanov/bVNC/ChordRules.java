package com.iiordanov.bVNC;

import android.content.SharedPreferences;
import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/** Stable ids: DeskKeys modifier bits in the high word, Android key code in the low word. */
public final class ChordRules {
    public record Choice(String name, int id, int[] windows, boolean deskKeys) {}
    public static final List<Choice> choices = new ArrayList<>();
    static {
        add("Win+D", 1, KeyEvent.KEYCODE_D, true, 0x15b, 0x44);
        add("Win+E", 1, KeyEvent.KEYCODE_E, false, 0x15b, 0x45);
        add("Win+Tab", 1, KeyEvent.KEYCODE_TAB, false, 0x15b, 9);
        add("Win+Space", 1, KeyEvent.KEYCODE_SPACE, false, 0x15b, 32);
        add("Alt+Tab", 8, KeyEvent.KEYCODE_TAB, false, 0xa4, 9);
        add("Alt+F4", 8, KeyEvent.KEYCODE_F4, false, 0xa4, 0x73);
        add("Ctrl+Alt+A", 12, KeyEvent.KEYCODE_A, true, 0xa2, 0xa4, 0x41);
        add("Ctrl+Alt+W", 12, KeyEvent.KEYCODE_W, true, 0xa2, 0xa4, 0x57);
        add("Ctrl+Alt+M", 12, KeyEvent.KEYCODE_M, true, 0xa2, 0xa4, 0x4d);
        for (int i = 1; i <= 9; i++)
            add("Win+" + i, 1, KeyEvent.KEYCODE_0 + i, true, 0x15b, 0x30 + i);
    }

    private static void add(String label, int mask, int key, boolean local, int... windows) {
        choices.add(new Choice(label, (mask << 16) | key, windows, local));
    }

    public static String pref(int id) { return "chord:" + id; }
    static int id(KeyEvent event) {
        int mask = (event.isMetaPressed() ? 1 : 0) | (event.isShiftPressed() ? 2 : 0)
                | (event.isCtrlPressed() ? 4 : 0) | (event.isAltPressed() ? 8 : 0);
        return (mask << 16) | event.getKeyCode();
    }

    public static Choice find(int id) {
        for (Choice choice : choices) if (choice.id() == id) return choice;
        return null;
    }

    public static int[] exceptions(SharedPreferences prefs) {
        if (!prefs.getBoolean(KeyboardRules.CUSTOM, false)) return new int[0];
        int[] ids = new int[choices.size()];
        int n = 0;
        for (Choice c : choices)
            if (c.deskKeys() && prefs.getInt(pref(c.id()), 0) == KeyboardRules.LOCAL) ids[n++] = c.id();
        return java.util.Arrays.copyOf(ids, n);
    }

    public static void save(SharedPreferences prefs, Choice source, int target) {
        var edit = prefs.edit();
        int prefixes = 0;
        for (Choice c : choices) {
            int value = c == source ? target : prefs.getInt(pref(c.id()), 0);
            if (value != 0) prefixes |= c.id() >>> 16;
        }
        if (target == 0) edit.remove(pref(source.id()));
        else edit.putInt(pref(source.id()), target);
        edit.putInt("chordPrefixes", prefixes).apply();
    }
}
