package io.github.ouse.ouserdp;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Build;
import android.view.Gravity;
import android.view.PointerIcon;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.graphics.Rect;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.iiordanov.bVNC.KeyboardRules;
import android.widget.TextView;
import android.view.View;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.iiordanov.bVNC.Constants;

import com.iiordanov.bVNC.RemoteCanvasActivity;
import com.iiordanov.bVNC.WindowsKeyCaptureService;
import com.iiordanov.bVNC.input.NativeTouchInput;
import com.iiordanov.bVNC.input.CapturedMouse;
import com.iiordanov.bVNC.input.RemoteRdpPointer;
import com.undatech.opaque.RdpCommunicator;

public final class SessionActivity extends RemoteCanvasActivity {
    private ImageButton controls;
    private final TouchpadGesture pad = new TouchpadGesture();
    private boolean switchingTask, swallowNavigationTouch;
    private final Runnable finishTaskSwipe = () -> {
        if (!switchingTask) return;
        switchingTask = false;
        if (hasWindowFocus() && !isFinishing()) previousApp();
    };

    private void previousApp() {
        if (!moveTaskToBack(true) && !WindowsKeyCaptureService.showAndroidOverview(this))
            android.widget.Toast.makeText(this, "系统未允许切换应用", android.widget.Toast.LENGTH_SHORT).show();
    }

