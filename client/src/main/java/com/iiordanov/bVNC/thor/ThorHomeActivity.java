/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.iiordanov.bVNC.ConnectionBean;
import com.iiordanov.bVNC.Database;
import com.iiordanov.bVNC.Utils;
import com.iiordanov.bVNC.dialogs.NetworkDiscovery;
import com.iiordanov.bVNC.dialogs.PortScanDiscovery;
import com.undatech.opaque.Connection;
import com.undatech.opaque.IntentHelper;
import com.undatech.opaque.util.ConnectionLoader;
import com.undatech.remoteClientUi.R;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Thor Touch home: saved PCs and live local/24 discovery of RDP port 3389. */
public final class ThorHomeActivity extends AppCompatActivity {
    private static final String TAG = "ThorHome";
    private static final int REQUEST_CONNECT = 6011;
    private static final int REQUEST_SETUP = 6012;

    private final PortScanDiscovery scanner = new PortScanDiscovery();
    private final List<NetworkDiscovery.DiscoveredServer> found = new ArrayList<>();
    private boolean scanning;
    private boolean showSettings;
    private int scanned;
    private int total;
    private TextView scanCounter;
    private ScanBarView scanBar;
    private ThorTheme theme;
    private String subnet = "the local network";
    private boolean resumedOnce;

    private static final class SavedConnection {
        final String runtimeId;
        final Connection connection;
        SavedConnection(String runtimeId, Connection connection) {
            this.runtimeId = runtimeId;
            this.connection = connection;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getPackageName().equals("io.github.hicclyoth.thortouch") && ThorDisplayRouter.routeSession(this)) {
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refreshHome();
        startScan();
    }

    @Override protected void onResume() {
        super.onResume();
        if (resumedOnce) {
            refreshHome();
        } else {
            resumedOnce = true;
        }
    }

    @Override protected void onDestroy() {
        scanner.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (showSettings) {
            showSettings = false;
            refreshHome();
        } else {
            super.onBackPressed();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    private void applyImmersive() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(theme == null ? Color.BLACK : theme.bg);
        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void refreshHome() {
        theme = ThorTheme.get(this);
        subnet = resolveSubnetLabel();
        scanCounter = null;
        scanBar = null;
        setContentView(showSettings ? buildSettings() : buildHome());
        applyImmersive();
    }

    // ---------------------------------------------------------------------------------------------
    // Scanning
    // ---------------------------------------------------------------------------------------------

    private void startScan() {
        if (scanning) return;
        scanning = true;
        found.clear();
        scanned = 0;
        total = 0;
        scanner.start(new int[]{3389}, new PortScanDiscovery.Listener() {
            @Override public void onServerFound(NetworkDiscovery.DiscoveredServer server) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    for (NetworkDiscovery.DiscoveredServer old : found) {
                        if (old.host().equals(server.host()) && old.port() == server.port()) return;
                    }
                    found.add(server);
                });
            }

            @Override public void onProgressUpdate(int scannedCount, int totalHosts) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    scanned = scannedCount;
                    total = totalHosts;
                    updateScanProgress();
                });
            }

