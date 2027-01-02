package io.github.ouse.ouserdp;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.iiordanov.bVNC.KeyboardRules;
import com.iiordanov.bVNC.WindowsKeyCaptureService;
import com.iiordanov.bVNC.ChordRules;
import java.util.ArrayList;
import java.util.TreeMap;

public final class KeyboardActivity extends AppCompatActivity implements WindowsKeyCaptureService.Detector {
    private SharedPreferences rules;
    private TextView status;
    private LinearLayout column, saved;
    private MaterialButton bind, detect, toggle;
    private androidx.appcompat.widget.SwitchCompat custom;
    private String selected, label;
    private int heldDevice, heldCode;
    private boolean armed, held;
    private final DeskKeysLink deskKeys = new DeskKeysLink(this);

    private void syncKeyboard() {
        deskKeys.update(!hasWindowFocus() ? DeskKeysLink.RELEASE :
                armed || held ? DeskKeysLink.DETECT : DeskKeysLink.LOCAL);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        syncKeyboard();
    }
    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        rules = KeyboardRules.prefs(this);
        ScrollView scroll = new ScrollView(this);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(20), dp(12), dp(20), dp(24));
        scroll.addView(column);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);
        var bar = new com.google.android.material.appbar.MaterialToolbar(this);
        bar.setTitle("键盘检测与映射");
        bar.setNavigationIcon(R.drawable.ouse_back_icon);
        bar.setNavigationContentDescription("返回");
        bar.setNavigationOnClickListener(v -> finish());
        column.addView(bar);
        custom = new androidx.appcompat.widget.SwitchCompat(this);
        custom.setText("启用自定义映射");
        custom.setMinHeight(dp(52));
        custom.setChecked(rules.getBoolean(KeyboardRules.CUSTOM, false));
        custom.setOnCheckedChangeListener((v, on) -> rules.edit().putBoolean(KeyboardRules.CUSTOM, on).apply());
        column.addView(custom);
        var cooperate = new androidx.appcompat.widget.SwitchCompat(this);
        cooperate.setText("OuseDeskKeys 自动协同");
        cooperate.setMinHeight(dp(52));
        cooperate.setChecked(rules.getBoolean(DeskKeysLink.ENABLED, true));
        cooperate.setOnCheckedChangeListener((v, on) -> {
            rules.edit().putBoolean(DeskKeysLink.ENABLED, on).apply();
            syncKeyboard();
        });
        column.addView(cooperate);
        text("远程键盘或按键检测接管时，配套版本的 DeskKeys 暂停本地快捷键。切回 Android 或离开窗口后恢复。", 15);
        toggle = button(column, KeyboardRules.shortcut(this) + " · 切换键盘", this::chooseSwitch);
        text("请先开启键盘无障碍服务。点检测后按一个外接键盘按键，仅显示本次结果，不记录输入历史。系统或固件截留的按键可能无法检测。", 15);
        status = text("等待检测", 17);
        detect = button(column, "检测一个按键", () -> {
            armed = !armed;
            syncKeyboard();
            selected = null;
            bind.setEnabled(false);
            detect.setText(armed ? "取消检测" : "检测一个按键");
            status.setText(armed ? "请按键，避免输入密码" : "等待检测");
        });
        bind = button(column, "设置映射", () -> chooseTarget(selected, label));
        bind.setEnabled(false);
        button(column, "组合键映射", this::chooseChord);
        button(column, "检查无障碍服务", () -> KeyboardServiceHealth.showRecovery(this));
        text("已保存的映射 · 点击修改或恢复默认", 16);
        saved = new LinearLayout(this);
        saved.setOrientation(LinearLayout.VERTICAL);
        column.addView(saved);
        refresh();
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setPadding(0, dp(14), 0, dp(12));
        t.setText(value);
        column.addView(t);
        return t;
    }

    private MaterialButton button(LinearLayout parent, String title, Runnable action) {
        MaterialButton b = new MaterialButton(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setOnClickListener(v -> action.run());
        parent.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        deskKeys.resume();
        syncKeyboard();
        WindowsKeyCaptureService.listen(this);
    }

    @Override protected void onPause() {
        deskKeys.pause();
        WindowsKeyCaptureService.stopListening(this);
        armed = held = false;
        detect.setText("检测一个按键");
        if (selected == null) status.setText("等待检测");
        super.onPause();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        return KeyboardRules.eligible(e) && inspect(e) || super.dispatchKeyEvent(e);
    }

    @Override public boolean inspect(KeyEvent e) {
        if (!hasWindowFocus()) return false;
        if (held && heldDevice == e.getDeviceId() && heldCode == e.getKeyCode()) {
            if (e.getAction() == KeyEvent.ACTION_UP) { held = false; syncKeyboard(); }
            return true;
        }
        if (!armed || e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0) return false;
        armed = false;
        held = true;
        heldDevice = e.getDeviceId();
        heldCode = e.getKeyCode();
        selected = KeyboardRules.id(e);
        android.view.InputDevice device = e.getDevice();
        label = (device == null ? "外接键盘" : device.getName()) + " · " + KeyEvent.keyCodeToString(heldCode) + " / " + e.getScanCode();
        int target = KeyboardRules.target(rules, e);
        int resolved = KeyboardRules.detected(e);
        String destination = target == KeyboardRules.LOCAL ? "Android"
                : target > 0 ? "Windows · " + KeyboardRules.name(target) : "默认路由";
        status.setText(label + "\n识别为 " + (resolved == 0 ? "未知键" : KeyboardRules.name(resolved))
                + "\n映射目标：" + destination);
        detect.setText("重新检测");
        bind.setEnabled(true);
        return true;
    }

    private void chooseSwitch() {
        String[] names = new String[12];
        for (int i = 0; i < 12; i++) names[i] = "Ctrl+Alt+F" + (i+1);
        new MaterialAlertDialogBuilder(this).setTitle("切换 Windows / Android")
                .setItems(names, (d, i) -> {
                    rules.edit().putInt(KeyboardRules.SWITCH, KeyEvent.KEYCODE_F1 + i).apply();
                    toggle.setText(names[i] + " · 切换键盘");
                }).show();
    }

    private void chooseTarget(String id, String title) {
        ArrayList<Integer> codes = new ArrayList<>();
        for (int code : new int[]{0,-1,KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_META_LEFT,KeyEvent.KEYCODE_TAB,
                KeyEvent.KEYCODE_CTRL_LEFT,KeyEvent.KEYCODE_SHIFT_LEFT,KeyEvent.KEYCODE_ALT_LEFT,
                KeyEvent.KEYCODE_SYSRQ,KeyEvent.KEYCODE_BREAK,KeyEvent.KEYCODE_SCROLL_LOCK,KeyEvent.KEYCODE_INSERT,
                KeyEvent.KEYCODE_FORWARD_DEL,KeyEvent.KEYCODE_DEL,KeyEvent.KEYCODE_MOVE_HOME,KeyEvent.KEYCODE_MOVE_END,
                KeyEvent.KEYCODE_PAGE_UP,KeyEvent.KEYCODE_PAGE_DOWN,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_SPACE})
            codes.add(code);
        for (int i=0; i<24; i++) codes.add(i < 12 ? KeyEvent.KEYCODE_F1 + i : KeyEvent.KEYCODE_F13 + i - 12);
        for (int i=KeyEvent.KEYCODE_A; i<=KeyEvent.KEYCODE_Z; i++) codes.add(i);
        for (int i=KeyEvent.KEYCODE_0; i<=KeyEvent.KEYCODE_9; i++) codes.add(i);
        String[] names = new String[codes.size()];
        for (int i=0; i<names.length; i++) names[i] = KeyboardRules.name(codes.get(i));
        names[0] = "恢复默认（删除映射）";
        new MaterialAlertDialogBuilder(this).setTitle(title).setItems(names, (d,i) -> {
            var edit = rules.edit();
            if (i == 0) edit.remove(id).remove("label:" + id);
            else edit.putInt(id, codes.get(i)).putString("label:" + id, title);
            edit.apply();
            if (i != 0) custom.setChecked(true);
            status.setText(title + "\n" + names[i]);
            refresh();
        }).show();
    }

    private void chooseChord() {
        var choices = ChordRules.choices;
        String[] rows = new String[choices.size()];
        for (int i = 0; i < rows.length; i++) {
            var c = choices.get(i);
            int id = rules.getInt(ChordRules.pref(c.id()), 0);
            var target = ChordRules.find(id);
            rows[i] = c.name() + " → " + (id == -1 ? "DeskKeys" : target == null ? "默认" : target.name());
        }
        new MaterialAlertDialogBuilder(this).setTitle("选择组合键").setItems(rows, (dialog,index) -> {
            var source = choices.get(index);
            var names = new ArrayList<String>();
            var ids = new ArrayList<Integer>();
            names.add("恢复默认"); ids.add(0);
            if (source.deskKeys()) {
                names.add("交给 DeskKeys（需 0.1.12 并开启对应功能）");
                ids.add(-1);
            }
            for (var c : choices) {
                names.add("Windows · " + c.name());
                ids.add(c.id());
            }
            new MaterialAlertDialogBuilder(this).setTitle(source.name()).setItems(names.toArray(new String[0]), (d,i) -> {
                ChordRules.save(rules, source, ids.get(i));
                if (i != 0) custom.setChecked(true);
                status.setText(source.name() + " → " + names.get(i));
                syncKeyboard();
            }).show();
        }).show();
    }

    private void refresh() {
        saved.removeAllViews();
        for (var entry : new TreeMap<>(rules.getAll()).entrySet()) {
            String id = entry.getKey();
            if (!id.startsWith("key:")) continue;
            String source = rules.getString("label:" + id, id);
            button(saved, source + " → " + KeyboardRules.name((Integer) entry.getValue()), () -> chooseTarget(id, source));
        }
    }
}
