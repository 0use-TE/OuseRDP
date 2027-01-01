package com.iiordanov.bVNC;

import android.content.SharedPreferences;
import android.view.KeyEvent;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import java.util.*;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;

@RunWith(RobolectricTestRunner.class)
public class ChordCaptureTest {
    private final ChordCapture capture = new ChordCapture();
    private final List<Integer> sent = new ArrayList<>();
    private final ChordCapture.Sink sink = new ChordCapture.Sink() {
        public void original(KeyEvent key) { sent.add(key.getKeyCode()); }
        public void chord(int[] keys) { for (int key : keys) sent.add(key); }
    };
    private SharedPreferences prefs;
    private final ChordRules.Choice desktop = ChordRules.find((1 << 16) | KEYCODE_D);

    @Before public void setup() {
        prefs = KeyboardRules.prefs(RuntimeEnvironment.getApplication());
        prefs.edit().clear().putBoolean(KeyboardRules.CUSTOM, true).apply();
        ChordRules.save(prefs, desktop, KeyboardRules.LOCAL);
    }

    private boolean key(int device, int action, int code, int repeat) {
        return capture.filter(new KeyEvent(1, 2, action, code, repeat, META_META_ON, device, 1), prefs, sink);
    }

    @Test public void localChordNeverSendsOrphanWindowsKey() {
        assertArrayEquals(new int[]{desktop.id()}, ChordRules.exceptions(prefs));
        assertTrue(key(1, ACTION_DOWN, KEYCODE_META_LEFT, 0));
        assertTrue(key(1, ACTION_DOWN, KEYCODE_D, 0));
        assertTrue(key(1, ACTION_DOWN, KEYCODE_D, 1));
        assertTrue(key(1, ACTION_UP, KEYCODE_META_LEFT, 0));
        assertTrue(key(1, ACTION_UP, KEYCODE_D, 0));
        assertTrue(sent.isEmpty());
    }

    @Test public void forwardsUnmappedPrefixInOrderOnSameKeyboard() {
        assertTrue(key(1, ACTION_DOWN, KEYCODE_META_LEFT, 0));
        assertFalse(key(2, ACTION_DOWN, KEYCODE_E, 0));
        assertTrue(sent.isEmpty());
        assertFalse(key(1, ACTION_DOWN, KEYCODE_E, 0));
        assertEquals(List.of(KEYCODE_META_LEFT), sent);
    }

    @Test public void secondShortcutCanReuseHeldWinAfterLocalAction() {
        key(1, ACTION_DOWN, KEYCODE_META_LEFT, 0);
        key(1, ACTION_DOWN, KEYCODE_D, 0);
        key(1, ACTION_UP, KEYCODE_D, 0);
        assertFalse(key(1, ACTION_DOWN, KEYCODE_E, 0));
        assertEquals(List.of(KEYCODE_META_LEFT), sent);
        assertFalse(key(1, ACTION_UP, KEYCODE_META_LEFT, 0));
    }

    @Test public void replacementRunsOnceAndFocusLossCancelsPendingModifier() {
        ChordRules.save(prefs, desktop, (1 << 16) | KEYCODE_E);
        assertTrue(key(1, ACTION_DOWN, KEYCODE_META_LEFT, 0));
        assertTrue(key(1, ACTION_DOWN, KEYCODE_D, 0));
        assertTrue(key(1, ACTION_DOWN, KEYCODE_D, 1));
        assertTrue(key(2, ACTION_DOWN, KEYCODE_META_LEFT, 0));
        capture.release();
        assertTrue(key(2, ACTION_UP, KEYCODE_META_LEFT, 0));
        assertEquals(List.of(0x15b, 0x45), sent);
    }
}
