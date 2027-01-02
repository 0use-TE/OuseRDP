package com.iiordanov.bVNC;

import android.content.SharedPreferences;
import android.util.Pair;
import android.view.KeyEvent;
import java.util.*;

/** Defer only modifiers that can start a configured shortcut, independently per keyboard. */
final class ChordCapture {
    interface Sink {
        void original(KeyEvent key);
        void chord(int[] keys);
    }
    private final Map<Integer, LinkedHashMap<Integer, KeyEvent>> pending = new HashMap<>();
    private final Set<Pair<Integer, Integer>> consumed = new HashSet<>();
    // A replacement can be followed by an ordinary chord without lifting Win.
    private final Set<Pair<Integer, Integer>> usedModifiers = new HashSet<>();

    boolean filter(KeyEvent e, SharedPreferences prefs, Sink sink) {
        int device = e.getDeviceId(), code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (!down && e.getAction() != KeyEvent.ACTION_UP) return false;
        var key = Pair.create(device, code);
        if (!down && usedModifiers.remove(key)) {
            var keys = pending.get(device);
            if (keys != null) {
                keys.remove(code);
                if (keys.isEmpty()) pending.remove(device);
            }
            return true;
        }
        if (!down && consumed.remove(key)) return true;
        if (down && e.getRepeatCount() > 0 && consumed.contains(key)) return true;
        if (down && e.getRepeatCount() == 0) {
            consumed.remove(key);
            usedModifiers.remove(key);
        }
        if (prefs == null || !prefs.getBoolean(KeyboardRules.CUSTOM, false)) return false;
        int prefixes = prefs.getInt("chordPrefixes", 0);
        if (prefixes == 0) return false;
        int bit = switch (code) {
            case KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> 4;
            case KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> 8;
            case KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> 1;
            default -> 0;
        };
        var held = pending.get(device);
        if (down && (prefixes & bit) != 0 && KeyboardRules.target(prefs, e) == 0) {
            if (e.getRepeatCount() == 0)
                pending.computeIfAbsent(device, ignored -> new LinkedHashMap<>()).put(code, new KeyEvent(e));
            return true;
        }
        if (!down && (held == null || !held.containsKey(code))) return false;
        if (down && bit == 0 && e.getRepeatCount() == 0 && !KeyEvent.isModifierKey(code)) {
            int id = ChordRules.id(e);
            int target = prefs.getInt(ChordRules.pref(id), 0);
            ChordRules.Choice choice = ChordRules.find(target);
            if (target == KeyboardRules.LOCAL || choice != null) {
                if (held != null) for (int modifier : held.keySet())
                    usedModifiers.add(Pair.create(device, modifier));
                consumed.add(key);
                if (choice != null) sink.chord(choice.windows());
                return true;
            }
        }
        if (held != null) {
            pending.remove(device);
            for (KeyEvent modifier : held.values()) {
                usedModifiers.remove(Pair.create(device, modifier.getKeyCode()));
                sink.original(modifier);
            }
        }
        return false;
    }

    void cancel(int device) {
        var held = pending.remove(device);
        if (held != null) for (int code : held.keySet()) {
            var key = Pair.create(device, code);
            usedModifiers.remove(key);
            consumed.add(key);
        }
    }

    void reset() {
        pending.clear();
        consumed.clear();
        usedModifiers.clear();
    }

    void release() {
        if (!pending.isEmpty()) for (int device : new ArrayList<>(pending.keySet())) cancel(device);
    }

    void remove(int device) {
        pending.remove(device);
        for (var it = usedModifiers.iterator(); it.hasNext();) if (it.next().first == device) it.remove();
        for (var it = consumed.iterator(); it.hasNext();) if (it.next().first == device) it.remove();
    }
}