            @Override public void onScanComplete() {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    scanning = false;
                    refreshHome();
                });
            }
        });
        refreshHome();
    }

    private void updateScanProgress() {
        if (scanCounter != null) {
            scanCounter.setText(String.format(Locale.US, "%03d / %03d", scanned, total));
        }
        if (scanBar != null) scanBar.setFraction(total == 0 ? 0f : (float) scanned / (float) total);
    }

    private void cancelScan() {
        scanner.stop();
        scanning = false;
        refreshHome();
    }

    private void openSetup(String address, int port, String nickname) {
        Intent intent = new Intent(this, ThorSetupActivity.class);
        if (address != null) intent.putExtra(ThorSetupActivity.EXTRA_ADDRESS, address);
        if (port > 0) intent.putExtra(ThorSetupActivity.EXTRA_PORT, port);
        if (nickname != null) intent.putExtra(ThorSetupActivity.EXTRA_NICKNAME, nickname);
        startActivityForResult(intent, REQUEST_SETUP);
    }

    private void connectSaved(SavedConnection item) {
        try {
            ConnectionLoader loader = new ConnectionLoader(getApplicationContext(), Utils.isOpaque(this));
            String runtimeId = null;
            for (Map.Entry<String, Connection> entry : loader.getConnectionsById().entrySet()) {
                if (item.connection.getId().equals(entry.getValue().getId())) {
                    runtimeId = entry.getKey();
                    break;
                }
            }
            if (runtimeId == null) {
                Toast.makeText(this, "That saved PC changed. Refreshing the list.", Toast.LENGTH_SHORT).show();
                refreshHome();
                return;
            }
            Intent intent = new IntentHelper().getIntent(loader, runtimeId, getApplicationContext(), this);
            startActivityForResult(intent, REQUEST_CONNECT);
        } catch (RuntimeException error) {
            Log.e(TAG, "Could not launch saved connection", error);
            Toast.makeText(this, "Could not open that saved PC.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CONNECT || requestCode == REQUEST_SETUP) refreshHome();
    }

    private List<SavedConnection> loadSavedConnections() {
        List<SavedConnection> result = new ArrayList<>();
        try {
            ConnectionLoader loader = new ConnectionLoader(getApplicationContext(), Utils.isOpaque(this));
            for (Map.Entry<String, Connection> entry : loader.getConnectionsById().entrySet()) {
                result.add(new SavedConnection(entry.getKey(), entry.getValue()));
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not read saved connections", error);
        }
        return result;
    }

    private void editSaved(SavedConnection item) {
        try {
            Intent intent = new Intent(this, ThorSetupActivity.class);
            intent.putExtra(ThorSetupActivity.EXTRA_EDIT_ID, item.connection.getId());
            startActivityForResult(intent, REQUEST_SETUP);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not edit saved connection", error);
        }
    }

    private void confirmForget(SavedConnection item) {
        String name = savedName(item.connection);
        new AlertDialog.Builder(this)
                .setTitle("Forget " + name + "?")
                .setMessage("This removes the saved PC and its stored password from Thor Touch.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Forget", (dialog, which) -> {
                    if (item.connection instanceof ConnectionBean bean) {
                        Database.runWritable(this, db -> bean.Gen_delete(db));
                    }
                    refreshHome();
                })
                .show();
    }

    // ---------------------------------------------------------------------------------------------
    // Home screen
    // ---------------------------------------------------------------------------------------------

    private View buildHome() {
        LinearLayout root = ThorUi.column(this);
        root.setBackgroundColor(theme.bg);
        root.addView(buildTopline(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 44)));
        View divider = new View(this);
        divider.setBackgroundColor(theme.line);
        root.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 1)));

        LinearLayout main = ThorUi.column(this);
        main.setPadding(ThorUi.dp(this, 20), ThorUi.dp(this, 14), ThorUi.dp(this, 20), ThorUi.dp(this, 11));
        root.addView(main, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout heading = ThorUi.row(this);
        heading.setGravity(Gravity.BOTTOM);
        LinearLayout titleBox = ThorUi.column(this);
        TextView kicker = ThorUi.text(this, "LOCAL NETWORK", 9.5f, theme.text2, theme.monoMedium(this));
        kicker.setLetterSpacing(0.1f);
        kicker.setGravity(Gravity.START);
        LinearLayout.LayoutParams kickerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kickerParams.bottomMargin = ThorUi.dp(this, 4);
        titleBox.addView(kicker, kickerParams);
        TextView title = ThorUi.text(this, "Connect", 29, theme.text, theme.sansSemiBold(this));
        title.setLetterSpacing(-0.03f);
        title.setGravity(Gravity.START);
        titleBox.addView(title);
        heading.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView add = outlineButton("Add by IP", R.drawable.tt_ic_plus);
        add.setContentDescription("Add a PC by IP address");
        add.setOnClickListener(v -> openSetup(null, -1, null));
        heading.addView(add);
        main.addView(heading, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout columns = ThorUi.row(this);
        LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        columnParams.topMargin = ThorUi.dp(this, 13);
        main.addView(columns, columnParams);

        LinearLayout.LayoutParams discoverParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.28f);
        discoverParams.rightMargin = ThorUi.dp(this, 10);
        columns.addView(buildDiscoverPane(), discoverParams);
        LinearLayout.LayoutParams savedParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.82f);
        savedParams.leftMargin = ThorUi.dp(this, 10);
        columns.addView(buildSavedPane(loadSavedConnections()), savedParams);
        return root;
    }

    private View buildTopline() {
        LinearLayout top = ThorUi.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ThorUi.dp(this, 20), 0, ThorUi.dp(this, 20), 0);

        ImageView mark = new ImageView(this);
        mark.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_logo_mark, theme.primary));
        mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mark.setContentDescription("Thor Touch");
        top.addView(mark, new LinearLayout.LayoutParams(ThorUi.dp(this, 25), ThorUi.dp(this, 25)));

        TextView brand = ThorUi.text(this, "THOR TOUCH", 12, theme.text, theme.monoSemiBold(this));
        brand.setLetterSpacing(0.07f);
        brand.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        brand.setPadding(ThorUi.dp(this, 8), 0, 0, 0);
        top.addView(brand, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT));

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout net = ThorUi.row(this);
        net.setGravity(Gravity.CENTER_VERTICAL);
        ImageView wifi = new ImageView(this);
        wifi.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_ic_wifi, theme.text2));
        net.addView(wifi, new LinearLayout.LayoutParams(ThorUi.dp(this, 16), ThorUi.dp(this, 16)));
        TextView netLabel = ThorUi.text(this, subnet, 10.5f, theme.text2, theme.monoMedium(this));
        netLabel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams netLabelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        netLabelParams.leftMargin = ThorUi.dp(this, 6);
        net.addView(netLabel, netLabelParams);
        top.addView(net);

        ImageView gear = new ImageView(this);
        gear.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_ic_settings, theme.text));
        gear.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        gear.setPadding(ThorUi.dp(this, 7), ThorUi.dp(this, 7), ThorUi.dp(this, 7), ThorUi.dp(this, 7));
        gear.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(this, 17)));
        gear.setContentDescription("Home settings");
        gear.setClickable(true);
        gear.setOnClickListener(v -> {
            showSettings = true;
            refreshHome();
        });
        LinearLayout.LayoutParams gearParams = new LinearLayout.LayoutParams(ThorUi.dp(this, 34), ThorUi.dp(this, 34));
        gearParams.leftMargin = ThorUi.dp(this, 10);
        top.addView(gear, gearParams);
        return top;
    }

    private View buildDiscoverPane() {
        LinearLayout pane = ThorUi.column(this);
        pane.addView(paneHead("NEARBY ON WI-FI", scanning ? null : "Scan again",
                scanning ? null : (View.OnClickListener) v -> startScan()));

        if (scanning) {
            pane.addView(buildScanPanel(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            pane.addView(buildScopeLine());
        } else if (!found.isEmpty()) {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout list = ThorUi.column(this);
            for (int i = 0; i < found.size(); i++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i < found.size() - 1) params.bottomMargin = ThorUi.dp(this, 8);
                list.addView(buildHostCard(found.get(i), i + 1), params);
            }
            scroll.addView(list, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            pane.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            pane.addView(buildScopeLine());
        } else {
            pane.addView(buildEmptyDiscover(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            pane.addView(buildScopeLine());
        }
        return pane;
    }

    private LinearLayout paneHead(String label, String actionLabel, View.OnClickListener action) {
        LinearLayout head = ThorUi.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(ThorUi.dp(this, 22));
        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headParams.bottomMargin = ThorUi.dp(this, 7);

        TextView text = ThorUi.text(this, label, 9.5f, theme.text2, theme.monoMedium(this));
        text.setLetterSpacing(0.1f);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        head.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (actionLabel != null) {
            TextView actionView = ThorUi.text(this, actionLabel, 11.5f, theme.primary, theme.sansMedium(this));
            Drawable icon = ThorUi.tintedIcon(this, R.drawable.tt_ic_scan, theme.primary);
            if (icon != null) {
                icon.setBounds(0, 0, ThorUi.dp(this, 14), ThorUi.dp(this, 14));
                actionView.setCompoundDrawablesRelative(icon, null, null, null);
                actionView.setCompoundDrawablePadding(ThorUi.dp(this, 5));
            }
            actionView.setPadding(ThorUi.dp(this, 4), ThorUi.dp(this, 4), ThorUi.dp(this, 2), ThorUi.dp(this, 4));
            actionView.setGravity(Gravity.CENTER_VERTICAL);
            actionView.setClickable(true);
            actionView.setOnClickListener(action);
            head.addView(actionView);
        }
        // The head is returned with its bottom margin; callers wrap it in their column.
        head.setLayoutParams(headParams);
        return head;
    }

    private View buildScanPanel() {
        LinearLayout panel = ThorUi.column(this);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(0, ThorUi.dp(this, 4), 0, ThorUi.dp(this, 8));

        LinearLayout numbers = ThorUi.row(this);
        numbers.setGravity(Gravity.BOTTOM);
        TextView scanningText = ThorUi.text(this, "Scanning…", 24, theme.text, theme.monoMedium(this));
        scanningText.setGravity(Gravity.BOTTOM | Gravity.START);
        numbers.addView(scanningText);
        View spacer = new View(this);
        numbers.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        scanCounter = ThorUi.text(this, String.format(Locale.US, "%03d / %03d", scanned, total),
                11, theme.text3, theme.monoMedium(this));
        scanCounter.setGravity(Gravity.BOTTOM | Gravity.END);
        numbers.addView(scanCounter);
        panel.addView(numbers, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scanBar = new ScanBarView(this, theme.surface2, theme.primary);
        scanBar.setFraction(total == 0 ? 0f : (float) scanned / (float) total);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 4));
        barParams.topMargin = ThorUi.dp(this, 12);
        panel.addView(scanBar, barParams);

        TextView caption = ThorUi.text(this,
                "Checking every address on " + subnet + " for an open RDP port.", 12, theme.text2, theme.sans(this));
        caption.setGravity(Gravity.START);
        caption.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = ThorUi.dp(this, 12);
        panel.addView(caption, captionParams);

        TextView cancel = ThorUi.text(this, "Cancel scan", 11.5f, theme.text2, theme.sansMedium(this));
        cancel.setGravity(Gravity.CENTER_VERTICAL);
        cancel.setPadding(0, ThorUi.dp(this, 10), 0, ThorUi.dp(this, 10));
        cancel.setClickable(true);
        cancel.setOnClickListener(v -> cancelScan());
        panel.addView(cancel);
        return panel;
    }

    private View buildEmptyDiscover() {
        LinearLayout empty = ThorUi.column(this);
        empty.setGravity(Gravity.CENTER_VERTICAL);
        empty.setPadding(0, ThorUi.dp(this, 4), 0, ThorUi.dp(this, 14));

        TextView title = ThorUi.text(this, "No RDP computers found.", 22, theme.text, theme.sansSemiBold(this));
        title.setLetterSpacing(-0.02f);
        title.setGravity(Gravity.START);
        empty.addView(title);
        TextView body = ThorUi.text(this,
                "Make sure Remote Desktop is turned on for the Windows PC, then scan " + subnet + " again.",
                12, theme.text2, theme.sans(this));
        body.setGravity(Gravity.START);
        body.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = ThorUi.dp(this, 8);
        bodyParams.bottomMargin = ThorUi.dp(this, 10);
        empty.addView(body, bodyParams);

        TextView scan = primaryButton("Scan network", R.drawable.tt_ic_scan);
        scan.setOnClickListener(v -> startScan());
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 38));
        scan.setLayoutParams(scanParams);
        empty.addView(scan);
        return empty;
    }

    private View buildHostCard(NetworkDiscovery.DiscoveredServer server, int number) {
        LinearLayout card = ThorUi.row(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(ThorUi.shape(theme.ink, ThorUi.dp(this, 12)));
        card.setPadding(ThorUi.dp(this, 13), ThorUi.dp(this, 13), ThorUi.dp(this, 14), ThorUi.dp(this, 13));
        card.setMinimumHeight(ThorUi.dp(this, 80));

        TextView index = ThorUi.text(this, String.format(Locale.US, "%02d", number), 10, theme.hostMeta, theme.monoMedium(this));
        index.setGravity(Gravity.CENTER_VERTICAL | Gravity.TOP);
        LinearLayout.LayoutParams indexParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        indexParams.rightMargin = ThorUi.dp(this, 12);
        card.addView(index, indexParams);

        LinearLayout data = ThorUi.column(this);
        data.setGravity(Gravity.CENTER_VERTICAL);
        TextView ip = ThorUi.text(this, server.host(), 20, theme.onInk, theme.monoMedium(this));
        ip.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        ip.setSingleLine(true);
        data.addView(ip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView meta = ThorUi.text(this, "RDP · PORT " + server.port() + " · OPEN", 9.5f, theme.hostMeta,
                theme.monoMedium(this));
        meta.setLetterSpacing(0.03f);
        meta.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = ThorUi.dp(this, 3);
        data.addView(meta, metaParams);
        LinearLayout.LayoutParams dataParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dataParams.rightMargin = ThorUi.dp(this, 8);
        card.addView(data, dataParams);

        TextView connect = primaryButton("Connect", R.drawable.tt_ic_arrow_right);
        connect.setOnClickListener(v -> openSetup(server.host(), server.port(), null));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 34));
        card.addView(connect, buttonParams);
        card.setContentDescription("Found computer at " + server.host() + ", port " + server.port());
        return card;
    }

    private View buildScopeLine() {
        LinearLayout line = ThorUi.column(this);
        line.setPadding(0, ThorUi.dp(this, 8), 0, 0);
        View divider = new View(this);
        divider.setBackgroundColor(theme.lineSoft);
        line.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 1)));

        LinearLayout textLine = ThorUi.row(this);
        textLine.setGravity(Gravity.CENTER_VERTICAL);
        textLine.setPadding(0, ThorUi.dp(this, 9), 0, 0);
        ImageView lock = new ImageView(this);
        lock.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_ic_lock, theme.text3));
        textLine.addView(lock, new LinearLayout.LayoutParams(ThorUi.dp(this, 14), ThorUi.dp(this, 14)));
        TextView text = ThorUi.text(this,
                "Checks TCP 3389 on " + subnet + ". Nothing leaves your local network.",
                9.5f, theme.text3, theme.monoMedium(this));
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        text.setLineSpacing(ThorUi.dp(this, 1.5f), 1f);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textParams.leftMargin = ThorUi.dp(this, 8);
        textLine.addView(text, textParams);
        line.addView(textLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private View buildSavedPane(List<SavedConnection> saved) {
        LinearLayout pane = ThorUi.column(this);
        pane.addView(paneHead("SAVED", null, null));
        if (saved.isEmpty()) {
            pane.addView(buildSavedEmpty(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            View filler = new View(this);
            pane.addView(filler, new LinearLayout.LayoutParams(1, 0, 1f));
        } else {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout list = ThorUi.column(this);
            for (int i = 0; i < saved.size(); i++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i < saved.size() - 1) params.bottomMargin = ThorUi.dp(this, 8);
                list.addView(buildSavedCard(saved.get(i)), params);
            }
            scroll.addView(list, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            pane.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        LinearLayout.LayoutParams scopeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scopeParams.topMargin = ThorUi.dp(this, 12);
        pane.addView(buildScanScopeCard(), scopeParams);
        return pane;
    }

    private View buildSavedEmpty() {
        LinearLayout empty = ThorUi.column(this);
        GradientDrawable dashed = new GradientDrawable();
        dashed.setColor(theme.surface);
        dashed.setCornerRadius(ThorUi.dp(this, 12));
        dashed.setStroke(Math.max(1, ThorUi.dp(this, 1)), theme.lineSoft,
                ThorUi.dp(this, 5), ThorUi.dp(this, 4));
        empty.setBackground(dashed);
        empty.setPadding(ThorUi.dp(this, 14), ThorUi.dp(this, 16), ThorUi.dp(this, 14), ThorUi.dp(this, 16));

        LinearLayout mark = ThorUi.row(this);
        mark.setGravity(Gravity.CENTER_VERTICAL);
        ImageView monitor = new ImageView(this);
        monitor.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_ic_monitor, theme.text2));
        mark.addView(monitor, new LinearLayout.LayoutParams(ThorUi.dp(this, 18), ThorUi.dp(this, 18)));
        TextView count = ThorUi.text(this, "00 SAVED", 10, theme.text2, theme.monoMedium(this));
        count.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        countParams.leftMargin = ThorUi.dp(this, 8);
        mark.addView(count, countParams);
        empty.addView(mark);

        TextView title = ThorUi.text(this, "No saved computers yet.", 15, theme.text, theme.sansMedium(this));
        title.setGravity(Gravity.START);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = ThorUi.dp(this, 10);
        empty.addView(title, titleParams);

        TextView body = ThorUi.text(this, "Connect once and the PC will stay here for next time.",
                11.5f, theme.text2, theme.sans(this));
        body.setGravity(Gravity.START);
        body.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = ThorUi.dp(this, 5);
        empty.addView(body, bodyParams);
        return empty;
    }

    private View buildSavedCard(SavedConnection item) {
        LinearLayout card = ThorUi.column(this);
        card.setBackground(ThorUi.outlined(theme.surface, theme.line, ThorUi.dp(this, 1), ThorUi.dp(this, 12)));
        card.setPadding(ThorUi.dp(this, 13), ThorUi.dp(this, 12), ThorUi.dp(this, 13), ThorUi.dp(this, 11));

        LinearLayout top = ThorUi.row(this);
        top.setGravity(Gravity.TOP);
        LinearLayout data = ThorUi.column(this);
        TextView name = ThorUi.text(this, savedName(item.connection), 15, theme.text, theme.sansSemiBold(this));
        name.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        data.addView(name, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView ip = ThorUi.text(this, savedAddress(item.connection), 10, theme.text2, theme.monoMedium(this));
        ip.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        ip.setSingleLine(true);
        ip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ipParams.topMargin = ThorUi.dp(this, 4);
        data.addView(ip, ipParams);
        LinearLayout.LayoutParams dataParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dataParams.rightMargin = ThorUi.dp(this, 8);
        top.addView(data, dataParams);

        ImageView dots = new ImageView(this);
        dots.setImageDrawable(ThorUi.tintedIcon(this, R.drawable.tt_ic_dots, theme.text2));
        dots.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        dots.setPadding(ThorUi.dp(this, 4), ThorUi.dp(this, 4), ThorUi.dp(this, 4), ThorUi.dp(this, 4));
        dots.setContentDescription("Options for " + savedName(item.connection));
        dots.setClickable(true);
        dots.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(this, 12)));
        dots.setOnClickListener(v -> showSavedMenu(v, item));
        top.addView(dots, new LinearLayout.LayoutParams(ThorUi.dp(this, 28), ThorUi.dp(this, 28)));
        card.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView connect = primaryButton("Connect", R.drawable.tt_ic_arrow_right);
        connect.setOnClickListener(v -> connectSaved(item));
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 34));
        connectParams.topMargin = ThorUi.dp(this, 11);
        connectParams.gravity = Gravity.START;
        card.addView(connect, connectParams);
        return card;
    }

    private void showSavedMenu(View anchor, SavedConnection item) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("Edit connection");
        menu.getMenu().add("Forget this PC");
        menu.setOnMenuItemClickListener(choice -> {
            if ("Edit connection".contentEquals(choice.getTitle())) {
                editSaved(item);
            } else if ("Forget this PC".contentEquals(choice.getTitle())) {
                confirmForget(item);
            }
            return true;
        });
        menu.show();
    }

    private String savedName(Connection connection) {
        String nickname = connection.getNickname();
        if (nickname != null && !nickname.trim().isEmpty()) return nickname.trim();
        String address = connection.getAddress();
        return address == null || address.isEmpty() ? "Saved PC" : address;
    }

    private String savedAddress(Connection connection) {
        return connection.getAddress() + " · RDP";
    }

    private LinearLayout buildScanScopeCard() {
        LinearLayout card = ThorUi.column(this);
        card.setBackground(ThorUi.shape(theme.surface, ThorUi.dp(this, 12)));
        card.setPadding(ThorUi.dp(this, 13), ThorUi.dp(this, 12), ThorUi.dp(this, 13), ThorUi.dp(this, 12));

        TextView label = ThorUi.text(this, "SCAN SCOPE", 9.5f, theme.text2, theme.monoMedium(this));
        label.setLetterSpacing(0.1f);
        label.setGravity(Gravity.START);
        card.addView(label, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView body = ThorUi.text(this,
                "Thor Touch checks port 3389 across this network only. No account and no cloud service.",
                11.5f, theme.text2, theme.sans(this));
        body.setGravity(Gravity.START);
        body.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = ThorUi.dp(this, 6);
        card.addView(body, bodyParams);
        return card;
    }

    private TextView outlineButton(String label, int iconRes) {
        TextView view = ThorUi.text(this, label, 12, theme.text, theme.sansMedium(this));
        Drawable icon = ThorUi.tintedIcon(this, iconRes, theme.text);
        if (icon != null) {
            icon.setBounds(0, 0, ThorUi.dp(this, 16), ThorUi.dp(this, 16));
            view.setCompoundDrawablesRelative(icon, null, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(this, 6));
        }
        view.setPadding(ThorUi.dp(this, 13), 0, ThorUi.dp(this, 13), 0);
        view.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, theme.line,
                ThorUi.dp(this, 1), ThorUi.dp(this, 10)));
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 36)));
        return view;
    }

    private TextView primaryButton(String label, int iconRes) {
        TextView view = ThorUi.text(this, label, 12, theme.onPrimary, theme.sansSemiBold(this));
        Drawable icon = ThorUi.tintedIcon(this, iconRes, theme.onPrimary);
        if (icon != null) {
            icon.setBounds(0, 0, ThorUi.dp(this, 15), ThorUi.dp(this, 15));
            view.setCompoundDrawablesRelative(icon, null, null, null);
            view.setCompoundDrawablePadding(ThorUi.dp(this, 6));
        }
        view.setPadding(ThorUi.dp(this, 12), 0, ThorUi.dp(this, 12), 0);
        view.setBackground(ThorUi.states(theme.primary, theme.primary, 0, 0, ThorUi.dp(this, 9)));
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 36)));
        return view;
    }

    // ---------------------------------------------------------------------------------------------
    // Home settings
    // ---------------------------------------------------------------------------------------------

    private View buildSettings() {
        LinearLayout root = ThorUi.column(this);
        root.setBackgroundColor(theme.bg);

        LinearLayout header = ThorUi.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(ThorUi.dp(this, 20), ThorUi.dp(this, 8), ThorUi.dp(this, 20), ThorUi.dp(this, 8));
        TextView back = ThorUi.text(this, "←", 23, theme.text, theme.sans(this));
        back.setContentDescription("Back to home");
        back.setClickable(true);
        back.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(this, 18)));
        back.setOnClickListener(v -> {
            showSettings = false;
            refreshHome();
        });
        header.addView(back, new LinearLayout.LayoutParams(ThorUi.dp(this, 42), ThorUi.dp(this, 42)));
        TextView title = ThorUi.text(this, "Settings", 23, theme.text, theme.sansSemiBold(this));
        title.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        title.setPadding(ThorUi.dp(this, 10), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        root.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 58)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = ThorUi.column(this);
        content.setPadding(ThorUi.dp(this, 24), ThorUi.dp(this, 4), ThorUi.dp(this, 24), ThorUi.dp(this, 20));
        scroll.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout appearance = homeSettingsCard(content, "APPEARANCE");
        TextView themeLabel = ThorUi.text(this, "Theme", 15, theme.text, theme.sansMedium(this));
        themeLabel.setGravity(Gravity.START);
        appearance.addView(themeLabel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        String[] names = new String[ThorTheme.Kind.values().length];
        for (int i = 0; i < names.length; i++) names[i] = ThorTheme.Kind.values()[i].label;
        LinearLayout themeChoice = homeSegmented(names, theme.kind.ordinal(), index -> {
            getSharedPreferences(ThorTheme.PREFS, MODE_PRIVATE).edit()
                    .putString(ThorTheme.KEY_THEME, ThorTheme.Kind.values()[index].key).apply();
            theme = ThorTheme.get(this);
            refreshHome();
        });
        LinearLayout.LayoutParams choiceParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        choiceParams.topMargin = ThorUi.dp(this, 8);
        appearance.addView(themeChoice, choiceParams);
        TextView themeNote = ThorUi.text(this, "Night is the default. Themes change both the home screen and the touch deck.",
                12, theme.text2, theme.sans(this));
        themeNote.setGravity(Gravity.START);
        themeNote.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = ThorUi.dp(this, 9);
        appearance.addView(themeNote, noteParams);

        LinearLayout discovery = homeSettingsCard(content, "LOCAL DISCOVERY");
        TextView discoveryBody = ThorUi.text(this, discoveryExplanation(), 13, theme.text2, theme.sans(this));
        discoveryBody.setGravity(Gravity.START);
        discoveryBody.setLineSpacing(ThorUi.dp(this, 2.5f), 1f);
        discovery.addView(discoveryBody, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout about = homeSettingsCard(content, "ABOUT");
        TextView aboutBody = ThorUi.text(this, "Thor Touch " + versionName() + "\nGPL-3.0-or-later · built on the aRDP and FreeRDP lineage.\nNo telemetry. No ads. No cloud account.",
                13, theme.text2, theme.sans(this));
        aboutBody.setGravity(Gravity.START);
        aboutBody.setLineSpacing(ThorUi.dp(this, 2.5f), 1f);
        about.addView(aboutBody);
        return root;
    }

    private LinearLayout homeSettingsCard(LinearLayout parent, String title) {
        LinearLayout card = ThorUi.column(this);
        card.setBackground(ThorUi.outlined(theme.surface, theme.lineFaint, ThorUi.dp(this, 1), ThorUi.dp(this, 16)));
        card.setPadding(ThorUi.dp(this, 18), ThorUi.dp(this, 15), ThorUi.dp(this, 18), ThorUi.dp(this, 17));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = ThorUi.dp(this, 12);
        parent.addView(card, params);
        TextView heading = ThorUi.text(this, title, 10, theme.text2, theme.monoMedium(this));
        heading.setLetterSpacing(0.12f);
        heading.setGravity(Gravity.START);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headingParams.bottomMargin = ThorUi.dp(this, 8);
        card.addView(heading, headingParams);
        return card;
    }

    private LinearLayout homeSegmented(String[] labels, int selected, HomeChoice choice) {
        LinearLayout group = ThorUi.row(this);
        group.setBackground(ThorUi.outlined(theme.surface2, theme.lineSoft, ThorUi.dp(this, 1), ThorUi.dp(this, 11)));
        group.setPadding(ThorUi.dp(this, 3), ThorUi.dp(this, 3), ThorUi.dp(this, 3), ThorUi.dp(this, 3));
        for (int i = 0; i < labels.length; i++) {
            TextView button = ThorUi.text(this, labels[i], 13,
                    i == selected ? theme.onPrimaryContainer : theme.text2, theme.sansMedium(this));
            button.setPadding(ThorUi.dp(this, 8), ThorUi.dp(this, 9), ThorUi.dp(this, 8), ThorUi.dp(this, 9));
            button.setBackground(i == selected ? ThorUi.shape(theme.primaryContainer, ThorUi.dp(this, 9))
                    : ThorUi.states(Color.TRANSPARENT, theme.surface3, 0, 0, ThorUi.dp(this, 9)));
            button.setClickable(true);
            final int index = i;
            button.setOnClickListener(v -> choice.onChoice(index));
            group.addView(button, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        return group;
    }

    private interface HomeChoice { void onChoice(int index); }

    private String discoveryExplanation() {
        return "Thor Touch checks TCP port 3389 on this device's local IPv4 /24 subnets and on loopback. "
                + "It only reports hosts that accept a connection; it does not log in or send credentials. "
                + "There is no cloud service and nothing leaves your local network.";
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            return "0.2";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Network label
    // ---------------------------------------------------------------------------------------------

    private String resolveSubnetLabel() {
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                Network active = manager.getActiveNetwork();
                NetworkCapabilities capabilities = active == null ? null : manager.getNetworkCapabilities(active);
                if (capabilities != null && (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                    LinkProperties properties = manager.getLinkProperties(active);
                    if (properties != null) {
                        for (LinkAddress link : properties.getLinkAddresses()) {
                            if (link.getAddress() instanceof Inet4Address && !link.getAddress().isLoopbackAddress()) {
                                return subnetOf(link.getAddress(), link.getPrefixLength());
                            }
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Fall through to a direct interface scan.
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback() || iface.isVirtual()) continue;
                for (InterfaceAddress address : iface.getInterfaceAddresses()) {
                    InetAddress inet = address.getAddress();
                    if (inet instanceof Inet4Address && !inet.isLoopbackAddress()) {
                        return subnetOf(inet, address.getNetworkPrefixLength());
                    }
                }
            }
        } catch (Exception ignored) {
            // A device with no usable IPv4 interface still gets a descriptive label.
        }
        return "No Wi-Fi network";
    }

    private static String subnetOf(InetAddress address, int prefixLength) {
        byte[] bytes = address.getAddress();
        int prefix = Math.max(0, Math.min(32, prefixLength));
        long value = ((long) (bytes[0] & 0xff) << 24) | ((bytes[1] & 0xff) << 16)
                | ((bytes[2] & 0xff) << 8) | (bytes[3] & 0xff);
        long mask = prefix == 0 ? 0L : (0xffffffffL << (32 - prefix)) & 0xffffffffL;
        long network = value & mask;
        try {
            byte[] netBytes = {(byte) (network >>> 24), (byte) (network >>> 16),
                    (byte) (network >>> 8), (byte) network};
            return InetAddress.getByAddress(netBytes).getHostAddress() + "/" + prefix;
        } catch (Exception ignored) {
            return "local network";
        }
    }

    /** A flat 4dp scan progress bar. */
    private static final class ScanBarView extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int trackColor;
        private final int fillColor;
        private float fraction;

        ScanBarView(Context context, int trackColor, int fillColor) {
            super(context);
            this.trackColor = trackColor;
            this.fillColor = fillColor;
        }

        void setFraction(float value) {
            fraction = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h / 2f;
            paint.setColor(trackColor);
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
            if (fraction > 0) {
                paint.setColor(fillColor);
                canvas.drawRoundRect(0, 0, Math.max(h, w * fraction), h, r, r, paint);
            }
        }
    }
}
