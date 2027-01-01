package io.github.ouse.ouserdp;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.iiordanov.bVNC.ConnectionBean;
import com.iiordanov.bVNC.Constants;
import com.iiordanov.bVNC.OuseConnectionOptions;
import com.iiordanov.bVNC.OuseDesktopPreferences;
import com.iiordanov.bVNC.OuseSavedCredentials;
import com.iiordanov.bVNC.Utils;
import com.undatech.opaque.Connection;
import com.undatech.opaque.util.ConnectionLoader;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ConnectionsActivity extends AppCompatActivity {
    private static final String LAST_CONNECTION = "lastConnection";
    private static final int DEFAULT_RDP_PORT = 3389;
    private static final java.util.concurrent.ExecutorService PROFILE_IO =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private LinearLayout list;
    private final ActivityResultLauncher<String> exportFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"), uri -> {
                if (uri != null) transfer(uri, true);
            });
    private final ActivityResultLauncher<String[]> importFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) transfer(uri, false);
            });
    private android.content.SharedPreferences profiles() {
        return getSharedPreferences("ouseProfiles", MODE_PRIVATE);
    }
    private String filter = "";
    private MaterialButton groups;
    private KeyboardServiceMonitor keyboardHealth;
    private ConnectionBean pendingMicrophoneConnection;
    private String pendingPassword;
    private final ActivityResultLauncher<String> microphonePermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                ConnectionBean connection = pendingMicrophoneConnection;
                String password = pendingPassword;
                pendingMicrophoneConnection = null;
                pendingPassword = null;
                if (connection != null) {
                    if (!granted) {
                        Toast.makeText(this, R.string.ouse_microphone_denied, Toast.LENGTH_LONG).show();
                    }
                    startSession(connection, password, granted);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Utils.setSharedPreferenceBoolean(this, Constants.doNotShowDesktopThumbnails, true);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(color(R.color.ouse_background));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(24), dp(24), dp(24), dp(24));
        FrameLayout.LayoutParams columnParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        scroll.addView(column, columnParams);
        scroll.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = Math.min(right - left, dp(760));
            if (width > 0 && width != columnParams.width) {
                columnParams.width = width;
                column.setLayoutParams(columnParams);
            }
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView title = text(getString(R.string.ouse_app_name), 32, R.color.ouse_text);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(button(R.string.ouse_settings,
                () -> startActivity(new Intent(this, SettingsActivity.class)), true));

        keyboardHealth = new KeyboardServiceMonitor(this);
        new ReleaseUpdates(this, true);

        MaterialButton add = button(R.string.ouse_add_computer, () -> edit(null), false);
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-2, -2);
        action.topMargin = dp(18);
        LinearLayout actions = new LinearLayout(this);
        column.addView(actions, action);
        actions.addView(add, new LinearLayout.LayoutParams(0,-2,1));
        add.setPadding(dp(6),0,dp(6),0);
        groups = button(R.string.ouse_settings, this::chooseGroup, true);
        groups.setText("全部分组 ▾");
        groups.setPadding(dp(4),0,dp(4),0);
        groups.setMaxLines(2);
        groups.setEllipsize(android.text.TextUtils.TruncateAt.END);
        actions.addView(groups, new LinearLayout.LayoutParams(0,-2,1));
        MaterialButton backup = button(R.string.ouse_settings, () ->
                new MaterialAlertDialogBuilder(this).setTitle("连接配置")
                    .setMessage("包含地址、账号、分组和重定向选项。文件为明文，不含密码、证书信任或共享文件。请仅导入可信来源。")
                    .setPositiveButton("导出全部", (d,i) -> exportFile.launch("OuseRDP.json"))
                    .setNeutralButton("导入", (d,i) -> importFile.launch(new String[]{"application/json","text/plain","application/octet-stream"}))
                    .setNegativeButton("取消", null).show(), true);
        backup.setText("迁移");
        backup.setPadding(dp(5),0,dp(5),0);
        actions.addView(backup, new LinearLayout.LayoutParams(dp(64),-2));

        TextView heading = text(getString(R.string.ouse_saved_connections), 18, R.color.ouse_text);
        heading.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.topMargin = dp(22);
        headingParams.bottomMargin = dp(12);
        column.addView(heading, headingParams);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        column.addView(list, new LinearLayout.LayoutParams(-1, -2));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        keyboardLink.resume();
        keyboardLink.update(hasWindowFocus() ? DeskKeysLink.LOCAL : DeskKeysLink.RELEASE);
        refreshConnections();
        keyboardHealth.start();
    }

    private final DeskKeysLink keyboardLink = new DeskKeysLink(this);

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        keyboardLink.update(focused ? DeskKeysLink.LOCAL : DeskKeysLink.RELEASE);
    }

    @Override protected void onPause() {
        keyboardLink.pause();
        if (keyboardHealth != null) keyboardHealth.stop();
        super.onPause();
    }

    private void refreshConnections() {
        list.removeAllViews();
        List<Connection> connections = new ArrayList<>(
                new ConnectionLoader(this, false).getConnectionsById().values());
        var data = profiles();
        String recent = getPreferences(Context.MODE_PRIVATE).getString(LAST_CONNECTION, "");
        if (!filter.isEmpty()) {
            for (var it = connections.iterator(); it.hasNext();) {
                if (!filter.equals(data.getString("group:" + ((ConnectionBean)it.next()).getFilename(), ""))) it.remove();
            }
            if (connections.isEmpty()) { filter = ""; refreshConnections(); return; }
        }
        groups.setText((filter.isEmpty() ? "全部分组" : filter) + " ▾");
        Collections.sort(connections, (first, second) -> {
            String a = ((ConnectionBean)first).getFilename(), b = ((ConnectionBean)second).getFilename();
            int order = Boolean.compare(data.getBoolean("pin:"+b,false), data.getBoolean("pin:"+a,false));
            if (order == 0) order = Boolean.compare(data.getBoolean("star:"+b,false), data.getBoolean("star:"+a,false));
            if (order == 0) order = Long.compare(data.getLong("time:"+b,0), data.getLong("time:"+a,0));
            if (order == 0) order = Boolean.compare(!recent.equals(first.getId()), !recent.equals(second.getId()));
            return order == 0 ? first.getAddress().compareToIgnoreCase(second.getAddress()) : order;
        });
        if (connections.isEmpty()) {
            list.addView(text(getString(R.string.ouse_empty_connections), 16, R.color.ouse_secondary_text));
        }
        for (Connection connection : connections) {
            addConnectionRow((ConnectionBean) connection);
        }
    }

    private void addConnectionRow(ConnectionBean connection) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(color(R.color.ouse_surface));
        card.setRadius(dp(16));
        card.setCardElevation(0);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(10);
        list.addView(card, cardParams);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(8), dp(8));
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setMinimumHeight(dp(52));
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setFocusable(true);
        labels.setOnLongClickListener(view -> { actions(connection); return true; });
        labels.setOnClickListener(view -> requestPassword(connection));
        labels.setContentDescription(getString(R.string.ouse_connect_to, endpoint(connection)));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        String id = connection.getFilename();
        var data = profiles();
        String prefix = (data.getBoolean("pin:"+id,false) ? "置顶 · " : "") +
                (data.getBoolean("star:"+id,false) ? "★ " : "");
        TextView address = text(prefix + endpoint(connection), 18, R.color.ouse_text);
        address.setTypeface(null, Typeface.BOLD);
        labels.addView(address);
        labels.addView(text(username(connection), 14, R.color.ouse_secondary_text));
        long time = data.getLong("time:"+id,0);
        String group = data.getString("group:"+id,"");
        if (time > 0 || !group.isEmpty()) labels.addView(text(group + (time == 0 ? "" :
                (group.isEmpty() ? "" : " · ") + "最近连接 " + android.text.format.DateUtils.getRelativeTimeSpanString(time)),
                13, R.color.ouse_secondary_text));
        MaterialButton more = button(R.string.ouse_edit_computer, () -> actions(connection), true);
        more.setText("更多");
        row.addView(more);
    }

    private void chooseGroup() {
        java.util.Set<String> unique = new java.util.TreeSet<>();
        for (Connection c : new ConnectionLoader(this,false).getConnectionsById().values())
            unique.add(profiles().getString("group:"+((ConnectionBean)c).getFilename(),""));
        unique.remove("");
        ArrayList<String> items = new ArrayList<>(unique);
        items.add(0,"全部分组");
        new MaterialAlertDialogBuilder(this).setTitle("分组 · 长按电脑可修改")
                .setItems(items.toArray(new String[0]), (d,i) -> {
                    filter = i == 0 ? "" : items.get(i);
                    refreshConnections();
                }).show();
    }

    private void actions(ConnectionBean c) {
        String id = c.getFilename();
        var data = profiles();
        boolean pin = data.getBoolean("pin:"+id,false), star = data.getBoolean("star:"+id,false);
        String[] items = {"立即连接", pin ? "取消置顶" : "置顶", star ? "取消收藏" : "收藏", "设置分组", "编辑电脑", "移除"};
        new MaterialAlertDialogBuilder(this).setTitle(endpoint(c)).setItems(items, (dialog,index) -> {
            switch (index) {
                case 0 -> requestPassword(c);
                case 1, 2 -> {
                    data.edit().putBoolean((index == 1 ? "pin:" : "star:")+id, index == 1 ? !pin : !star).apply();
                    refreshConnections();
                }
                case 3 -> {
                    LinearLayout form = dialogForm();
                    EditText input = new EditText(this);
                    input.setSingleLine();
                    input.setHint("分组名称，留空取消分组");
                    input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
                    input.setText(data.getString("group:"+id,""));
                    form.addView(input);
                    new MaterialAlertDialogBuilder(this).setTitle("设置分组").setView(form)
                        .setNegativeButton("取消", null).setPositiveButton("保存", (d,i) -> {
                            data.edit().putString("group:"+id,input.getText().toString().trim()).apply();
                            refreshConnections();
                        }).show();
                }
                case 4 -> edit(c);
                case 5 -> confirmRemoval(c);
            }
        }).show();
    }

    private void transfer(android.net.Uri uri, boolean export) {
        PROFILE_IO.execute(() -> {
            try {
                if (export) {
                    var connections = new ArrayList<>(new ConnectionLoader(this,false).getConnectionsById().values());
                    org.json.JSONArray entries = new org.json.JSONArray();
                    for (Connection item : connections) {
                        ConnectionBean c = (ConnectionBean)item;
                        String id = c.getFilename();
                        OuseConnectionOptions opts = OuseConnectionOptions.load(this, id);
                        entries.put(new org.json.JSONObject().put("address",endpoint(c)).put("user",username(c))
                                .put("group",profiles().getString("group:"+id,""))
                                .put("pin",profiles().getBoolean("pin:"+id,false)).put("star",profiles().getBoolean("star:"+id,false))
                                .put("clipboard",opts.clipboard).put("sound",opts.sound).put("microphone",opts.microphone));
                    }
                    byte[] bytes = ProfileArchive.encode(entries);
                    try (var output = getContentResolver().openOutputStream(uri,"wt")) { output.write(bytes); }
                    message("已导出 " + entries.length() + " 台电脑");
                } else {
                    org.json.JSONArray entries;
                    try (var input = getContentResolver().openInputStream(uri)) { entries = ProfileArchive.read(input); }
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        new MaterialAlertDialogBuilder(this).setTitle("导入 " + entries.length() + " 台电脑？")
                            .setMessage("仅新增连接，相同地址和账号将跳过。不会自动连接。")
                            .setNegativeButton("取消",null).setPositiveButton("导入",(d,i) -> PROFILE_IO.execute(() -> importProfiles(entries))).show();
                    });
                }
            } catch (Exception error) { message("配置读写失败，请检查文件格式、权限及大小（最多 500 台、1 MB）"); }
        });
    }

    private void message(String text) {
        runOnUiThread(() -> Toast.makeText(getApplicationContext(),text,Toast.LENGTH_LONG).show());
    }

    private void importProfiles(org.json.JSONArray entries) {
        java.util.Set<String> existing = new java.util.HashSet<>();
        int added = 0;
        try {
            for (Connection c : new ConnectionLoader(this,false).getConnectionsById().values())
                existing.add(ProfileArchive.identity(endpoint(c),username((ConnectionBean)c)));
            for (int i=0; i<entries.length(); i++) {
                var entry = entries.getJSONObject(i);
                URI target = parseAddress(entry.getString("address"));
                String user = entry.getString("user");
                ConnectionBean c = new ConnectionBean(this);
                c.setAddress(target.getHost().replace("[","").replace("]",""));
                c.setPort(target.getPort() < 0 ? DEFAULT_RDP_PORT : target.getPort());
                if (!existing.add(ProfileArchive.identity(endpoint(c),user))) continue;
                int split = user.indexOf('\\');
                c.setRdpDomain(split < 0 ? "" : user.substring(0,split));
                c.setUserName(user.substring(split+1));
                c.setNickname(endpoint(c));
                applyDesktopDefaults(c);
                c.setPassword("");
                c.save(this);
                if (c.get_Id() <= 0) throw new java.io.IOException("Profile save failed");
                String id = c.getFilename();
                OuseConnectionOptions.save(this,id,entry.optBoolean("clipboard",true),
                        entry.optBoolean("sound",false),entry.optBoolean("microphone",false));
                profiles().edit().putString("group:"+id,entry.optString("group",""))
                    .putBoolean("star:"+id,entry.optBoolean("star")).putBoolean("pin:"+id,entry.optBoolean("pin")).apply();
                added++;
            }
            message("已新增 " + added + " 台，跳过 " + (entries.length()-added) + " 台");
        } catch (Exception failure) { message("导入中断，已新增 " + added + " 台"); }
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                filter = "";
                refreshConnections();
            }
        });
    }

    private void edit(ConnectionBean existing) {
        boolean adding = existing == null;
        LinearLayout form = dialogForm();
        EditText address = field(R.string.ouse_address, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        EditText account = field(R.string.ouse_username, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(address);
        form.addView(account);
        if (!adding) {
            address.setText(endpoint(existing));
            account.setText(username(existing));
        }
        OuseConnectionOptions options = OuseConnectionOptions.load(this, adding ? "" : existing.getFilename());
        TextView redirectionTitle = text(getString(R.string.ouse_redirection), 16, R.color.ouse_text);
        redirectionTitle.setTypeface(null, Typeface.BOLD);
        redirectionTitle.setPadding(0, dp(14), 0, 0);
        form.addView(redirectionTitle);
        MaterialCheckBox clipboard = checkbox(form, R.string.ouse_redirect_clipboard, options.clipboard);
        MaterialCheckBox sound = checkbox(form, R.string.ouse_redirect_sound, options.sound);
        MaterialCheckBox microphone = checkbox(form, R.string.ouse_redirect_microphone, options.microphone);
        MaterialCheckBox forgetPassword = null;
        if (!adding && OuseSavedCredentials.hasPassword(this, existing.getFilename())) {
            forgetPassword = checkbox(form, R.string.ouse_forget_password, false);
        }
        MaterialCheckBox forgetSavedPassword = forgetPassword;
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        MaterialAlertDialogBuilder dialogBuilder = new MaterialAlertDialogBuilder(this)
                .setTitle(adding ? R.string.ouse_add_computer : R.string.ouse_edit_computer)
                .setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(adding ? R.string.ouse_save_and_connect : R.string.ouse_save, null);
        if (!adding) {
            dialogBuilder.setNeutralButton(R.string.ouse_remove,
                    (dialog, which) -> confirmRemoval(existing));
        }
        AlertDialog dialog = dialogBuilder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            URI target = parseAddress(address.getText().toString().trim());
            if (target == null) {
                address.setError(getString(R.string.ouse_address_error));
                address.requestFocus();
                return;
            }
            String enteredAccount = account.getText().toString().trim();
            int domainSeparator = enteredAccount.indexOf('\\');
            String user = enteredAccount.substring(domainSeparator + 1).trim();
            if (user.isEmpty()) {
                account.setError(getString(R.string.ouse_username_error));
                account.requestFocus();
                return;
            }
            ConnectionBean connection = adding ? new ConnectionBean(this) : existing;
            String host = target.getHost().replace("[", "").replace("]", "");
            int port = target.getPort() < 0 ? DEFAULT_RDP_PORT : target.getPort();
            String domain = domainSeparator < 0 ? "" : enteredAccount.substring(0, domainSeparator);
            boolean addressChanged = !adding &&
                    (!host.equalsIgnoreCase(existing.getAddress()) || port != existing.getPort());
            if (addressChanged) {
                connection.setX509KeySignature("");
            }
            if (!adding && (addressChanged || !user.equals(existing.getUserName())
                    || !domain.equals(existing.getRdpDomain())
                    || (forgetSavedPassword != null && forgetSavedPassword.isChecked()))) {
                OuseSavedCredentials.remove(this, existing.getFilename());
            }
            connection.setAddress(host);
            connection.setPort(port);
            connection.setNickname(endpoint(connection));
            connection.setUserName(user);
            connection.setRdpDomain(domain);
            applyDesktopDefaults(connection);
            connection.setPassword("");
            connection.save(this);
            OuseConnectionOptions.save(this, connection.getFilename(), clipboard.isChecked(),
                    sound.isChecked(), microphone.isChecked());
            dialog.dismiss();
            refreshConnections();
            if (adding) {
                requestPassword(connection);
            }
        });
    }

    private void requestPassword(ConnectionBean connection) {
        String saved = OuseSavedCredentials.read(this, connection.getFilename());
        if (saved != null) {
            connect(connection, saved);
            return;
        }
        LinearLayout form = dialogForm();
        EditText password = field(R.string.ouse_password, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(password);
        MaterialCheckBox remember = checkbox(form, R.string.ouse_remember_password, false);
        if (!OuseSavedCredentials.isSupported()) {
            remember.setVisibility(android.view.View.GONE);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.ouse_connect_to, endpoint(connection)))
                .setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ouse_connect, (dialog, which) -> {
                    String entered = password.getText().toString();
                    if (remember.isChecked() && !entered.isEmpty() &&
                            !OuseSavedCredentials.save(this, connection.getFilename(), entered)) {
                        Toast.makeText(this, com.undatech.remoteClientUi.R.string.ouse_credential_save_failed,
                                Toast.LENGTH_LONG).show();
                    }
                    connect(connection, entered);
                })
                .show();
    }

    private void connect(ConnectionBean connection, String password) {
        boolean microphone = OuseConnectionOptions.load(this, connection.getFilename()).microphone;
        if (microphone && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            pendingMicrophoneConnection = connection;
            pendingPassword = password;
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO);
        } else {
            startSession(connection, password, microphone);
        }
    }

    private void startSession(ConnectionBean connection, String password, boolean microphone) {
        applyDesktopDefaults(connection);
        boolean sound = OuseConnectionOptions.load(this, connection.getFilename()).sound;
        connection.setRemoteSoundType(sound ? Constants.REMOTE_SOUND_ON_DEVICE : Constants.REMOTE_SOUND_DISABLED);
        connection.setEnableRecording(microphone);
        connection.setPassword(password);
        getPreferences(Context.MODE_PRIVATE).edit().putString(LAST_CONNECTION, connection.getId()).apply();
        Intent intent = new Intent(this, SessionActivity.class);
        intent.putExtra("ouseProfile", connection.getFilename());
        intent.putExtra(Utils.getConnectionString(this), connection.Gen_getValues());
        connection.setPassword("");
        startActivity(intent);
    }

    private void applyDesktopDefaults(ConnectionBean connection) {
        connection.setKeepPassword(false);
        connection.setExtraKeysToggleType(Constants.EXTRA_KEYS_OFF);
        connection.setPreferSendingUnicode(false);
        connection.setScaleMode(ImageView.ScaleType.FIT_CENTER);
        connection.setWindowContents(OuseDesktopPreferences.showWindowsWhileDragging(this));
        connection.setDesktopBackground(true);
        connection.setFontSmoothing(true);
        connection.setVisualStyles(true);
    }

    static URI parseAddress(String value) {
        try {
            URI target = new URI("rdp://" + value);
            long port = target.getPort();
            return target.getHost() != null && target.getUserInfo() == null
                    && target.getPath().isEmpty() && target.getQuery() == null
                    && target.getFragment() == null && port != 0 && port <= 65535 ? target : null;
        } catch (URISyntaxException error) {
            return null;
        }
    }

    private static String endpoint(Connection connection) {
        String host = connection.getAddress();
        if (host.contains(":")) {
            host = "[" + host + "]";
        }
        return connection.getPort() == DEFAULT_RDP_PORT ? host : host + ":" + connection.getPort();
    }

    private static String username(ConnectionBean connection) {
        String domain = connection.getRdpDomain();
        return domain.isEmpty() ? connection.getUserName() : domain + "\\" + connection.getUserName();
    }

    private void confirmRemoval(ConnectionBean connection) {
        new MaterialAlertDialogBuilder(this)
                .setMessage(getString(R.string.ouse_remove_computer, endpoint(connection)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ouse_remove, (dialog, which) -> {
                    OuseSavedCredentials.remove(this, connection.getFilename());
                    OuseConnectionOptions.remove(this, connection.getFilename());
                    String id = connection.getFilename();
                    profiles().edit().remove("pin:"+id).remove("star:"+id).remove("group:"+id).remove("time:"+id).apply();
                    connection.deleteSavedConnection(this);
                    refreshConnections();
                })
                .show();
    }

    private LinearLayout dialogForm() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(10), dp(24), 0);
        return form;
    }

    private EditText field(int hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine();
        field.setHint(hint);
        field.setInputType(inputType);
        return field;
    }

    private MaterialCheckBox checkbox(LinearLayout form, int label, boolean checked) {
        MaterialCheckBox item = new MaterialCheckBox(this);
        item.setText(label);
        item.setChecked(checked);
        form.addView(item, new LinearLayout.LayoutParams(-1, -2));
        return item;
    }

    private MaterialButton button(int label, Runnable action, boolean textStyle) {
        MaterialButton button = new MaterialButton(this, null, textStyle
                ? com.google.android.material.R.attr.materialButtonOutlinedStyle
                : com.google.android.material.R.attr.materialButtonStyle);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color(color));
        return view;
    }

    private int color(int id) {
        return androidx.core.content.ContextCompat.getColor(this, id);
    }

    private int dp(int amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }
}
