package com.iiordanov.bVNC;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import android.view.KeyEvent;

/** Only explicit bindings are persisted. Never store typed text or a key history. */
public final class KeyboardRules {
    public static final int DEFAULT = 0, LOCAL = -1;
    public static final String CUSTOM = "custom", SWITCH = "switch";
    private KeyboardRules() {}

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("ouseKeyboardRules", Context.MODE_PRIVATE);
    }

    public static boolean eligible(KeyEvent event) {
        InputDevice device = event.getDevice();
        if (device == null || device.isVirtual()) return false;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_POWER || code == KeyEvent.KEYCODE_SLEEP
                || code == KeyEvent.KEYCODE_WAKEUP || code == KeyEvent.KEYCODE_ENDCALL) return false;
        if (event.isFromSource(InputDevice.SOURCE_KEYBOARD)
                && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return true;
        // Consumer-control interfaces often identify as a separate non-alphabetic device.
        return (android.os.Build.VERSION.SDK_INT >= 29 ? device.isExternal() : device.getVendorId() != 0)
                && (event.isFromSource(InputDevice.SOURCE_KEYBOARD) || special(code)
                    || WindowsKeyCapture.resolveDesktopKey(event) != code);
    }

    static boolean special(int code) {
        return code == KeyEvent.KEYCODE_SYSRQ || code == KeyEvent.KEYCODE_BREAK
                || code == KeyEvent.KEYCODE_SCROLL_LOCK || code == KeyEvent.KEYCODE_INSERT
                || code == KeyEvent.KEYCODE_MOVE_HOME || code == KeyEvent.KEYCODE_MOVE_END
                || code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_PAGE_DOWN;
    }

    public static String id(KeyEvent event) {
        InputDevice d = event.getDevice();
        String device = d == null ? "test" : d.getVendorId() + ":" + d.getProductId() + ":" + d.getName();
        return "key:" + device + ":" + (event.getScanCode() > 0 ? "scan" + event.getScanCode() : "code" + event.getKeyCode());
    }

    public static int target(SharedPreferences prefs, KeyEvent event) {
        return prefs.getBoolean(CUSTOM, false) ? prefs.getInt(id(event), DEFAULT) : DEFAULT;
    }

    public static int detected(KeyEvent event) { return WindowsKeyCapture.resolveDesktopKey(event); }

    public static String name(int code) {
        if (code == LOCAL) return "交给 Android";
        if (code == KeyEvent.KEYCODE_SYSRQ) return "Print Screen";
        if (code == KeyEvent.KEYCODE_META_LEFT) return "Win";
        if (code == KeyEvent.KEYCODE_DEL) return "Backspace";
        if (code == KeyEvent.KEYCODE_FORWARD_DEL) return "Delete";
        if (code == KeyEvent.KEYCODE_MOVE_HOME) return "Home";
        if (code == KeyEvent.KEYCODE_MOVE_END) return "End";
        if (code == DEFAULT) return "自动识别";
        if (code >= KeyEvent.KEYCODE_F13 && code <= KeyEvent.KEYCODE_F24)
            return "F" + (13 + code - KeyEvent.KEYCODE_F13);
        return KeyEvent.keyCodeToString(code).replace("KEYCODE_", "");
    }

    public static String shortcut(Context context) {
        return "Ctrl+Alt+" + name(prefs(context).getInt(SWITCH, KeyEvent.KEYCODE_F12));
    }
}
