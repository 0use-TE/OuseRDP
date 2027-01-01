package io.github.ouse.ouserdp;

import android.app.Activity;
import android.content.SharedPreferences;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;

/** Stable action ids. Removing an action from the row does not remove it from the full panel. */
final class SessionTools {
    static final String[] NAMES = {"Win", "Esc", "Tab", "F1–F12", "Alt+Tab", "Alt+F4", "截屏",
            "Ctrl+Alt+Del", "屏幕键盘", "Win+D", "Win+E", "Win+Tab"};
    private static final String DEFAULTS = "0,1,2,3,4,5,6,7,8";
    private final Activity activity;
    private final SharedPreferences prefs;

    SessionTools(Activity activity, SharedPreferences prefs) {
        this.activity = activity;
        this.prefs = prefs;
    }

    static List<Integer> parse(String value) {
        var order = new ArrayList<Integer>();
        for (String part : value.split(",")) {
            try {
                int index = Integer.parseInt(part);
                if (index >= 0 && index < NAMES.length && !order.contains(index)) order.add(index);
            } catch (NumberFormatException ignored) { }
        }
        return order;
    }

    List<Integer> order() { return parse(prefs.getString("tools", DEFAULTS)); }

    void edit() {
        List<Integer> order = order();
        var builder = new MaterialAlertDialogBuilder(activity).setTitle("快捷工具 · 按勾选顺序排列");
        String[] labels = new String[NAMES.length];
        boolean[] checked = new boolean[NAMES.length];
        for (int i=0; i<labels.length; i++) {
            checked[i] = order.contains(i);
            labels[i] = label(i, order);
        }
        builder.setMultiChoiceItems(labels, checked, (dialog, index, selected) -> {
            order.remove(Integer.valueOf(index));
            if (selected) order.add(index);
            for (int i=0; i<labels.length; i++) labels[i] = label(i, order);
            ((androidx.appcompat.app.AlertDialog) dialog).getListView().invalidateViews();
        }).setPositiveButton("保存", (d,w) -> prefs.edit().putString("tools", android.text.TextUtils.join(",", order)).apply())
          .setNeutralButton("恢复默认", (d,w) -> prefs.edit().remove("tools").apply())
          .setNegativeButton("取消", null).show();
    }

    private static String label(int id, List<Integer> order) {
        return (order.contains(id) ? (order.indexOf(id) + 1) + ".  " : "") + NAMES[id];
    }
}
