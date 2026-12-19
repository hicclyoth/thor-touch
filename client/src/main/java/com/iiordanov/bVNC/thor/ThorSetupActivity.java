/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.iiordanov.bVNC.thor;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.CompoundButtonCompat;

import com.iiordanov.bVNC.ConnectionBean;
import com.iiordanov.bVNC.Database;
import com.iiordanov.bVNC.RemoteCanvasActivity;
import com.iiordanov.bVNC.Utils;
import com.undatech.remoteClientUi.R;

import java.util.ArrayList;

/** A small, purpose-built connection editor for the touch-first RDP app. */
public final class ThorSetupActivity extends AppCompatActivity {
    public static final String EXTRA_ADDRESS = "thor_address";
    public static final String EXTRA_PORT = "thor_port";
    public static final String EXTRA_NICKNAME = "thor_nickname";
    public static final String EXTRA_EDIT_ID = "thor_edit_id";

    private final String TAG = "ThorSetup";
    private ThorTheme theme;
    private EditText name, address, port, username, password, domain;
    private CheckBox rememberPassword;
    private ConnectionBean editBean;
    private boolean editing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        theme = ThorTheme.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String editId = getIntent().getStringExtra(EXTRA_EDIT_ID);
        if (editId != null) {
            editing = true;
            try {
                long id = Long.parseLong(editId);
                ConnectionBean[] found = new ConnectionBean[1];
                Database.runWritable(this, db -> {
                    ArrayList<ConnectionBean> connections = new ArrayList<>();
                    ConnectionBean.getAll(db, ConnectionBean.GEN_TABLE_NAME, connections,
                            ConnectionBean.newInstance(getApplicationContext()));
                    for (ConnectionBean bean : connections) {
                        if (bean.get_Id() == id) { found[0] = bean; break; }
                    }
                });
                editBean = found[0];
            } catch (NumberFormatException ignored) {
                // A malformed edit id falls through to the error below.
            }
            if (editBean == null) {
                Toast.makeText(this, "That saved PC no longer exists.", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        }
        setContentView(buildScreen());
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private View buildScreen() {
        LinearLayout root = ThorUi.column(this);
        root.setBackgroundColor(theme.bg);

        LinearLayout header = ThorUi.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(ThorUi.dp(this, 20), ThorUi.dp(this, 6), ThorUi.dp(this, 20), ThorUi.dp(this, 6));
        TextView back = ThorUi.text(this, "←", 23, theme.text, theme.sans(this));
        back.setContentDescription("Back");
        back.setClickable(true);
        back.setBackground(ThorUi.states(Color.TRANSPARENT, theme.surface2, 0, 0, ThorUi.dp(this, 18)));
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(ThorUi.dp(this, 42), ThorUi.dp(this, 42)));
        TextView kicker = ThorUi.text(this, editing ? "EDIT PC" : "ADD A PC", 10.5f, theme.text2, theme.monoMedium(this));
        kicker.setLetterSpacing(0.1f);
        kicker.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        kicker.setPadding(ThorUi.dp(this, 10), 0, 0, 0);
        header.addView(kicker, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        TextView badge = ThorUi.text(this, "RDP", 10, theme.primary, theme.monoSemiBold(this));
        badge.setLetterSpacing(0.08f);
        badge.setBackground(ThorUi.outlined(theme.primaryContainer, theme.lineSoft, ThorUi.dp(this, 1), ThorUi.dp(this, 10)));
        badge.setPadding(ThorUi.dp(this, 10), ThorUi.dp(this, 5), ThorUi.dp(this, 10), ThorUi.dp(this, 5));
        header.addView(badge);
        root.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 54)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = ThorUi.column(this);
        content.setPadding(ThorUi.dp(this, 28), ThorUi.dp(this, 4), ThorUi.dp(this, 28), ThorUi.dp(this, 18));
        scroll.addView(content, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));

        TextView title = ThorUi.text(this, "Connect to a Windows PC", 26, theme.text, theme.sansSemiBold(this));
        title.setLetterSpacing(-0.02f);
        title.setGravity(Gravity.START);
        content.addView(title);
        TextView sub = ThorUi.text(this,
                "Your desktop stays on the big top screen. The whole lower screen becomes the touch keyboard and trackpad.",
                12, theme.text2, theme.sans(this));
        sub.setGravity(Gravity.START);
        sub.setLineSpacing(ThorUi.dp(this, 2), 1f);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = ThorUi.dp(this, 5);
        subParams.bottomMargin = ThorUi.dp(this, 10);
        content.addView(sub, subParams);

        LinearLayout columns = ThorUi.row(this);
        LinearLayout left = formCard();
        LinearLayout right = formCard();
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftParams.rightMargin = ThorUi.dp(this, 6);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rightParams.leftMargin = ThorUi.dp(this, 6);
        columns.addView(left, leftParams);
        columns.addView(right, rightParams);
        content.addView(columns);

        // Seed values from the edited bean first, then allow a fresh scan/Add-by-IP prefill.
        String initialName = editing ? editBean.getNickname() : nonNull(getIntent().getStringExtra(EXTRA_NICKNAME));
        String initialAddress = editing ? editBean.getAddress() : nonNull(getIntent().getStringExtra(EXTRA_ADDRESS));
        int initialPort = editing ? editBean.getPort() : getIntent().getIntExtra(EXTRA_PORT, 3389);
        if (initialPort <= 0) initialPort = 3389;
        String initialUser = editing ? editBean.getUserName() : "";
        String initialPassword = editing ? editBean.getPassword() : "";
        String initialDomain = editing ? editBean.getRdpDomain() : "";

        addField(left, "NAME (OPTIONAL)", name = field(initialName, "Living room PC", InputType.TYPE_CLASS_TEXT));
        addField(left, "ADDRESS", address = field(initialAddress, "192.168.1.3", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI));
        addField(left, "PORT", port = field(Integer.toString(initialPort), "3389",
                InputType.TYPE_CLASS_NUMBER));
        addField(right, "USERNAME", username = field(initialUser, "Windows account name", InputType.TYPE_CLASS_TEXT));
        addField(right, "PASSWORD", password = field(initialPassword, "Windows password or PIN",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        addField(right, "DOMAIN (OPTIONAL)", domain = field(initialDomain, "Leave empty for local accounts",
                InputType.TYPE_CLASS_TEXT));

        LinearLayout options = ThorUi.row(this);
        options.setGravity(Gravity.CENTER_VERTICAL);
        rememberPassword = new CheckBox(this);
        rememberPassword.setText("Remember password");
        rememberPassword.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        rememberPassword.setTextColor(theme.text2);
        rememberPassword.setTypeface(theme.sans(this));
        rememberPassword.setChecked(editing && editBean.getKeepPassword());
        if (!editing) rememberPassword.setChecked(true);
        CompoundButtonCompat.setButtonTintList(rememberPassword, ColorStateList.valueOf(theme.primary));
        rememberPassword.setPadding(0, 0, 0, 0);
        options.addView(rememberPassword, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView showPassword = ThorUi.text(this, "Show password", 12, theme.primary, theme.sansMedium(this));
        showPassword.setGravity(Gravity.CENTER_VERTICAL);
        showPassword.setPadding(ThorUi.dp(this, 10), ThorUi.dp(this, 10), 0, ThorUi.dp(this, 10));
        showPassword.setClickable(true);
        showPassword.setOnClickListener(v -> {
            boolean masked = password.getTransformationMethod() instanceof PasswordTransformationMethod;
            password.setTransformationMethod(masked ? null : PasswordTransformationMethod.getInstance());
            showPassword.setText(masked ? "Hide password" : "Show password");
        });
        options.addView(showPassword);
        LinearLayout.LayoutParams optionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optionsParams.topMargin = ThorUi.dp(this, 8);
        content.addView(options, optionsParams);

        LinearLayout footer = ThorUi.row(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView note = ThorUi.text(this, "Stored on this Thor only.", 11, theme.text3, theme.sans(this));
        note.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        footer.addView(note, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView connect = ThorUi.text(this, editing ? "Save and connect" : "Connect", 13, theme.onPrimary,
                theme.sansSemiBold(this));
        connect.setBackground(ThorUi.states(theme.primary, theme.primary, 0, 0, ThorUi.dp(this, 10)));
        connect.setPadding(ThorUi.dp(this, 22), 0, ThorUi.dp(this, 22), 0);
        connect.setGravity(Gravity.CENTER);
        connect.setClickable(true);
        connect.setOnClickListener(v -> saveAndConnect());
        footer.addView(connect, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ThorUi.dp(this, 44)));
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = ThorUi.dp(this, 9);
        content.addView(footer, footerParams);
        return root;
    }

    private LinearLayout formCard() {
        LinearLayout card = ThorUi.column(this);
        card.setBackground(ThorUi.outlined(theme.surface, theme.lineFaint, ThorUi.dp(this, 1), ThorUi.dp(this, 15)));
        card.setPadding(ThorUi.dp(this, 14), ThorUi.dp(this, 5), ThorUi.dp(this, 14), ThorUi.dp(this, 10));
        return card;
    }

    private void addField(LinearLayout card, String label, EditText edit) {
        TextView text = ThorUi.text(this, label, 9, theme.text2, theme.monoMedium(this));
        text.setLetterSpacing(0.08f);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = ThorUi.dp(this, 6);
        card.addView(text, labelParams);
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThorUi.dp(this, 39));
        fieldParams.topMargin = ThorUi.dp(this, 3);
        card.addView(edit, fieldParams);
    }

    private EditText field(String value, String hint, int inputType) {
        EditText edit = new EditText(this);
        edit.setText(value == null ? "" : value);
        edit.setHint(hint);
        edit.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14.5f);
        edit.setTextColor(theme.text);
        edit.setHintTextColor(theme.text3);
        edit.setTypeface(theme.sans(this));
        edit.setIncludeFontPadding(false);
        edit.setSingleLine(true);
        edit.setInputType(inputType);
        edit.setPadding(ThorUi.dp(this, 10), 0, ThorUi.dp(this, 10), 0);
        GradientDrawable idle = ThorUi.outlined(theme.surface2, theme.lineSoft, ThorUi.dp(this, 1), ThorUi.dp(this, 9));
        GradientDrawable focused = ThorUi.outlined(theme.surface2, theme.primary, ThorUi.dp(this, 1.5f), ThorUi.dp(this, 9));
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, idle);
        edit.setBackground(states);
        return edit;
    }

    private void saveAndConnect() {
        address.setError(null);
        port.setError(null);
        String host = address.getText().toString().trim();
        if (host.isEmpty()) {
            address.setError("Enter the PC address");
            address.requestFocus();
            return;
        }
        int portNumber;
        try {
            portNumber = Integer.parseInt(port.getText().toString().trim());
            if (portNumber < 1 || portNumber > 65535) throw new NumberFormatException();
        } catch (NumberFormatException error) {
            port.setError("Use a port from 1 to 65535");
            port.requestFocus();
            return;
        }
        if (username.getText().toString().trim().isEmpty()) {
            username.setError("Enter the Windows account name");
            username.requestFocus();
            return;
        }
        try {
            ConnectionBean connection = editing ? editBean : ConnectionBean.newConnectionFromDefaultTemplate(this);
            connection.setNickname(name.getText().toString().trim());
            connection.setAddress(host);
            connection.setPort(portNumber);
            connection.setUserName(username.getText().toString().trim());
            connection.setPassword(password.getText().toString());
            connection.setKeepPassword(rememberPassword.isChecked());
            connection.setRdpDomain(domain.getText().toString().trim());
            // Zoomable is what the bottom deck's zoom group drives.
            connection.setScaleMode(android.widget.ImageView.ScaleType.MATRIX);
            connection.saveAndWriteRecent(false, this);

            Intent intent = new Intent(this, RemoteCanvasActivity.class);
            intent.putExtra(Utils.getConnectionString(this), connection.Gen_getValues());
            startActivity(intent);
            finish();
        } catch (RuntimeException error) {
            Log.e(TAG, "Could not save connection", error);
            Toast.makeText(this, "Could not save that PC. Try again.", Toast.LENGTH_SHORT).show();
        }
    }

    private static String nonNull(String value) { return value == null ? "" : value; }
}