    private void padAction(int fingers, TouchpadGesture.Action action) {
        String target = fingers == 3 ? options().getString("ousePadThree", "android")
                : options().getString("ousePadFour", "windows");
        if ("windows".equals(target)) {
            switch (action) {
                case LEFT, RIGHT -> gesture("switch", action == TouchpadGesture.Action.RIGHT);
                case UP -> gesture("tasks", false);
                case DOWN -> chord(0x15B, 0x44);
            }
        } else if ("android".equals(target)) {
            releaseRemoteInputs();
            switch (action) {
                case LEFT, RIGHT -> {
                    switchingTask = true;
                    if (WindowsKeyCaptureService.switchAndroidTask(this, action == TouchpadGesture.Action.RIGHT)) {
                        // If the launcher did not take focus, fall back to the previous app.
                        sessionHandler.postDelayed(finishTaskSwipe, 650);
                    } else {
                        switchingTask = false;
                        previousApp();
                    }
                }
                case UP -> {
                    if (!WindowsKeyCaptureService.showAndroidOverview(this))
                        android.widget.Toast.makeText(this, "请启用 OuseRDP 无障碍服务以打开最近任务", android.widget.Toast.LENGTH_SHORT).show();
                }
                case DOWN -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (android.content.ActivityNotFoundException unavailable) { previousApp(); }
                }
            }
        }
    }

    private void cancelTaskSwipe() {
        switchingTask = false;
        sessionHandler.removeCallbacks(finishTaskSwipe);
    }

    private final CapturedMouse mouse = new CapturedMouse();
    private boolean resumed, mouseRequested;
    private float wheelRate;
    private final Runnable mouseMenu = this::showControls;
    private final Runnable requestMouse = () -> syncMouse();

    private boolean wantsMouse() {
        return resumed && hasWindowFocus() && profile != null && profile.getBoolean("captureMouse", false)
                && connectionStatus != null && connectionStatus.getVisibility() == View.GONE
                && (panel == null || !panel.isShowing())
                && !WindowsKeyCaptureService.isAndroidKeyboardMode(this)
                && rdp() != null && rdp().isInNormalProtocol();
    }

    private void syncMouse() {
        if (Build.VERSION.SDK_INT < 26 || getCanvas() == null) return;
        if (!wantsMouse()) { releaseMouse(); return; }
        if (mouseRequested || getCanvas().hasPointerCapture()) return;
        if (!getCanvas().requestFocus()) return;
        mouseRequested = true;
        getCanvas().requestPointerCapture();
    }

    private void releaseMouse() {
        if (Build.VERSION.SDK_INT < 26 || getCanvas() == null) return;
        if (mouseRequested || getCanvas().hasPointerCapture()) {
            mouseRequested = false;
            getCanvas().releasePointerCapture();
            clearMouse();
        }
    }

    private void clearMouse() {
        pad.reset();
        mouse.reset();
        if (getRemoteConnection() != null && getRemoteConnection().getPointer() instanceof RemoteRdpPointer p)
            p.cancelHeldButtons();
    }

    @Override public void onPointerCaptureChanged(boolean captured) {
        super.onPointerCaptureChanged(captured);
        mouseRequested = false;
        if (!captured) clearMouse();
        else if (!wantsMouse()) releaseMouse();
    }

    private boolean capturedMotion(MotionEvent event) {
        if (!wantsMouse() || !(getRemoteConnection().getPointer() instanceof RemoteRdpPointer pointer)) return true;
        if (nativeTouch.isActive()) nativeTouch.cancel();
        getCanvas().setNativeTouchMode(false);
        if (switchingTask) return true;
        var action = pad.handle(event, getCanvas().getWidth(), getCanvas().getHeight());
        if (action != TouchpadGesture.Action.PASS) {
            if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() == 2) {
                pointer.cancelHeldButtons();
                mouse.reset();
            }
            if (action == TouchpadGesture.Action.SCROLL)
                mouse.scrollPad(pointer, pad.scroll() * wheelRate, event.getMetaState());
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                int fingers = pad.fingers();
                pad.reset();
                if (action != TouchpadGesture.Action.HOLD) padAction(fingers, action);
            }
            return true;
        }
        boolean handled = mouse.handle(event, pointer, getCanvas().getZoomFactor(), getCanvas().getImageWidth(),
                getCanvas().getImageHeight(), wheelRate, mouseMenu);
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) getCanvas().movePanToMakePointerVisible();
        return handled;
    }

    private SessionPerformance performance;
    private SessionControlsPosition position;
    private SessionTools tools;
    private final AdaptiveDisplay adaptive = new AdaptiveDisplay();
    private android.content.SharedPreferences profile;
    private boolean guardTouch, ignoreFinger, adapt;
    private final Rect area = new Rect(), buttonArea = new Rect();
    private final int[] location = new int[2];
    private boolean preferNative, three, compatibleGesture, invalidGesture;
    private float threeX, threeY, dx, dy;
    private long threeTime;
    private int fingerId;
    private androidx.appcompat.app.AlertDialog panel;
    private android.content.SharedPreferences options() {
        return getSharedPreferences(Constants.generalSettingsTag, MODE_PRIVATE);
    }
    private NativeTouchInput nativeTouch;
    private TextView connectionStatus;
    private final DeskKeysLink deskKeys = new DeskKeysLink(this);

    private void syncKeyboard() {
        RdpCommunicator backend = rdp();
        deskKeys.update(DeskKeysLink.route(hasWindowFocus(), backend != null && backend.isInNormalProtocol(),
                WindowsKeyCaptureService.isAndroidKeyboardMode(this)));
    }

    private TextView keyboardStatus;
    private KeyboardServiceMonitor keyboardHealth;
    private final Handler sessionHandler = new Handler(Looper.getMainLooper());
    private RdpCommunicator attachedBackend;
    private DisplayResizeController displayResize;
    private boolean sessionVisible;
    private ImageClipboardController imageClipboard;
    private androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> imagePicker;
    private RdpCommunicator imageTarget;
    private long imageTargetSession;
    private android.hardware.input.InputManager inputDevices;
    private final android.hardware.input.InputManager.InputDeviceListener deviceListener = new android.hardware.input.InputManager.InputDeviceListener() {
        public void onInputDeviceAdded(int id) {}
        public void onInputDeviceChanged(int id) {}
        public void onInputDeviceRemoved(int id) { pad.reset(); mouse.reset(); releaseRemoteInputs(); if (nativeTouch != null) nativeTouch.cancel(); }
    };
    private final Runnable attachSession = new Runnable() {
        @Override public void run() {
            if (!sessionVisible || isFinishing() || isDestroyed() || profile == null) return;
            RdpCommunicator backend = rdp();
            if (backend == null) { sessionHandler.postDelayed(this, 250); return; }
            attachedBackend = backend;
            updatePerformance();
            backend.setSessionVisible(sessionVisible);
            updateDisplay();
            if (getSharedPreferences(Constants.generalSettingsTag, Context.MODE_PRIVATE).getBoolean("ouseBackgroundConnection", true)) {
                try { RdpKeepAliveService.attach(SessionActivity.this, backend); }
                catch (RuntimeException error) { android.util.Log.e("OuseSession", "Unable to start foreground session", error); RdpKeepAliveService.detach(SessionActivity.this, backend); backend.setConnectionStateListener(SessionActivity.this::showConnectionState); }
            } else {
                RdpKeepAliveService.detach(SessionActivity.this, backend);
                backend.setConnectionStateListener(SessionActivity.this::showConnectionState);
            }
        }
    };

    static String stateText(RdpCommunicator.ConnectionState state, int attempt, int delay) {
        return switch (state) {
            case CONNECTED -> "已连接";
            case CONNECTING -> "正在连接远程桌面";
            case WAITING_FOR_NETWORK -> "等待网络恢复";
            case RECONNECTING -> delay > 0 ? "连接中断，" + Math.max(1, delay / 1000) + " 秒后重连（" + attempt + "/8）" : "正在重新连接（" + attempt + "/8）";
            case RETRY_FAILED -> "暂时无法连接，点击此处重试";
            case AUTHENTICATION_FAILED -> "账号或登录权限有误，请返回修改电脑配置";
            case SERVER_ENDED -> "远端已结束此会话，点击重新连接";
            case DISCONNECTED -> "连接已结束，点击返回电脑列表";
        };
    }
    void showConnectionState(RdpCommunicator.ConnectionState state, int attempt, int delay) {
        if (isDestroyed() || connectionStatus == null) return;
        if (state != RdpCommunicator.ConnectionState.CONNECTED) {
            cancelTaskSwipe();
            adaptive.reset();
            if (state == RdpCommunicator.ConnectionState.RECONNECTING
                    || state == RdpCommunicator.ConnectionState.WAITING_FOR_NETWORK)
                getCanvas().holdRecoveryFrame();
            if (nativeTouch != null) nativeTouch.cancel();
            releaseRemoteInputs();
        }
        if (state == RdpCommunicator.ConnectionState.CONNECTED && displayResize != null) {
            getCanvas().recoveryConnected();
            String profile = getIntent().getStringExtra("ouseProfile");
            if (profile != null) getSharedPreferences("ouseProfiles", MODE_PRIVATE).edit()
                    .putLong("time:" + profile, System.currentTimeMillis()).apply();
            displayResize.reconnect();
            updateDisplay();
        }
        if (state == RdpCommunicator.ConnectionState.CONNECTED) syncKeyboard();
        else deskKeys.update(DeskKeysLink.route(hasWindowFocus(), false, false));
        connectionStatus.setText(stateText(state, attempt, delay));
        connectionStatus.setVisibility(state == RdpCommunicator.ConnectionState.CONNECTED ? View.GONE : View.VISIBLE);
        syncMouse();
    }

    private RdpCommunicator rdp() {
        return getRemoteConnection() != null && getRemoteConnection().getRfbConn() instanceof RdpCommunicator rdp ? rdp : null;
    }

    @Override
    protected boolean usesCompactSessionUi() {
        return true;
    }

    @Override
    protected boolean capturesExtendedShortcuts() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra("ouseProfile");
        String suffix = id == null ? "default" : java.util.UUID.nameUUIDFromBytes(
                id.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        profile = getSharedPreferences("ouseSession_" + suffix, MODE_PRIVATE);
        tools = new SessionTools(this, profile);
        imageClipboard = new ImageClipboardController(this, message -> {
            if (!isFinishing() && !isDestroyed()) android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
        });
        imagePicker = registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(), uri -> {
            RdpCommunicator target = imageTarget;
            long instance = imageTargetSession;
            imageTarget = null; imageTargetSession = 0;
            if (uri == null) return;
            if (target == null || target != rdp() || instance == 0 || target.clipboardSession() != instance) {
                android.widget.Toast.makeText(this, R.string.ouse_image_connection_changed, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            imageClipboard.copy(uri, target, instance);
        });
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { showControls(); }
        });
        keyboardHealth = new KeyboardServiceMonitor(this);
        nativeTouch = new NativeTouchInput(new NativeTouchInput.Sink() {
            public boolean ready() { RdpCommunicator rdp = rdp(); return rdp != null && rdp.isNativeTouchReady(); }
            public void send(int action, int id, int x, int y) { RdpCommunicator rdp = rdp(); if (rdp != null) rdp.writeTouchEvent(action, id, x, y); }
            public void cancel() { RdpCommunicator rdp = rdp(); if (rdp != null) rdp.cancelTouches(); }
        });
        displayResize = new DisplayResizeController(sessionHandler, new DisplayResizeController.Target() {
            public boolean ready() { RdpCommunicator backend = rdp(); return backend != null && backend.isDisplayControlReady(); }
            public void resize(int width, int height, int scale) { RdpCommunicator backend = rdp(); if (backend != null) { releaseRemoteInputs(); nativeTouch.cancel(); backend.requestDesktopSize(width, height, scale); } }
        });
        getCanvas().addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) updateDisplay();
        });
        if (Build.VERSION.SDK_INT >= 26)
            getCanvas().setOnCapturedPointerListener((v, event) -> capturedMotion(event));
        inputDevices = (android.hardware.input.InputManager) getSystemService(INPUT_SERVICE);
        inputDevices.registerInputDeviceListener(deviceListener, sessionHandler);
        FrameLayout canvas = (FrameLayout) getCanvas().getParent();
        controls = new ImageButton(this);
        controls.setImageResource(R.drawable.ouse_settings_icon);
        controls.setContentDescription(getString(R.string.ouse_settings));
        controls.setFocusable(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon hidden = PointerIcon.getSystemIcon(this, PointerIcon.TYPE_NULL);
            getWindow().getDecorView().setPointerIcon(hidden);
            canvas.setPointerIcon(hidden);
            getCanvas().setPointerIcon(hidden);
            controls.setPointerIcon(hidden);
        }

        GradientDrawable background = new GradientDrawable();
        background.setColor(0xCC172231);
        background.setCornerRadius(dp(22));
        controls.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), background, null));
        controls.setContentDescription("会话控制，拖动吸边，长按切换键盘");
        controls.setOnClickListener(view -> showControls());
        controls.setOnLongClickListener(view -> { toggleRouting(); return true; });

        canvas.addView(controls, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START));
        position = new SessionControlsPosition(canvas, controls, dp(12));
        connectionStatus = new TextView(this);
        connectionStatus.setTextSize(15);
        connectionStatus.setTextColor(0xFFFFFFFF);
        connectionStatus.setBackgroundColor(0xE6172231);
        connectionStatus.setPadding(dp(18), dp(10), dp(18), dp(10));
        connectionStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        connectionStatus.setText("正在连接远程桌面");
        connectionStatus.setOnClickListener(view -> {
            RdpCommunicator backend = rdp();
            if (backend == null) return;
            if (backend.isAuthenticationFailure() || backend.isClosed()) { finish(); return; }
            backend.retryConnectionNow();
        });
        canvas.addView(connectionStatus, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        keyboardStatus = new TextView(this);
        keyboardStatus.setTextSize(20);
        keyboardStatus.setTextColor(0xFFFFFFFF);
        keyboardStatus.setBackgroundColor(0xE6172231);
        keyboardStatus.setPadding(dp(20), dp(12), dp(20), dp(12));
        keyboardStatus.setText("键盘：安卓 · Ctrl+Alt+F12 返回 Windows");
        keyboardStatus.setVisibility(View.GONE);
        canvas.addView(keyboardStatus, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        TextView metrics = new TextView(this);
        metrics.setTextColor(0xFFFFFFFF);
        metrics.setTextSize(13);
        metrics.setBackgroundColor(0xD9172231);
        metrics.setPadding(dp(10), dp(6), dp(10), dp(6));
        metrics.setVisibility(View.GONE);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        params.bottomMargin = dp(68);
        params.leftMargin = dp(12);
        canvas.addView(metrics, params);
        performance = new SessionPerformance(metrics, getCanvas(), new SessionPerformance.Listener() {
            public void probe(int ms) {
                if (adapt && adaptive.sample(ms)) updateDisplay();
            }
            public String keyboard() { return mode() + " · " + deskKeys.status(); }
        });
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 190);
    }

    private void updatePerformance() {
        if (performance == null) return;
        RdpCommunicator backend = rdp();
        if (backend != null) backend.mergeDragMoves(profile.getBoolean("mergeDrag", false));
        boolean show = profile.getBoolean("stats", options().getBoolean("ousePerformance", false));
        if (sessionVisible && (show || adapt)) performance.start(backend, show, profile.getBoolean("detail", false));
        else performance.stop();
    }

    private void toggleRouting() {
        WindowsKeyCaptureService.route(this, !WindowsKeyCaptureService.isAndroidKeyboardMode(this));
        android.widget.Toast.makeText(this, mode(), android.widget.Toast.LENGTH_SHORT).show();
    }

    private String mode() {
        if (WindowsKeyCaptureService.isAndroidKeyboardMode(this)) return "键盘 · Android";
        return KeyboardRules.prefs(this).getBoolean(KeyboardRules.CUSTOM, false) ? "键盘 · 自定义" : "键盘 · Windows";
    }

    private void chooseRouting() {
        new MaterialAlertDialogBuilder(this).setTitle("键盘路由 · " + deskKeys.status())
                .setItems(new String[]{"Windows", "Android", "自定义映射", "检测与编辑映射"}, (d,i) -> {
                    if (i == 3) { startActivity(new Intent(this, KeyboardActivity.class)); return; }
                    if (i != 1) KeyboardRules.prefs(this).edit().putBoolean(KeyboardRules.CUSTOM, i == 2).apply();
                    WindowsKeyCaptureService.route(this, i == 1);
                    if (i == 2 && !WindowsKeyCaptureService.isConnected())
                        KeyboardServiceHealth.showRecovery(this);
                }).show();
    }

    private void chord(int... keys) {
        RdpCommunicator backend = rdp();
        if (backend == null || !backend.isInNormalProtocol()) return;
        releaseRemoteInputs();
        backend.sendShortcut(keys);
    }

    private void buttons(LinearLayout parent, Object... items) {
        LinearLayout row = new LinearLayout(this);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < items.length; i += 2) {
            MaterialButton button = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            button.setAllCaps(false);
            button.setMinWidth(0);
            button.setTextSize(14);
            button.setPadding(dp(3), dp(8), dp(3), dp(8));
            button.setText((String) items[i]);
            Runnable action = (Runnable) items[i+1];
            button.setEnabled(action != null);
            button.setOnClickListener(v -> { panel.dismiss(); action.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(button, lp);
        }
    }

    private void showControls() {
        if (panel != null && panel.isShowing()) return;
        releaseMouse();
        if (nativeTouch != null) nativeTouch.cancel();
        releaseRemoteInputs();
        RdpCommunicator backend = rdp();
        boolean live = backend != null && backend.isInNormalProtocol();
        boolean stats = profile.getBoolean("stats", options().getBoolean("ousePerformance", false));
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(8), dp(16), dp(12));
        scroll.addView(column);
        TextView state = new TextView(this);
        state.setTextSize(14);
        state.setPadding(dp(4), 0, 0, dp(10));
        state.setText((live ? "已连接" : "未连接") + "  ·  " +
                (preferNative && live && backend.isNativeTouchReady() ? "原生触摸" : "兼容手势")
                + "\n" + KeyboardRules.shortcut(this) + " 或长按悬浮球切换键盘");
        column.addView(state);
        if (KeyboardServiceHealth.state(this) == KeyboardServiceHealth.State.UNAVAILABLE)
            buttons(column, "键盘服务异常 · 查看恢复方法", (Runnable) () -> KeyboardServiceHealth.showRecovery(this));
        if (Build.VERSION.SDK_INT >= 26) {
            boolean lock = profile.getBoolean("captureMouse", false);
            state.append("\n锁定后，右键和中键同时按下可打开此面板");
            buttons(column, lock ? "取消鼠标锁定" : "锁定鼠标，防止误触上下系统栏", (Runnable) () -> {
                profile.edit().putBoolean("captureMouse", !lock).apply();
                sessionHandler.post(requestMouse);
                if (!lock) android.widget.Toast.makeText(this,
                        "远程模式下生效，右键和中键同时按下可打开控制面板", android.widget.Toast.LENGTH_LONG).show();
            });
        }
        buttons(column, mode(), (Runnable) this::chooseRouting, preferNative ? "切换到鼠标" : "优先原生触摸", (Runnable) () -> {
            preferNative = !preferNative;
            profile.edit().putBoolean("native", preferNative).apply();
            getCanvas().setNativeTouchMode(false);
        });
        if (live) {
            var order = tools.order();
            for (int i = 0; i < order.size(); i += 3) {
                var row = new java.util.ArrayList<Object>();
                for (int n = i; n < Math.min(i + 3, order.size()); n++) {
                    int id = order.get(n);
                    row.add(SessionTools.NAMES[id]);
                    row.add((Runnable) () -> runTool(id));
                }
                buttons(column, row.toArray());
            }
        }
        buttons(column, "自定义工具", (Runnable) tools::edit, "此电脑偏好", (Runnable) this::preferences,
                "分辨率", (Runnable) this::resolution);
        Runnable copy = live && backend.canCopyImage() && !imageClipboard.busy() ? () -> pickImage(backend) : null;
        buttons(column, "共享文件夹", (Runnable) () -> startActivity(new Intent(this, SharedFolderActivity.class)),
                "发送图片", copy);
        buttons(column, stats ? "关闭性能浮层" : "开启性能浮层", (Runnable) () -> {
            profile.edit().putBoolean("stats", !stats).apply();
            updatePerformance();
        }, "显示与设置", (Runnable) () -> startActivity(new Intent(this, SettingsActivity.class)));
        Runnable retry = backend != null && !live && !backend.isAuthenticationFailure() && !backend.isClosed()
                ? backend::retryConnectionNow : null;
        buttons(column, "立即重连", retry, "断开连接", (Runnable) this::finish);
        panel = new MaterialAlertDialogBuilder(this).setTitle("会话控制").setView(scroll)
                .setNegativeButton("返回桌面", null).show();
    }

    private void runTool(int id) {
        switch (id) {
            case 0 -> chord(0x15B);
            case 1 -> chord(27);
            case 2 -> chord(9);
            case 3 -> functionKeys();
            case 4 -> chord(0xA4, 9);
            case 5 -> sendRemoteAltF4();
            case 6 -> chord(0x12C);
            case 7 -> chord(0xA2, 0xA4, 0x12E);
            case 8 -> showRemoteWindowsKeyboard();
            case 9 -> chord(0x15B, 0x44);
            case 10 -> chord(0x15B, 0x45);
            case 11 -> chord(0x15B, 9);
        }
    }

    private void preferences() {
        String[] keys = {"mergeDrag", "touchGuard", "tuck", "detail", "adaptive", "refresh"};
        String[] names = {"合并拖动轨迹（绘图时关闭）", "屏蔽手指触摸远程桌面", "悬浮球闲置 4 秒后半隐藏",
                "显示详细性能数据", "弱网自动降低分辨率（需动态分辨率）", "请求屏幕高刷新率"};
        boolean[] selected = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) selected[i] = profile.getBoolean(keys[i], false);
        new MaterialAlertDialogBuilder(this).setTitle("此电脑的会话偏好")
                .setMultiChoiceItems(names, selected, (d,i,on) -> selected[i] = on)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d,w) -> {
                    var editor = profile.edit();
                    for (int i=0; i<keys.length; i++) editor.putBoolean(keys[i], selected[i]);
                    if (selected[3]) editor.putBoolean("stats", true);
                    editor.apply();
                    applyPreferences();
                    updatePerformance();
                    updateDisplay();
                }).show();
    }

    private void resolution() {
        int[] limits = {0, 1920, 2560, -1};
        int limit = profile.getInt("edge", 0), current = 0;
        for (int i = 0; i < limits.length; i++) if (limits[i] == limit) current = i;
        String[] sizes = {"跟随全局", "最长边 1920", "最长边 2560", "原始尺寸"};
        if (!options().getBoolean("ouseDynamicResolution", true)) {
            new MaterialAlertDialogBuilder(this).setTitle("动态分辨率已关闭")
                    .setMessage("在显示设置中开启动态分辨率后，可为此电脑单独调整。")
                    .setPositiveButton("打开设置", (dialog, i) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("取消", null).show();
            return;
        }
        new MaterialAlertDialogBuilder(this).setTitle("此电脑的分辨率上限")
                .setSingleChoiceItems(sizes, current, (dialog, i) -> {
                    profile.edit().putInt("edge", limits[i]).apply();
                    dialog.dismiss();
                    updateDisplay();
                }).show();
    }

    private void applyPreferences() {
        preferNative = profile.getBoolean("native", options().getBoolean("ouseNative", true));
        guardTouch = profile.getBoolean("touchGuard", false);
        position.setAutoHide(profile.getBoolean("tuck", false));
        adapt = profile.getBoolean("adaptive", false) && options().getBoolean("ouseDynamicResolution", true);
        if (!adapt) adaptive.reset();
        var attributes = getWindow().getAttributes();
        float rate = 0;
        if (profile.getBoolean("refresh", false)) {
            for (float candidate : getWindowManager().getDefaultDisplay().getSupportedRefreshRates())
                rate = Math.max(rate, candidate);
        }
        if (attributes.preferredRefreshRate != rate) {
            attributes.preferredRefreshRate = rate;
            getWindow().setAttributes(attributes);
        }
    }

    private void functionKeys() {
        String[] names = new String[12];
        for (int i=0; i<12; i++) names[i] = "F" + (i+1);
        new MaterialAlertDialogBuilder(this).setTitle("发送功能键").setItems(names,
                (d,i) -> chord(0x70 + i)).show();
    }

    private void pickImage(RdpCommunicator rdp) {
        imageTarget = rdp;
        imageTargetSession = rdp.clipboardSession();
        releaseRemoteInputs();
        try {
            imagePicker.launch(new androidx.activity.result.PickVisualMediaRequest.Builder()
                    .setMediaType(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        } catch (android.content.ActivityNotFoundException error) {
            imageTarget = null;
            imageTargetSession = 0;
            android.widget.Toast.makeText(this, R.string.ouse_image_picker_failed, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void gesture(String action, boolean reverse) {
        switch (action) {
            case "keyboard" -> showRemoteWindowsKeyboard();
            case "tasks" -> chord(0x15B, 9);
            case "switch" -> {
                if (reverse) chord(0xA4, 0xA0, 9);
                else chord(0xA4, 9);
            }
            case "panel" -> showControls();
        }
    }

    private boolean threeFingers(MotionEvent e) {
        int action = e.getActionMasked();
        if (!three && action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 3) {
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            three = true;
            invalidGesture = false;
            threeTime = e.getEventTime();
            fingerId = e.getPointerId(0);
            threeX = e.getX();
            threeY = e.getY();
            dx = dy = 0;
        }
        if (!three) return false;
        if (e.getPointerCount() > 3) invalidGesture = true;
        int index = e.findPointerIndex(fingerId);
        if (index >= 0 && e.getPointerCount() == 3) {
            dx = e.getX(index) - threeX;
            dy = e.getY(index) - threeY;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            three = false;
            if (action == MotionEvent.ACTION_UP && !invalidGesture) {
                long duration = e.getEventTime() - threeTime;
                if (duration < 850 && Math.abs(dx) > dp(64) && Math.abs(dx) > 2 * Math.abs(dy))
                    gesture(options().getString("ouseThreeSwipe", "switch"), dx > 0);
                else if (duration < 350 && Math.hypot(dx,dy) < dp(18))
                    gesture(options().getString("ouseThreeTap", "keyboard"), false);
            }
        }
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Never let a navigation swipe rejected by System UI become a Windows drag.
        if (event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) swallowNavigationTouch = switchingTask;
            if (swallowNavigationTouch) return true;
        }
        if (nativeTouch != null && getCanvas() != null) {
            boolean finger = event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                    && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER;
            if (finger) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    int x = (int) event.getRawX(), y = (int) event.getRawY();
                    boolean inside = getCanvas().getGlobalVisibleRect(area) && area.contains(x, y)
                            && !(controls != null && controls.getGlobalVisibleRect(buttonArea) && buttonArea.contains(x, y));
                    ignoreFinger = guardTouch && inside && !connectionStatus.isShown();
                    three = false;
                    compatibleGesture = inside && !connectionStatus.isShown();
                }
                if (ignoreFinger) {
                    if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL)
                        ignoreFinger = false;
                    return true;
                }
                if (nativeTouch.isActive() || (preferNative && event.getActionMasked() == MotionEvent.ACTION_DOWN && compatibleGesture)) {
                    getCanvas().getLocationOnScreen(location);
                    MotionEvent local = MotionEvent.obtain(event);
                    local.offsetLocation(event.getRawX() - event.getX() - location[0], event.getRawY() - event.getY() - location[1]);
                    RdpCommunicator rdp = rdp();
                    boolean handled = rdp != null && nativeTouch.onTouch(local, getCanvas().getZoomFactor(),
                            getCanvas().getAbsX(), getCanvas().getAbsY(), rdp.framebufferWidth(), rdp.framebufferHeight());
                    local.recycle();
                    if (handled) { compatibleGesture = false; getCanvas().setNativeTouchMode(true); return true; }
                }
                if (compatibleGesture && threeFingers(event)) return true;
            } else if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                nativeTouch.cancel();
                getCanvas().setNativeTouchMode(false);
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (getCanvas() != null && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (nativeTouch != null) nativeTouch.cancel();
            getCanvas().setNativeTouchMode(false);
        }
        return super.dispatchGenericMotionEvent(event);
    }

    private void updateDisplay() {
        if (getCanvas() == null || displayResize == null || profile == null) return;
        int width = getCanvas().getWidth(), height = getCanvas().getHeight();
        RdpCommunicator backend = rdp();
        if (backend != null) backend.recordViewport(width, height);
        if (width < 200 || height < 200) return;
        var display = com.iiordanov.bVNC.OuseDesktopPreferences.forSession(this, width, height,
                profile.getInt("edge", 0), adaptive.reduced());
        displayResize.update(display.width, display.height, display.scale);
    }

    @Override protected void onStart() {
        super.onStart();
        sessionVisible = true;
        if (getCanvas() != null) getCanvas().setRenderingEnabled(true);
        if (displayResize != null && getSharedPreferences(Constants.generalSettingsTag, MODE_PRIVATE).getBoolean("ouseDynamicResolution", true)) displayResize.start();
        RdpCommunicator backend = rdp();
        if (backend != null) { backend.setSessionVisible(true); RdpKeepAliveService.setVisible(backend, true); }
    }

    @Override protected void onStop() {
        sessionVisible = false;
        sessionHandler.removeCallbacks(attachSession);
        if (performance != null) performance.stop();
        if (displayResize != null) displayResize.stop();
        if (getCanvas() != null) getCanvas().setRenderingEnabled(false);
        RdpCommunicator backend = rdp();
        if (backend != null) { backend.setSessionVisible(false); RdpKeepAliveService.setVisible(backend, false); }
        super.onStop();
    }

    @Override
    protected void onPause() {
        resumed = false;
        cancelTaskSwipe();
        releaseMouse();
        deskKeys.pause();
        if (keyboardHealth != null) keyboardHealth.stop();
        if (nativeTouch != null) nativeTouch.cancel();
        compatibleGesture = three = false;
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        wheelRate = com.iiordanov.bVNC.OuseDesktopPreferences.scrollRate(this);
        deskKeys.resume();
        applyPreferences();
        onKeyboardRoutingChanged(WindowsKeyCaptureService.isAndroidKeyboardMode(this));
        if (keyboardHealth != null) keyboardHealth.start();
        if (displayResize != null) {
            if (getSharedPreferences(Constants.generalSettingsTag, MODE_PRIVATE).getBoolean("ouseDynamicResolution", true)) displayResize.start();
            else displayResize.stop();
        }
        updateDisplay();
        sessionHandler.removeCallbacks(attachSession);
        sessionHandler.post(attachSession);
    }

    @Override protected void onKeyboardRoutingChanged(boolean androidMode) {
        syncKeyboard();
        syncMouse();
        if (keyboardStatus != null) {
            keyboardStatus.setText("键盘：Android · " + KeyboardRules.shortcut(this) + " 返回 Windows");
            keyboardStatus.setVisibility(androidMode ? View.VISIBLE : View.GONE);
        }
    }

    @Override protected boolean keepConnectionAfterActivityDestroyed() {
        return !isFinishing() && attachedBackend != null && RdpKeepAliveService.owns(attachedBackend);
    }

    @Override protected void onDestroy() {
        if (panel != null) panel.dismiss();
        if (imageClipboard != null) imageClipboard.close();
        imageTarget = null;
        if (inputDevices != null) inputDevices.unregisterInputDeviceListener(deviceListener);
        if (displayResize != null) displayResize.stop();
        if (keyboardHealth != null) keyboardHealth.stop();
        sessionHandler.removeCallbacksAndMessages(null);
        if (attachedBackend != null && isFinishing()) RdpKeepAliveService.detach(this, attachedBackend);
        if (attachedBackend != null && !RdpKeepAliveService.owns(attachedBackend)) attachedBackend.setConnectionStateListener(null);
        boolean keeping = keepConnectionAfterActivityDestroyed();
        super.onDestroy();
        if (!keeping && getCanvas() != null) getCanvas().releaseBuffers();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        syncMouse();
        syncKeyboard();
        if (!hasFocus) cancelTaskSwipe();
        if (!hasFocus && nativeTouch != null) nativeTouch.cancel();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
